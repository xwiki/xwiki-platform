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

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint.Basic;
import jakarta.websocket.Session;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.websocket.AbstractPartialBinaryMessageHandler;
import org.xwiki.websocket.WebSocketContext;
import org.xwiki.yjs.websocket.internal.event.RoomMessageEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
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

        byte[] aliceUnknown = new byte[] { 5, 1 };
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
