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
package org.xwiki.extension.cluster.internal;

import java.io.Serializable;

import org.xwiki.observation.event.Event;

/**
 * Transports an {@link ExtensionClusterMessage} to the other members of the cluster.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class ExtensionClusterEvent implements Event, Serializable
{
    private static final long serialVersionUID = 1L;

    private final String senderId;

    private final long clock;

    private final ExtensionClusterMessage message;

    /**
     * Matches any {@link ExtensionClusterEvent}.
     */
    public ExtensionClusterEvent()
    {
        this(null, 0, null);
    }

    /**
     * @param senderId the identifier of the member sending the message
     * @param clock the value of the logical clock of the sender
     * @param message the message
     */
    public ExtensionClusterEvent(String senderId, long clock, ExtensionClusterMessage message)
    {
        this.senderId = senderId;
        this.clock = clock;
        this.message = message;
    }

    /**
     * @return the identifier of the member sending the message
     */
    public String getSenderId()
    {
        return this.senderId;
    }

    /**
     * @return the value of the logical clock of the sender when the message was sent
     */
    public long getClock()
    {
        return this.clock;
    }

    /**
     * @return the message
     */
    public ExtensionClusterMessage getMessage()
    {
        return this.message;
    }

    @Override
    public boolean matches(Object otherEvent)
    {
        return otherEvent instanceof ExtensionClusterEvent;
    }

    @Override
    public String toString()
    {
        return "%s from [%s]".formatted(this.message, this.senderId);
    }
}
