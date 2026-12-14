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
package org.xwiki.yjs.websocket.internal.event;

import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.remote.RemoteObservationManagerContext;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.UserReference;
import org.xwiki.yjs.websocket.internal.Client;
import org.xwiki.yjs.websocket.internal.Room;
import org.xwiki.yjs.websocket.internal.RoomManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RoomListener}.
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
@ComponentTest
class RoomListenerTest
{
    @InjectMockComponents
    private RoomListener roomListener;

    @MockComponent
    private RoomManager roomManager;

    @MockComponent
    private RemoteObservationManagerContext remoteObservationManagerContext;

    private DocumentReference roomReference = new DocumentReference("test", "Some", "Room");

    @Mock(name = "alice")
    private UserReference alice;

    @Mock
    private Room room;

    @Test
    void onLocalMessage()
    {
        // The room handled the message already.
        this.roomListener.onEvent(new RoomMessageEvent(new Client(this.alice), this.roomReference), "local".getBytes(),
            null);
        verify(this.roomManager, never()).get(any(), anyBoolean());
    }

    @Test
    void onRemoteMessage()
    {
        when(this.remoteObservationManagerContext.isRemoteState()).thenReturn(true);
        when(this.roomManager.get(this.roomReference, true)).thenReturn(this.room);

        // Should re-broadcast the message to the room, creating it if needed.
        RoomMessageEvent event = new RoomMessageEvent(new Client(this.alice), this.roomReference);
        byte[] message = "remote".getBytes();
        this.roomListener.onEvent(event, message, null);
        verify(this.room).onMessage(event.getClient(), message);
    }
}
