/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.yjs.websocket.internal;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.model.reference.DocumentReference;

import static org.apache.commons.lang3.exception.ExceptionUtils.getRootCauseMessage;

/**
 * Base implementation of {@link Room}.
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
public abstract class AbstractRoom implements Room
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AbstractRoom.class);

    /**
     * The wiki page associated to this room. Each wiki page has a corresponding room that users can join to edit in
     * realtime.
     */
    protected final DocumentReference documentReference;

    protected final YjsEndpointConfiguration configuration;

    /**
     * Keeps track of the user with the least script rights among those who contributed to the content of this room.
     */
    protected final RoomScriptAuthorTracker scriptAuthorTracker;

    /**
     * Used to issue and verify the tokens that tell the clients, and that the clients tell back, who contributed to the
     * content of this room.
     */
    protected final ScriptAuthorTokens scriptAuthorTokens;

    /**
     * The lock used to make sure join, leave and message handling are atomic.
     */
    protected final Object lock = new Object();

    /**
     * The clients currently connected to this room. We use a List instead of a Set because the client objects are
     * mutable (the client ID is set only after receiving the JOIN message).
     */
    protected final List<Client> clients = new LinkedList<>();

    /**
     * The binary synchronization updates (message type 0, sync type 2) observed in this room.
     */
    private final List<byte[]> storedUpdates = new LinkedList<>();

    /**
     * The number of bytes used to record all the synchronization update messages received so far by this room.
     */
    private long historySize;

    protected AbstractRoom(DocumentReference documentReference, YjsEndpointConfiguration configuration,
        RoomScriptAuthorTracker scriptAuthorTracker, ScriptAuthorTokens scriptAuthorTokens)
    {
        this.documentReference = documentReference;
        this.configuration = configuration;
        this.scriptAuthorTracker = scriptAuthorTracker;
        this.scriptAuthorTokens = scriptAuthorTokens;
    }

    @Override
    public DocumentReference getDocumentReference()
    {
        return this.documentReference;
    }

    @Override
    public boolean isEmpty()
    {
        synchronized (this.lock) {
            return this.clients.isEmpty();
        }
    }

    @Override
    public void onMessage(Client fromClient, byte[] data)
    {
        // Sets because a client can fail to receive several messages.
        Set<Client> clientsToDisconnect = new LinkedHashSet<>();
        Set<Client> clientsToReject = new LinkedHashSet<>();

        synchronized (this.lock) {
            try {
                Message message = new Message(data);
                if (!isAccepted(fromClient, message)) {
                    return;
                }
                switch (message.getType()) {
                    case JOIN:
                        // Make sure the client is not added twice.
                        this.clients.remove(fromClient);
                        fromClient.setId(message.getClientId());
                        this.clients.add(fromClient);
                        break;
                    case LEAVE:
                        clientsToDisconnect.add(fromClient);
                        break;
                    case SYNC_STEP_1:
                        // We don't hold a Yjs document so we can't send back our own SYNC_STEP_1 to ask the client for
                        // the updates we miss (e.g. the changes it made while disconnected). The client computes them
                        // from the stored updates we replay, and sends them back as a SYNC_UPDATE.
                        if (!sendStoredUpdates(fromClient)) {
                            // Failed to send the stored updates to the client.
                            clientsToDisconnect.add(fromClient);
                        }
                        break;
                    case SYNC_UPDATE:
                        onSyncUpdate(fromClient, data, clientsToDisconnect);
                        break;
                    case SCRIPT_AUTHOR_TOKEN:
                        onScriptAuthorToken(fromClient, message, clientsToDisconnect, clientsToReject);
                        break;
                    default:
                        // Nothing to do here. We'll just broadcast the message to the other clients, below.
                }

                if (isRelayed(message.getType())) {
                    relay(fromClient, data, message.getType(), clientsToDisconnect);
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to read message. Cause: [{}]", getRootCauseMessage(e));
            }
        }

        // Disconnect the users we couldn't send the message to. We have to do this:
        // * outside of the broadcast loop, to avoid ConcurrentModificationException
        // * after releasing the lock, to avoid a potential deadlock with the room manager
        clientsToReject.forEach(this::rejectClient);
        clientsToDisconnect.forEach(this::disconnectClient);
    }

    private void onSyncUpdate(Client fromClient, byte[] data, Collection<Client> clientsToDisconnect)
        throws IOException
    {
        // The clients must receive the token naming who contributed a change before the change itself, so that the
        // content they hold is always covered by the token they hold. The clients that fail to receive the token are
        // disconnected, so they don't receive the change either.
        clientsToDisconnect.addAll(updateScriptAuthor(fromClient));
        // Record the update message in order to be able to replay it later to clients that request synchronization.
        this.storedUpdates.add(data.clone());
        this.historySize += data.length;
        if (this.historySize > this.configuration.getMaxHistorySize()) {
            LOGGER.warn("Room [{}] has reached the maximum history size of [{}] bytes. Closing.",
                this.documentReference, this.configuration.getMaxHistorySize());
            // Disconnect all clients.
            clientsToDisconnect.addAll(this.clients);
        }
    }

    private void relay(Client fromClient, byte[] data, MessageType messageType, Collection<Client> clientsToDisconnect)
    {
        // Don't relay the message to the clients we're about to disconnect (e.g. because they failed to receive the
        // script author token covering the message).
        Set<Client> excludedClients = new LinkedHashSet<>(clientsToDisconnect);
        // We include the sender in the broadcast for awareness messages in order to prevent Yjs client from closing the
        // connection when there is a single user in the room. Although Yjs client replies to ping messages sent by the
        // server, it doesn't take them into account when deciding to close the connection due to inactivity.
        if (messageType != MessageType.AWARENESS_UPDATE) {
            excludedClients.add(fromClient);
        }
        clientsToDisconnect.addAll(broadcast(fromClient, data, excludedClients));
    }

    private boolean isRelayed(MessageType messageType)
    {
        // The synchronization requests are answered by the server. The server doesn't relay the script author tokens
        // either: it verifies them and issues its own.
        return messageType != MessageType.SYNC_STEP_1 && messageType != MessageType.SCRIPT_AUTHOR_TOKEN;
    }

    /**
     * Updates the script author of this room before a change is relayed to the clients, and sends them the token
     * naming the new script author if it changed. Called with the room lock held.
     *
     * @param fromClient the client that made the change
     * @return the clients that failed to receive the token
     */
    private List<Client> updateScriptAuthor(Client fromClient) throws IOException
    {
        if (isLocal(fromClient)) {
            Optional<ScriptAuthorChange> newScriptAuthor =
                this.scriptAuthorTracker.maybeSetScriptAuthor(this.documentReference, fromClient.getUserReference());
            if (newScriptAuthor.isPresent()) {
                // Send the token to the sender as well, because the content it holds is now covered by this token.
                return broadcast(fromClient, getScriptAuthorTokenMessage(newScriptAuthor.get()), List.of());
            }
        } else if (this.scriptAuthorTracker.getRecordedScriptAuthor(this.documentReference).isEmpty()) {
            // We received a content update from a client connected to another cluster node without the script author
            // token message that should have preceded it (e.g. because the current cluster node was restarted, or
            // joined the cluster, in the middle of the collaboration session). We can't tell who contributed the
            // content so we can't check their rights. To be safe, we fall back to the guest user, who has no script
            // rights.
            return lowerScriptAuthor(fromClient, ScriptAuthorChange.guest());
        }
        // Otherwise the cluster node that relayed the content update must have sent the corresponding script author
        // token just before, so this update doesn't change the script author.
        return List.of();
    }

    /**
     * Handles a script author token received from a client. Called with the room lock held.
     *
     * @param fromClient the client that sent the token
     * @param message the message carrying the token
     * @param clientsToDisconnect where to add the clients that failed to receive the token issued by the server
     * @param clientsToReject where to add the sender if it must be rejected because it sent an invalid token
     */
    private void onScriptAuthorToken(Client fromClient, Message message, Collection<Client> clientsToDisconnect,
        Collection<Client> clientsToReject) throws IOException
    {
        Optional<ScriptAuthorChange> scriptAuthor = this.scriptAuthorTokens.verify(message.getScriptAuthorToken())
            .filter(token -> this.documentReference.equals(token.getRoomReference()))
            .map(ScriptAuthorToken::getScriptAuthorChange);
        if (scriptAuthor.isEmpty()) {
            if (isLocal(fromClient)) {
                LOGGER.warn("Rejecting client [{}] from room [{}] because it sent an invalid script author token.",
                    fromClient, this.documentReference);
                clientsToReject.add(fromClient);
                return;
            }
            LOGGER.error("Received an invalid script author token for room [{}] from another cluster node. Make sure"
                + " all the cluster nodes use the same authentication validation key.", this.documentReference);
        }
        // A token issued by another cluster node is handled like a token sent by a local client: the clients connected
        // to the current cluster node hold the token naming the script author recorded by the current cluster node, so
        // they need a new token only if the received one lowers it. A token we can't verify counts as the guest user.
        clientsToDisconnect.addAll(lowerScriptAuthor(fromClient, scriptAuthor.orElseGet(ScriptAuthorChange::guest)));
    }

    /**
     * Lowers the script author of this room to the given one, if it has less script rights, and then sends the token
     * naming the new script author to the clients of this room, except for the given client. Called with the room lock
     * held.
     *
     * @param fromClient the client that caused the change; it doesn't receive the new token, either because it already
     *            holds one that is at least as low, or because it is connected to another cluster node, that sent the
     *            token to it
     * @param scriptAuthor the script author to lower to
     * @return the clients that failed to receive the new token
     */
    private List<Client> lowerScriptAuthor(Client fromClient, ScriptAuthorChange scriptAuthor) throws IOException
    {
        Optional<ScriptAuthorChange> newScriptAuthor =
            this.scriptAuthorTracker.maybeLower(this.documentReference, scriptAuthor);
        if (newScriptAuthor.isPresent()) {
            return broadcast(fromClient, getScriptAuthorTokenMessage(newScriptAuthor.get()), List.of(fromClient));
        }
        return List.of();
    }

    private byte[] getScriptAuthorTokenMessage(ScriptAuthorChange scriptAuthor) throws IOException
    {
        return Message.scriptAuthorToken(this.scriptAuthorTokens.issue(this.documentReference, scriptAuthor));
    }

    private boolean isAccepted(Client fromClient, Message message)
    {
        if (message.getType() == null) {
            LOGGER.debug("Ignoring message of unknown type from client [{}] in room [{}].", fromClient,
                this.documentReference);
            return false;
        } else if (message.getType() == MessageType.SYNC_STEP_2) {
            // The server sends SYNC_STEP_2 only in reply to a SYNC_STEP_1, which it doesn't relay to the other clients,
            // so a client has no reason to send one. Its changes have to be sent as SYNC_UPDATE.
            LOGGER.debug("Ignoring SYNC_STEP_2 message from client [{}] in room [{}].", fromClient,
                this.documentReference);
            return false;
        } else if (!isConnected(fromClient)) {
            LOGGER.debug("Ignoring message from client [{}] that is not connected to room [{}].", fromClient,
                this.documentReference);
            return false;
        }
        return true;
    }

    /**
     * Called with the room lock held, before handling a message.
     *
     * @param client a client that sent a message to this room
     * @return {@code true} if the given client is connected to this room and thus allowed to send messages to it,
     *         {@code false} otherwise; this implementation accepts all clients because the clients connected to other
     *         cluster nodes may send messages before their identification message (e.g. when this room was created
     *         after they joined)
     */
    protected boolean isConnected(Client client)
    {
        return true;
    }

    /**
     * Sends the token naming the script author of this room (if any), then all stored synchronization updates to the
     * given client, followed by an empty {@link MessageType#SYNC_STEP_2} message to indicate the end of the
     * synchronization process.
     *
     * @param toClient the client that should receive the updates
     * @return {@code true} if all updates were sent successfully, {@code false} otherwise
     */
    protected boolean sendStoredUpdates(Client toClient)
    {
        Optional<ScriptAuthorChange> scriptAuthor =
            this.scriptAuthorTracker.getRecordedScriptAuthor(this.documentReference);
        if (scriptAuthor.isPresent()) {
            try {
                sendMessage(toClient, getScriptAuthorTokenMessage(scriptAuthor.get()));
            } catch (IOException e) {
                LOGGER.warn("Failed to send the script author token to client [{}]. Cause: [{}]", toClient,
                    getRootCauseMessage(e));
                return false;
            }
        }

        for (byte[] update : this.storedUpdates) {
            try {
                sendMessage(toClient, update);
            } catch (IOException e) {
                LOGGER.warn("Failed to replay stored update to client [{}]. Cause: [{}]", toClient,
                    getRootCauseMessage(e));
                return false;
            }
        }

        try {
            // Send an empty SYNC_STEP_2 message to indicate the end of the synchronization process.
            sendMessage(toClient, Message.emptySyncStep2());
        } catch (IOException e) {
            LOGGER.warn("Failed to send end of synchronization message to client [{}]. Cause: [{}]", toClient,
                getRootCauseMessage(e));
            return false;
        }

        return true;
    }

    /**
     * Send a binary message on behalf of the specified client to all the clients connected to the room, except for the
     * client sending the message.
     *
     * @param fromClient the client sending the message
     * @param data the message to broadcast to all other clients connected the room
     */
    protected List<Client> broadcast(Client fromClient, byte[] data)
    {
        return broadcast(fromClient, data, List.of(fromClient));
    }

    /**
     * Send a binary message on behalf of the specified client to the clients connected to the room.
     *
     * @param fromClient the client sending the message
     * @param data the message to broadcast to the clients connected the room
     * @param excludedClients the clients that must not receive the message; add the sender if it must not receive its
     *            own message
     * @return the clients that failed to receive the message
     */
    protected List<Client> broadcast(Client fromClient, byte[] data, Collection<Client> excludedClients)
    {
        List<Client> failedRecipients = new LinkedList<>();
        this.clients.stream().filter(toClient -> !excludedClients.contains(toClient)).forEach(toClient -> {
            try {
                sendMessage(toClient, data);
            } catch (IOException e) {
                LOGGER.warn("Failed to send message to client [{}]. Cause: [{}]", toClient, getRootCauseMessage(e));
                failedRecipients.add(toClient);
            }
        });
        return failedRecipients;
    }

    /**
     * Disconnect the given client from the room. This method is called when a client leaves the room or when we fail to
     * send a message to it.
     * 
     * @param client the client to disconnect
     */
    protected void disconnectClient(Client client)
    {
        this.clients.remove(client);
    }

    /**
     * Disconnect the given client from the room because it violated the protocol (for example, it sent an invalid
     * script author token), and make sure the messages it sends afterwards are ignored.
     *
     * @param client the client to reject
     */
    protected void rejectClient(Client client)
    {
        disconnectClient(client);
    }

    /**
     * @param client a client of this room
     * @return {@code true} if the given client is connected to the current cluster node, so that we can check its
     *         rights, {@code false} if it is connected to a different cluster node
     */
    protected abstract boolean isLocal(Client client);

    /**
     * Send a binary message to the given client.
     *
     * @param toClient the client to send the message to
     * @param data the message to send
     * @throws IOException if an error occurs while sending the message
     */
    protected abstract void sendMessage(Client toClient, byte[] data) throws IOException;
}
