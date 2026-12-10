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

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.observation.remote.RemoteObservationManagerContext;
import org.xwiki.yjs.websocket.internal.Room;
import org.xwiki.yjs.websocket.internal.RoomManager;

/**
 * Listens to {@link RoomMessageEvent} triggered by Yjs collaboration rooms and, if the event is remote (originates from
 * a different cluster node), re-broadcasts the message to clients connected to the current cluster node. The room
 * handles the message as any other: for example, it updates its script author from the script author tokens it
 * receives.
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
@Component
@Named(RoomListener.NAME)
@Singleton
public class RoomListener extends AbstractEventListener
{
    /**
     * The unique identifier of the listener.
     */
    public static final String NAME = "org.xwiki.yjs.websocket.internal.event.RoomListener";

    @Inject
    private RoomManager roomManager;

    @Inject
    private RemoteObservationManagerContext remoteObservationManagerContext;

    /**
     * Creates a new listener.
     */
    public RoomListener()
    {
        super(NAME, new RoomMessageEvent());
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        if (this.remoteObservationManagerContext.isRemoteState()
            && event instanceof RoomMessageEvent roomMessageEvent) {
            // Re-broadcast the message to clients connected to the current cluster node.
            Room room = this.roomManager.get(roomMessageEvent.getRoomReference(), true);
            room.onMessage(roomMessageEvent.getClient(), (byte[]) source);
        }
    }
}
