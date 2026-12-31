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

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.ExtensionModified;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobFinished;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobStarted;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockReply;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockRequest;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.observation.remote.NetworkMember;
import org.xwiki.observation.remote.NetworkMemberJoinedEvent;
import org.xwiki.observation.remote.NetworkMemberLeftEvent;

/**
 * Handles the messages sent by the other members of the cluster, as well as their arrivals and departures.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(RemoteExtensionClusterListener.NAME)
@Singleton
public class RemoteExtensionClusterListener extends AbstractEventListener
{
    /**
     * The unique identifier of the event listener.
     */
    public static final String NAME = "extension.cluster.remote";

    @Inject
    private ExtensionClusterNetwork network;

    @Inject
    private ExtensionClusterLock lock;

    @Inject
    private RemoteExtensionJobs remoteJobs;

    /**
     * The default constructor.
     */
    public RemoteExtensionClusterListener()
    {
        super(NAME, new ExtensionClusterEvent(), new NetworkMemberJoinedEvent(), new NetworkMemberLeftEvent());
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        if (event instanceof ExtensionClusterEvent clusterEvent) {
            onMessage(clusterEvent);
        } else if (data instanceof NetworkMember member && !this.network.getMemberId().equals(member.getId())) {
            if (event instanceof NetworkMemberJoinedEvent) {
                this.lock.onMemberJoined(member.getId());
            } else if (!this.network.getOtherMembers().contains(member.getId())) {
                // The member is not reachable through another channel
                this.remoteJobs.onMemberLeft(member.getId());
                this.lock.onMemberLeft(member.getId());
            }
        }
    }

    private void onMessage(ExtensionClusterEvent event)
    {
        this.network.updateClock(event.getClock());

        ExtensionClusterMessage message = event.getMessage();
        if (message instanceof LockRequest request) {
            this.lock.onRequest(request);
        } else if (message instanceof LockReply reply) {
            this.lock.onReply(event.getSenderId(), reply);
        } else if (message instanceof JobStarted started) {
            this.remoteJobs.onStarted(started);
        } else if (message instanceof ExtensionModified modified) {
            this.remoteJobs.onModified(modified);
        } else if (message instanceof JobFinished finished) {
            this.remoteJobs.onFinished(finished);
        }
    }
}
