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
import java.util.List;
import java.util.Optional;

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint.Basic;
import jakarta.websocket.Session;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.GuestUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.websocket.AbstractPartialBinaryMessageHandler;
import org.xwiki.websocket.WebSocketContext;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;
import org.xwiki.yjs.websocket.internal.event.RoomMessageEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.xwiki.yjs.websocket.internal.MessageTestUtils.createAwarenessMessage;
import static org.xwiki.yjs.websocket.internal.MessageTestUtils.createIdMessage;
import static org.xwiki.yjs.websocket.internal.MessageTestUtils.createSyncStep1Message;
import static org.xwiki.yjs.websocket.internal.MessageTestUtils.createSyncStep2Message;
import static org.xwiki.yjs.websocket.internal.MessageTestUtils.createSyncUpdateMessage;

/**
 * Unit tests for {@link DefaultRoomManager}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultRoomManagerTest
{
    @InjectMockComponents
    private DefaultRoomManager roomManager;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @MockComponent
    private YjsEndpointConfiguration configuration;

    @MockComponent
    private PingPongManager pingPongManager;

    @MockComponent
    private ObservationManager observationManager;

    @MockComponent
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceResolver;

    @MockComponent
    private WebSocketContext context;

    @MockComponent
    private RoomScriptAuthorTracker scriptAuthorTracker;

    @MockComponent
    private ScriptAuthorTokens scriptAuthorTokens;

    @Captor
    private ArgumentCaptor<AbstractPartialBinaryMessageHandler> messageHandlerCaptor;

    @Captor
    private ArgumentCaptor<CloseReason> closeReasonCaptor;

    private DocumentReference documentReference = new DocumentReference("xwiki", "Some", "Page");

    @BeforeEach
    void beforeEach()
    {
        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(1);
            runnable.run();
            return null;
        }).when(this.context).run(any(Session.class), any(Runnable.class));

        // Each token names its script author.
        when(this.scriptAuthorTokens.issue(eq(this.documentReference), any(ScriptAuthorChange.class)))
            .thenAnswer(invocation -> "token-" + invocation.<ScriptAuthorChange>getArgument(1).getAuthor());
    }

    @Test
    void sendScriptAuthorTokenBeforeChange() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        AbstractPartialBinaryMessageHandler bobMessageHandler = join(bobSession, "bob", 27);
        Session carolSession = mockSession("carol");
        join(carolSession, "carol", 42);

        // Alice changes the content first, so she becomes the script author of the room.
        ScriptAuthorChange aliceChange = new ScriptAuthorChange(mock(UserReference.class, "alice"),
            ScriptLevel.SCRIPT);
        when(this.scriptAuthorTracker.maybeSetScriptAuthor(eq(this.documentReference), any()))
            .thenReturn(Optional.of(aliceChange));
        byte[] aliceToken = Message.scriptAuthorToken("token-alice");
        // Carol fails to receive the token.
        Basic carolBasicRemote = carolSession.getBasicRemote();
        doThrow(new IOException("Send failed")).when(carolBasicRemote).sendBinary(ByteBuffer.wrap(aliceToken));

        byte[] aliceUpdate = createSyncUpdateMessage("alice");
        aliceMessageHandler.onMessage(aliceUpdate);

        // Everyone gets the token, Alice included, and the other clients get the change after the token.
        verify(aliceSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceToken));
        InOrder inOrder = inOrder(bobSession.getBasicRemote(), this.observationManager);
        inOrder.verify(this.observationManager).notify(any(RoomMessageEvent.class), eq(aliceToken));
        inOrder.verify(bobSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceToken));
        inOrder.verify(this.observationManager).notify(any(RoomMessageEvent.class), eq(aliceUpdate));
        inOrder.verify(bobSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceUpdate));
        // A client that didn't get the token doesn't get the change either.
        verify(carolSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(aliceUpdate));
        verify(carolSession).close(any(CloseReason.class));
        assertEquals("Failed to send message to client [Client{id=42, userReference=carol-reference}]."
            + " Cause: [IOException: Send failed]", this.logCapture.getMessage(0));

        // The script author doesn't change when Bob changes the content: no token is sent.
        when(this.scriptAuthorTracker.maybeSetScriptAuthor(eq(this.documentReference), any()))
            .thenReturn(Optional.empty());
        byte[] bobUpdate = createSyncUpdateMessage("bob");
        bobMessageHandler.onMessage(bobUpdate);
        verify(aliceSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(bobUpdate));
        verify(aliceSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceToken));

        // A client that synchronizes gets the token of the room before its history.
        when(this.scriptAuthorTracker.getRecordedScriptAuthor(this.documentReference))
            .thenReturn(Optional.of(aliceChange));
        Session daveSession = mockSession("dave");
        AbstractPartialBinaryMessageHandler daveMessageHandler = join(daveSession, "dave", 51);
        daveMessageHandler.onMessage(createSyncStep1Message());
        inOrder = inOrder(daveSession.getBasicRemote());
        inOrder.verify(daveSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceToken));
        inOrder.verify(daveSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(aliceUpdate));
        inOrder.verify(daveSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(bobUpdate));
        inOrder.verify(daveSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(Message.emptySyncStep2()));
    }

    @Test
    void scriptAuthorTokenFromClient() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        join(bobSession, "bob", 27);

        // Alice resumes the collaboration session, after the room was re-created, with a token naming Carol.
        ScriptAuthorChange carolChange =
            new ScriptAuthorChange(mock(UserReference.class, "carol"), ScriptLevel.NO_SCRIPT);
        when(this.scriptAuthorTokens.verify("carol token"))
            .thenReturn(Optional.of(new ScriptAuthorToken(this.documentReference, carolChange)));
        when(this.scriptAuthorTracker.maybeLower(this.documentReference, carolChange))
            .thenReturn(Optional.of(carolChange));
        byte[] clientToken = Message.scriptAuthorToken("carol token");
        aliceMessageHandler.onMessage(clientToken);

        // The token sent by the client is not relayed: the server sends its own, to the other clients.
        byte[] serverToken = Message.scriptAuthorToken("token-carol");
        verify(bobSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(serverToken));
        verify(aliceSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(serverToken));
        verify(bobSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(clientToken));
        verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(clientToken));
        verify(this.observationManager).notify(any(RoomMessageEvent.class), eq(serverToken));

        // A token that doesn't lower the script author of the room isn't sent to anyone.
        ScriptAuthorChange daveChange = new ScriptAuthorChange(mock(UserReference.class, "dave"), ScriptLevel.SCRIPT);
        when(this.scriptAuthorTokens.verify("dave token"))
            .thenReturn(Optional.of(new ScriptAuthorToken(this.documentReference, daveChange)));
        when(this.scriptAuthorTracker.maybeLower(this.documentReference, daveChange)).thenReturn(Optional.empty());
        aliceMessageHandler.onMessage(Message.scriptAuthorToken("dave token"));
        verify(bobSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(Message.scriptAuthorToken("token-dave")));
    }

    @Test
    void rejectInvalidScriptAuthorToken() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        join(bobSession, "bob", 27);

        // A forged token, and a valid token issued for a different room.
        when(this.scriptAuthorTokens.verify("forged")).thenReturn(Optional.empty());
        DocumentReference otherRoom = new DocumentReference("xwiki", "Other", "Page");
        when(this.scriptAuthorTokens.verify("other room")).thenReturn(
            Optional.of(new ScriptAuthorToken(otherRoom, ScriptAuthorChange.guest())));

        int logIndex = 0;
        for (String token : List.of("forged", "other room")) {
            aliceMessageHandler.onMessage(Message.scriptAuthorToken(token));

            verify(aliceSession).close(this.closeReasonCaptor.capture());
            assertEquals(CloseReason.CloseCodes.VIOLATED_POLICY, this.closeReasonCaptor.getValue().getCloseCode());
            assertEquals("Invalid script author token.", this.closeReasonCaptor.getValue().getReasonPhrase());
            assertEquals("Rejecting client [Client{id=13, userReference=alice-reference}] from room [xwiki:Some.Page]"
                + " because it sent an invalid script author token.", this.logCapture.getMessage(logIndex++));
            verify(this.scriptAuthorTracker, never()).maybeLower(any(), any());

            // The changes the client sends after the rejected token are ignored.
            byte[] aliceUpdate = createSyncUpdateMessage("alice " + token);
            aliceMessageHandler.onMessage(aliceUpdate);
            verify(bobSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(aliceUpdate));
            verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(aliceUpdate));

            // Join again, for the next token.
            aliceSession = mockSession("alice");
            aliceMessageHandler = join(aliceSession, "alice", 13);
        }
        verify(bobSession, never()).close(any(CloseReason.class));
    }

    @Test
    void scriptAuthorTokenFromOtherClusterNode() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        join(aliceSession, "alice", 13);
        Client carol = new Client(mock(UserReference.class, "carol-reference"), 42L);
        Room room = this.roomManager.get(this.documentReference);

        // A valid token that doesn't lower the script author of the room: the clients connected to the current cluster
        // node already hold a token that is at least as low.
        UserReference carolReference = mock(UserReference.class, "carol");
        ScriptAuthorChange carolChange = new ScriptAuthorChange(carolReference, ScriptLevel.NO_SCRIPT);
        when(this.scriptAuthorTokens.verify("carol token"))
            .thenReturn(Optional.of(new ScriptAuthorToken(this.documentReference, carolChange)));
        byte[] carolToken = Message.scriptAuthorToken("carol token");
        byte[] issuedCarolToken = Message.scriptAuthorToken("token-" + carolReference);
        room.onMessage(carol, carolToken);
        verify(this.scriptAuthorTracker).maybeLower(this.documentReference, carolChange);
        verify(aliceSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(carolToken));
        verify(aliceSession.getBasicRemote(), never())
            .sendBinary(ByteBuffer.wrap(issuedCarolToken));

        // A valid token that lowers the script author of the room: the clients connected to the current cluster node
        // get a token issued by the current cluster node, not the received one.
        when(this.scriptAuthorTracker.maybeLower(this.documentReference, carolChange))
            .thenReturn(Optional.of(carolChange));
        room.onMessage(carol, carolToken);
        verify(aliceSession.getBasicRemote())
            .sendBinary(ByteBuffer.wrap(issuedCarolToken));
        verify(aliceSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(carolToken));
        // The cluster node where the token was issued sent it to all the other cluster nodes already.
        verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(carolToken));
        verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(issuedCarolToken));

        // A token that fails verification (e.g. the cluster nodes don't use the same key) lowers the room to guest.
        when(this.scriptAuthorTokens.verify("invalid")).thenReturn(Optional.empty());
        when(this.scriptAuthorTracker.maybeLower(eq(this.documentReference),
            argThat(change -> change.getAuthor() == GuestUserReference.INSTANCE)))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(1)));
        room.onMessage(carol, Message.scriptAuthorToken("invalid"));
        verify(aliceSession.getBasicRemote())
            .sendBinary(ByteBuffer.wrap(Message.scriptAuthorToken("token-" + GuestUserReference.INSTANCE)));
        assertEquals("Received an invalid script author token for room [xwiki:Some.Page] from another cluster node."
            + " Make sure all the cluster nodes use the same authentication validation key.",
            this.logCapture.getMessage(0));
    }

    @Test
    void changeFromOtherClusterNodeWithoutScriptAuthor() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        join(aliceSession, "alice", 13);
        Client carol = new Client(mock(UserReference.class, "carol-reference"), 42L);
        Room room = this.roomManager.get(this.documentReference);

        // We missed the token covering the change (e.g. the current cluster node joined the cluster in the middle of
        // the collaboration session), so we can't tell who contributed the content.
        when(this.scriptAuthorTracker.maybeLower(eq(this.documentReference),
            argThat(change -> change.getAuthor() == GuestUserReference.INSTANCE)))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(1)));
        byte[] carolUpdate = createSyncUpdateMessage("carol");
        room.onMessage(carol, carolUpdate);

        InOrder inOrder = inOrder(aliceSession.getBasicRemote());
        inOrder.verify(aliceSession.getBasicRemote())
            .sendBinary(ByteBuffer.wrap(Message.scriptAuthorToken("token-" + GuestUserReference.INSTANCE)));
        inOrder.verify(aliceSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(carolUpdate));
        // The rights of the clients connected to other cluster nodes can't be checked.
        verify(this.scriptAuthorTracker, never()).maybeSetScriptAuthor(any(), any());

        // Once the room has a script author, the changes from the other cluster nodes don't change it.
        when(this.scriptAuthorTracker.getRecordedScriptAuthor(this.documentReference))
            .thenReturn(Optional.of(ScriptAuthorChange.guest()));
        room.onMessage(carol, createSyncUpdateMessage("carol again"));
        verify(this.scriptAuthorTracker).maybeLower(any(), any());
    }

    @Test
    void joinReceiveSendAndLeave() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(30L);

        UserReference aliceReference = mock(UserReference.class, "alice-reference");
        Session aliceSession = mockSession("alice");
        Basic aliceBasicRemote = aliceSession.getBasicRemote();

        UserReference bobReference = mock(UserReference.class, "bob-reference");
        Session bobSession = mockSession("bob");
        Basic bobBasicRemote = bobSession.getBasicRemote();

        //
        // Alice joins the room.
        //

        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(aliceReference);
        this.roomManager.join(aliceSession, documentReference);

        verify(this.pingPongManager).startPinging(aliceSession);
        verify(aliceSession).addMessageHandler(this.messageHandlerCaptor.capture());
        AbstractPartialBinaryMessageHandler aliceMessageHandler = this.messageHandlerCaptor.getValue();

        // Try to join again.
        this.roomManager.join(aliceSession, documentReference);
        assertEquals(1, this.logCapture.size());
        assertEquals("The session [alice-session] is already connected to the [xwiki:Some.Page] room.",
            this.logCapture.getMessage(0));

        //
        // Bob joins the same room.
        //

        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(bobReference);

        // First, try to leave before joining. This shouldn't fail.
        this.roomManager.leave(bobSession);
        verify(this.pingPongManager).stopPinging(bobSession);

        // Now join the room.
        this.roomManager.join(bobSession, documentReference);

        verify(this.pingPongManager).startPinging(bobSession);
        verify(bobSession).addMessageHandler(this.messageHandlerCaptor.capture());
        AbstractPartialBinaryMessageHandler bobMessageHandler = this.messageHandlerCaptor.getValue();

        //
        // Alice and Bob present themselves.
        //

        Client alice = new Client(aliceReference, 13L);
        byte[] message = createIdMessage(alice.getId());
        aliceMessageHandler.onMessage(message);
        verify(this.observationManager).notify(new RoomMessageEvent(alice, documentReference), message);

        Client bob = new Client(bobReference, 27L);
        bobMessageHandler.onMessage(createIdMessage(bob.getId()));

        //
        // Carol joins from a different cluster node.
        //

        UserReference carolReference = mock(UserReference.class, "carol-reference");
        Client carol = new Client(carolReference, 42L);
        this.roomManager.get(documentReference).onMessage(carol, createIdMessage(carol.getId()));

        //
        // Alice asks for synchronization.
        //

        byte[] syncMessage = createSyncStep1Message();
        aliceMessageHandler.onMessage(syncMessage);
        // There are no recorded updates to replay at this point, so the server just ends the synchronization process by
        // sending an empty SYNC_STEP_2 message.
        verify(aliceBasicRemote).sendBinary(ByteBuffer.wrap(Message.emptySyncStep2()));
        // Sync step 1 messages are not broadcasted to other clients.
        verify(bobBasicRemote, never()).sendBinary(ByteBuffer.wrap(syncMessage));

        //
        // Alice sends a synchronization update message.
        //

        byte[] firstUpdate = createSyncUpdateMessage("one");
        aliceMessageHandler.onMessage(firstUpdate);
        // Binary update messages are not sent back to the sender.
        verify(aliceBasicRemote, never()).sendBinary(ByteBuffer.wrap(firstUpdate));
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(firstUpdate));
        verify(this.observationManager).notify(new RoomMessageEvent(alice, documentReference), firstUpdate);

        //
        // Bob sends awareness message.
        //

        byte[] awarenessMessage = createAwarenessMessage("Hi!");
        bobMessageHandler.onMessage(awarenessMessage);
        verify(aliceBasicRemote).sendBinary(ByteBuffer.wrap(awarenessMessage));
        // Awareness messages are sent back to the sender as well in order to keep the connection alive.
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(awarenessMessage));
        verify(this.observationManager).notify(new RoomMessageEvent(bob, documentReference), awarenessMessage);

        //
        // Alice sends another synchronization update message.
        //

        byte[] secondUpdate = createSyncUpdateMessage("two");
        aliceMessageHandler.onMessage(secondUpdate);
        verify(aliceBasicRemote, never()).sendBinary(ByteBuffer.wrap(secondUpdate));
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(secondUpdate));

        //
        // Carol sends a synchronization update message from her cluster node.
        //

        byte[] thirdUpdate = createSyncUpdateMessage("three");
        this.roomManager.get(documentReference).onMessage(carol, thirdUpdate);
        // The update is broadcasted to Alice and Bob.
        verify(aliceBasicRemote).sendBinary(ByteBuffer.wrap(thirdUpdate));
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(thirdUpdate));

        //
        // Bob asks for synchronization.
        //

        syncMessage = createSyncStep1Message();
        bobMessageHandler.onMessage(syncMessage);
        // We replay all recorded updates to Bob, including those that he has.
        verify(bobBasicRemote, times(2)).sendBinary(ByteBuffer.wrap(firstUpdate));
        verify(bobBasicRemote, times(2)).sendBinary(ByteBuffer.wrap(secondUpdate));
        verify(bobBasicRemote, times(2)).sendBinary(ByteBuffer.wrap(thirdUpdate));
        // We also end the synchronization process by sending an empty SYNC_STEP_2 message.
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(Message.emptySyncStep2()));
        // Sync step 1 messages are not broadcasted to other clients.
        verify(aliceBasicRemote, never()).sendBinary(ByteBuffer.wrap(syncMessage));

        //
        // Bob sends a synchronization update message that Alice fails to receive.
        //

        byte[] forthUpdate = createSyncUpdateMessage("four");
        doThrow(new IOException("Send failed")).when(aliceBasicRemote).sendBinary(ByteBuffer.wrap(forthUpdate));
        bobMessageHandler.onMessage(forthUpdate);
        verify(this.pingPongManager).stopPinging(aliceSession);
        verify(aliceSession).close(any(CloseReason.class));
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(Message.leave(alice.getId())));
        verify(this.observationManager).notify(new RoomMessageEvent(alice, documentReference),
            Message.leave(alice.getId()));
        assertEquals(2, this.logCapture.size());
        assertEquals("Failed to send message to client [Client{id=13, userReference=alice-reference}]."
            + " Cause: [IOException: Send failed]", this.logCapture.getMessage(1));

        //
        // Alice joins back.
        //

        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(aliceReference);
        this.roomManager.join(aliceSession, documentReference);
        verify(this.pingPongManager, times(2)).startPinging(aliceSession);
        verify(aliceSession, times(2)).addMessageHandler(this.messageHandlerCaptor.capture());
        aliceMessageHandler = this.messageHandlerCaptor.getValue();

        //
        // Alice presents herself again and asks for synchronization but fails to receive the second update.
        //

        aliceMessageHandler.onMessage(createIdMessage(19));

        doThrow(new IOException("Send failed again")).when(aliceBasicRemote).sendBinary(ByteBuffer.wrap(secondUpdate));
        syncMessage = createSyncStep1Message();
        aliceMessageHandler.onMessage(syncMessage);
        verify(aliceBasicRemote).sendBinary(ByteBuffer.wrap(firstUpdate));
        // Only one, from the first synchronization request.
        verify(aliceBasicRemote).sendBinary(ByteBuffer.wrap(Message.emptySyncStep2()));
        verify(this.pingPongManager, times(2)).stopPinging(aliceSession);
        verify(aliceSession, times(2)).close(any(CloseReason.class));
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(Message.leave(19L)));
        assertEquals(3, this.logCapture.size());
        assertEquals("Failed to replay stored update to client [Client{id=19, userReference=alice-reference}]."
            + " Cause: [IOException: Send failed again]", this.logCapture.getMessage(2));

        //
        // Carols leaves the room from her cluster node.
        //

        message = Message.leave(carol.getId());
        this.roomManager.get(documentReference).onMessage(carol, message);
        verify(bobBasicRemote).sendBinary(ByteBuffer.wrap(message));

        //
        // Bob sends another synchronization update message that exceeds the maximum history size of the room.
        //

        syncMessage = createSyncUpdateMessage("five");
        bobMessageHandler.onMessage(syncMessage);
        verify(this.pingPongManager, times(2)).stopPinging(bobSession);
        verify(bobSession).close(any(CloseReason.class));
        assertEquals(4, this.logCapture.size());
        assertEquals("Room [xwiki:Some.Page] has reached the maximum history size of [30] bytes. Closing.",
            this.logCapture.getMessage(3));

        //
        // Bob joins back and leaves the room.
        //

        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(bobReference);
        this.roomManager.join(bobSession, documentReference);
        this.roomManager.leave(bobSession);
        verify(this.pingPongManager, times(3)).stopPinging(bobSession);
        // Leaving the room is the consequence of the session being closed, so there's no need to close it again.
        verify(bobSession).close(any(CloseReason.class));
    }

    @Test
    void ignoreMessagesThatClientsDoNotSend() throws Exception
    {
        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        join(bobSession, "bob", 27);

        Client carol = new Client(mock(UserReference.class, "carol-reference"), 42L);
        Room room = this.roomManager.get(documentReference);
        room.onMessage(carol, createIdMessage(carol.getId()));

        // Only the server replies to a synchronization request, so a SYNC_STEP_2 is ignored whether the client is
        // connected to the current cluster node or to a different one.
        byte[] aliceSyncStep2 = createSyncStep2Message("alice");
        aliceMessageHandler.onMessage(aliceSyncStep2);
        byte[] carolSyncStep2 = createSyncStep2Message("carol");
        room.onMessage(carol, carolSyncStep2);

        // Only the server announces that a client left the room.
        byte[] aliceLeave = Message.leave(27L);
        aliceMessageHandler.onMessage(aliceLeave);

        byte[] aliceUnknown = new byte[] { 6, 1 };
        aliceMessageHandler.onMessage(aliceUnknown);

        for (byte[] message : List.of(aliceSyncStep2, carolSyncStep2, aliceLeave, aliceUnknown)) {
            // Not relayed to the other clients, neither directly nor through the other cluster nodes.
            verify(aliceSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(message));
            verify(bobSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(message));
            verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(message));
        }
        // Alice wasn't disconnected by her LEAVE message.
        verify(this.pingPongManager, never()).stopPinging(aliceSession);
    }

    @Test
    void closeAllSessionsWhenMaxHistorySizeIsReached() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(20L);

        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        join(bobSession, "bob", 27);
        Client carol = new Client(mock(UserReference.class, "carol-reference"), 42L);
        this.roomManager.get(this.documentReference).onMessage(carol, createIdMessage(carol.getId()));

        aliceMessageHandler.onMessage(createSyncUpdateMessage("first update"));
        verify(aliceSession, never()).close(any(CloseReason.class));
        verify(bobSession, never()).close(any(CloseReason.class));

        aliceMessageHandler.onMessage(createSyncUpdateMessage("second update"));

        // The clients connected to the current cluster node are notified that they were disconnected, so that they
        // reconnect. The clients connected to other cluster nodes are disconnected by their own cluster node, which
        // receives the same updates.
        for (Session session : List.of(aliceSession, bobSession)) {
            verify(session).close(this.closeReasonCaptor.capture());
            assertEquals(CloseReason.CloseCodes.TRY_AGAIN_LATER, this.closeReasonCaptor.getValue().getCloseCode());
            assertEquals("Disconnected from the room.", this.closeReasonCaptor.getValue().getReasonPhrase());
        }
        assertNull(this.roomManager.get(this.documentReference));
        assertEquals("Room [xwiki:Some.Page] has reached the maximum history size of [20] bytes. Closing.",
            this.logCapture.getMessage(0));

        // A new room is created when the clients reconnect.
        Session newBobSession = mockSession("new-bob");
        join(newBobSession, "bob", 31);
        Room newRoom = this.roomManager.get(this.documentReference);
        assertNotNull(newRoom);
        assertFalse(newRoom.isEmpty());
    }

    @Test
    void ignoreMessagesFromDisconnectedClients() throws Exception
    {
        when(this.configuration.getMaxHistorySize()).thenReturn(1000L);

        Session aliceSession = mockSession("alice");
        AbstractPartialBinaryMessageHandler aliceMessageHandler = join(aliceSession, "alice", 13);
        Session bobSession = mockSession("bob");
        join(bobSession, "bob", 27);

        // Alice is disconnected because she fails to receive an update. Her session is closed but she may still send
        // messages until the client side learns about it.
        byte[] carolUpdate = createSyncUpdateMessage("carol");
        Basic aliceBasicRemote = aliceSession.getBasicRemote();
        doThrow(new IOException("Send failed")).when(aliceBasicRemote).sendBinary(ByteBuffer.wrap(carolUpdate));
        Client carol = new Client(mock(UserReference.class, "carol-reference"), 42L);
        this.roomManager.get(this.documentReference).onMessage(carol, carolUpdate);
        verify(aliceSession).close(any(CloseReason.class));
        verify(bobSession, never()).close(any(CloseReason.class));

        byte[] aliceUpdate = createSyncUpdateMessage("alice");
        aliceMessageHandler.onMessage(aliceUpdate);

        // Not relayed to the clients still connected to the room, neither directly nor through the other cluster nodes.
        verify(bobSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(aliceUpdate));
        verify(this.observationManager, never()).notify(any(RoomMessageEvent.class), eq(aliceUpdate));
        // Not replayed to the clients that synchronize later.
        Session daveSession = mockSession("dave");
        AbstractPartialBinaryMessageHandler daveMessageHandler = join(daveSession, "dave", 51);
        daveMessageHandler.onMessage(createSyncStep1Message());
        verify(daveSession.getBasicRemote()).sendBinary(ByteBuffer.wrap(carolUpdate));
        verify(daveSession.getBasicRemote(), never()).sendBinary(ByteBuffer.wrap(aliceUpdate));

        assertEquals("Failed to send message to client [Client{id=13, userReference=alice-reference}]."
            + " Cause: [IOException: Send failed]", this.logCapture.getMessage(0));
    }

    private Session mockSession(String name)
    {
        Session session = mock(Session.class, name + "-session");
        when(session.getId()).thenReturn(name + "-session");
        Basic basicRemote = mock(Basic.class, name + "-basic-remote");
        when(session.getBasicRemote()).thenReturn(basicRemote);
        return session;
    }

    private AbstractPartialBinaryMessageHandler join(Session session, String userName, long clientId)
        throws Exception
    {
        UserReference userReference = mock(UserReference.class, userName + "-reference");
        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(userReference);
        this.roomManager.join(session, this.documentReference);
        verify(session).addMessageHandler(this.messageHandlerCaptor.capture());
        AbstractPartialBinaryMessageHandler messageHandler = this.messageHandlerCaptor.getValue();
        messageHandler.onMessage(createIdMessage(clientId));
        return messageHandler;
    }
}
