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

import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.observation.remote.LocalEventData;
import org.xwiki.observation.remote.NetworkMember;
import org.xwiki.observation.remote.RemoteObservationManager;
import org.xwiki.observation.remote.RemoteObservationManagerConfiguration;
import org.xwiki.observation.remote.RemoteObservationManagerContext;

/**
 * Gives access to the other members of the cluster, and maintains the logical (Lamport) clock used to order the
 * operations of the various members.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component(roles = ExtensionClusterNetwork.class)
@Singleton
public class ExtensionClusterNetwork
{
    @Inject
    private RemoteObservationManagerConfiguration configuration;

    @Inject
    private RemoteObservationManagerContext remoteContext;

    /**
     * Lazily loaded because its initialization starts the network channels.
     */
    @Inject
    private Provider<RemoteObservationManager> remoteObservationManagerProvider;

    private final AtomicLong clock = new AtomicLong();

    /**
     * @return true if this instance is part of a cluster
     */
    public boolean isEnabled()
    {
        return this.configuration.isEnabled();
    }

    /**
     * @return true if the current thread is handling an event sent by another member
     */
    public boolean isRemoteState()
    {
        return this.remoteContext.isRemoteState();
    }

    /**
     * @return the identifier of the current member
     */
    public String getMemberId()
    {
        return this.configuration.getId();
    }

    /**
     * @return the identifiers of the other members of the cluster
     */
    public Set<String> getOtherMembers()
    {
        return this.remoteObservationManagerProvider.get().getChannels().stream()
            .flatMap(channel -> channel.getMembers().stream()).map(NetworkMember::getId)
            .filter(id -> id != null && !id.equals(getMemberId())).collect(Collectors.toSet());
    }

    /**
     * @return a new key, greater than any key this member heard about
     */
    public ClusterJobKey createKey()
    {
        return new ClusterJobKey(this.clock.incrementAndGet(), getMemberId());
    }

    /**
     * Take into account the clock of another member. Must be called before handling its message.
     *
     * @param remoteClock the value of the clock of the other member
     */
    public void updateClock(long remoteClock)
    {
        this.clock.accumulateAndGet(remoteClock, Math::max);
    }

    /**
     * Send a message to all the other members, without waiting for them to handle it.
     *
     * @param message the message to send
     */
    public void send(ExtensionClusterMessage message)
    {
        ExtensionClusterEvent event = new ExtensionClusterEvent(getMemberId(), this.clock.get(), message);
        RemoteObservationManager remoteObservationManager = this.remoteObservationManagerProvider.get();

        // Nothing is sent in remote state, but answering to a message is precisely done while handling a remote event
        boolean remoteState = this.remoteContext.isRemoteState();
        if (remoteState) {
            this.remoteContext.popRemoteState();
        }

        try {
            remoteObservationManager.notify(new LocalEventData(event, null, null));
        } finally {
            if (remoteState) {
                this.remoteContext.pushRemoteState();
            }
        }
    }
}
