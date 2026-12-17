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
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;

import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.user.UserReference;
import org.xwiki.websocket.AbstractPartialBinaryMessageHandler;
import org.xwiki.websocket.WebSocketContext;
import org.xwiki.yjs.websocket.internal.event.RoomMessageEvent;

import static jakarta.websocket.CloseReason.CloseCodes.TRY_AGAIN_LATER;
import static jakarta.websocket.CloseReason.CloseCodes.VIOLATED_POLICY;
import static org.apache.commons.lang3.exception.ExceptionUtils.getRootCauseMessage;

/**
 * This object stored the list of currently active sessions for a room. A room is usually containing the users editing a
 * given document in realtime.
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
public class DefaultRoom extends AbstractRoom
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DefaultRoom.class);

    /**
     * The room manager managing this room.
     */
    private final RoomManager roomManager;

    private final ObservationManager observationManager;

    private final WebSocketContext context;

    /**
     * Creates a new room, managed by the given room manager and associated to the specified wiki page.
     *
     * @param roomManager the room manager managing this room
     * @param documentReference the wiki page associated to this room
     * @param configuration the Yjs WebSocket endpoint configuration
     * @param observationManager the observation manager to use to trigger room events
     * @param context the WebSocket context to use when handling room messages
     * @param scriptAuthorTracker keeps track of the script author of the room
     * @param scriptAuthorTokens used to issue and verify the script author tokens
     */
    public DefaultRoom(RoomManager roomManager, DocumentReference documentReference,
        YjsEndpointConfiguration configuration, ObservationManager observationManager, WebSocketContext context,
        RoomScriptAuthorTracker scriptAuthorTracker, ScriptAuthorTokens scriptAuthorTokens)
    {
        super(documentReference, configuration, scriptAuthorTracker, scriptAuthorTokens);
        this.roomManager = roomManager;
        this.observationManager = observationManager;
        this.context = context;
    }

    @Override
    public void join(Session session, UserReference userReference)
    {
        synchronized (this.lock) {
            if (hasClient(session)) {
                LOGGER.warn("The session [{}] is already connected to the [{}] room.", session.getId(),
                    this.documentReference);
                return;
            }

            // We don't know the client id until we receive the identification message.
            Client client = new WebSocketClient(userReference, session);
            this.clients.add(client);

            session.addMessageHandler(new AbstractPartialBinaryMessageHandler(this.configuration.getMaxMessageSize())
            {
                @Override
                public void onMessage(byte[] message)
                {
                    DefaultRoom.this.context.run(session, () -> DefaultRoom.this.onClientMessage(client, message));
                }
            });
        }
    }

    /**
     * Handles a message received from a client connected to the current cluster node, through its WebSocket session.
     * Messages from clients connected to other cluster nodes reach {@link #onMessage(Client, byte[])} directly.
     *
     * @param client the client that sent the message
     * @param message the received message
     */
    private void onClientMessage(Client client, byte[] message)
    {
        if (isLeaveMessage(message)) {
            // Only the server sends LEAVE messages, to announce that a client disconnected. The room receives them
            // only from the other cluster nodes, for the clients connected to those nodes, never from a client.
            LOGGER.debug("Ignoring LEAVE message from client [{}] in room [{}].", client, this.documentReference);
        } else {
            onMessage(client, message);
        }
    }

    private boolean isLeaveMessage(byte[] message)
    {
        try {
            return MessageType.from(message) == MessageType.LEAVE;
        } catch (IOException e) {
            // Let the generic message handling report the malformed message.
            return false;
        }
    }

    @Override
    public void leave(Session session)
    {
        List<Client> failedRecipients = List.of();

        synchronized (this.lock) {
            Client client = removeClient(session);
            // Broadcast the leave message only if the user has identified himself.
            if (client != null && client.getId() != null) {
                try {
                    failedRecipients = this.broadcast(client, Message.leave(client.getId()));
                } catch (IOException e) {
                    LOGGER.warn("Failed to broadcast leave message for client [{}]. Cause: [{}]", client,
                        getRootCauseMessage(e));
                }
            }
        }

        // Disconnect the clients we couldn't send the leave message to. We have to do this:
        // * outside of the broadcast loop, to avoid ConcurrentModificationException
        // * after releasing the lock, to avoid a potential deadlock with the room manager
        failedRecipients.forEach(this::disconnectClient);
    }

    @Override
    protected boolean isLocal(Client client)
    {
        return client instanceof WebSocketClient;
    }

    @Override
    protected boolean isConnected(Client client)
    {
        // A client connected to the current cluster node keeps sending messages through its WebSocket session, to the
        // room it joined, until the session is closed. Ignore the messages received after it was disconnected from the
        // room, otherwise they would still be relayed to the other cluster nodes.
        // Compare by identity, not with equals: each join creates a new client object, held by the session's message
        // handler, so identity tells whether that membership is still active, while equals compares mutable fields (the
        // client id is set by the JOIN message) and would accept a client equal to the current member but removed.
        return !(client instanceof WebSocketClient) || this.clients.stream().anyMatch(member -> member == client);
    }

    @Override
    protected void disconnectClient(Client client)
    {
        // Once its session is closed with this code, the client reconnects and synchronizes with the current state of
        // the room.
        disconnectClient(client, TRY_AGAIN_LATER, "Disconnected from the room.");
    }

    @Override
    protected void rejectClient(Client client)
    {
        // Closing the session with this code tells the client not to reconnect.
        disconnectClient(client, VIOLATED_POLICY, "Invalid script author token.");
    }

    private void disconnectClient(Client client, CloseReason.CloseCode closeCode, String reasonPhrase)
    {
        if (client instanceof WebSocketClient webSocketClient) {
            // Disconnect a client from the current cluster node, for which we have the WebSocket session. Leaving the
            // room makes sure the messages the client sends afterwards are ignored (see #isConnected()).
            Session session = webSocketClient.getSession();
            this.roomManager.leave(session);
            // Close the session as well, otherwise the client isn't notified: it keeps sending its changes to a room it
            // left (that may even be closed), while not receiving the changes of the other clients anymore.
            closeSession(session, closeCode, reasonPhrase);
        } else {
            // Disconnect a client from a different cluster node, for which we don't have the WebSocket session.
            super.disconnectClient(client);
            this.roomManager.removeIfEmpty(this);
        }
    }

    private void closeSession(Session session, CloseReason.CloseCode closeCode, String reasonPhrase)
    {
        try {
            session.close(new CloseReason(closeCode, reasonPhrase));
        } catch (IOException e) {
            LOGGER.debug("Failed to close session [{}]. Cause: [{}]", session.getId(), getRootCauseMessage(e));
        }
    }

    @Override
    protected List<Client> broadcast(Client fromClient, byte[] data, Collection<Client> excludedClients)
    {
        if (isLocal(fromClient)) {
            // Relay the message to the other cluster nodes. The messages received from the other cluster nodes were
            // already sent to all of them by the cluster node where they originate.
            this.observationManager.notify(new RoomMessageEvent(new Client(fromClient), this.documentReference), data);
        }
        return super.broadcast(fromClient, data, excludedClients);
    }

    @Override
    protected void sendMessage(Client toClient, byte[] data) throws IOException
    {
        if (toClient instanceof WebSocketClient webSocketClient) {
            webSocketClient.getSession().getBasicRemote().sendBinary(ByteBuffer.wrap(data).asReadOnlyBuffer());
        }
    }

    private boolean hasClient(Session session)
    {
        return this.clients.stream().anyMatch(client -> client instanceof WebSocketClient webSocketClient
            && webSocketClient.getSession().equals(session));
    }

    private Client removeClient(Session session)
    {
        Client client = this.clients.stream()
            .filter(c -> c instanceof WebSocketClient webSocketClient && webSocketClient.getSession().equals(session))
            .findFirst().orElse(null);
        if (client != null) {
            this.clients.remove(client);
        }
        return client;
    }
}
