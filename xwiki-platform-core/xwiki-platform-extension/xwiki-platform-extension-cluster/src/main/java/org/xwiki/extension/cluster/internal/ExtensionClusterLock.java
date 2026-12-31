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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockReply;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockRequest;

/**
 * Guarantees that only one member of the cluster at a time executes jobs modifying extensions.
 * <p>
 * The job groups allow a member to execute at the same time jobs which are about different namespaces, and this lock
 * does not prevent it. But it cannot be extended to jobs executed by different members: the descriptor of an extension
 * contains its state on all the namespaces, so a member would lose what another one is writing in it.
 * <p>
 * This is the Ricart-Agrawala algorithm: a member needs the agreement of all the others, and each of them agrees unless
 * it is executing a job or is waiting to execute one which was requested before, in which case it agrees when that job
 * is done. There is no central lock, so nothing remains locked when a member disappears.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component(roles = ExtensionClusterLock.class)
@Singleton
public class ExtensionClusterLock
{
    /**
     * How long to wait for the first answer of a member. This only protects from members which are not able to answer
     * (they are supposed to do it right away, even when it is to indicate that they are busy).
     */
    private static final long DEFAULT_ANSWER_TIMEOUT = TimeUnit.SECONDS.toNanos(30);

    private static final class Entry
    {
        private final ClusterJobKey key;

        private boolean acquired;

        /**
         * The members which did not agree yet, with the time after which they are ignored. That time is null for those
         * which answered that they are busy.
         */
        private final Map<String, Long> awaitedMembers = new HashMap<>();

        private Entry(ClusterJobKey key)
        {
            this.key = key;
        }
    }

    @Inject
    private ExtensionClusterNetwork network;

    @Inject
    private Logger logger;

    private long answerTimeout = DEFAULT_ANSWER_TIMEOUT;

    /**
     * Protects the state. Messages are never sent while holding it, since the thread receiving messages needs it.
     */
    private final ReentrantLock lock = new ReentrantLock();

    private final Condition changed = this.lock.newCondition();

    /**
     * The jobs of this member which are executing or waiting for the agreement of other members.
     */
    private final Map<ClusterJobKey, Entry> entries = new HashMap<>();

    /**
     * The requests of other members which are waiting for the end of a job of this member.
     */
    private final Set<ClusterJobKey> deferredRequests = new TreeSet<>();

    /**
     * @param timeout how long to wait for the first answer of a member, in nanoseconds
     */
    void setAnswerTimeout(long timeout)
    {
        this.answerTimeout = timeout;
    }

    /**
     * Wait until no other member executes a job, and prevent them from starting one. If the thread is
     * interrupted, the method returns without waiting any longer and the thread remains interrupted.
     *
     * @return the key to use to {@link #release(ClusterJobKey) release} the lock
     */
    public ClusterJobKey acquire()
    {
        Set<String> members = this.network.getOtherMembers();

        Entry entry;
        this.lock.lock();
        try {
            // The key must be created and registered atomically: a request handled before that is necessarily older
            // than the key, and one handled after that is compared with it
            entry = new Entry(this.network.createKey());
            members.forEach(member -> await(entry, member));
            this.entries.put(entry.key, entry);
        } finally {
            this.lock.unlock();
        }

        // Sent even if there does not seem to be any other member, in case one just joined
        this.network.send(new LockRequest(entry.key));

        this.lock.lock();
        try {
            while (!entry.awaitedMembers.isEmpty()) {
                if (this.changed.awaitNanos(getRemainingTime(entry)) <= 0) {
                    ignoreLateMembers(entry);
                }
            }
        } catch (InterruptedException e) {
            this.logger.warn("Interrupted while waiting for the agreement of the cluster members {} to modify"
                + " extensions", List.copyOf(entry.awaitedMembers.keySet()));

            Thread.currentThread().interrupt();
        } finally {
            entry.acquired = true;
            entry.awaitedMembers.clear();
            this.lock.unlock();
        }

        return entry.key;
    }

    private void await(Entry entry, String member)
    {
        entry.awaitedMembers.put(member, System.nanoTime() + this.answerTimeout);
    }

    /**
     * @return the time left, in nanoseconds, before the first of the members which did not answer yet is ignored
     */
    private long getRemainingTime(Entry entry)
    {
        long now = System.nanoTime();

        return entry.awaitedMembers.values().stream().filter(Objects::nonNull).mapToLong(time -> time - now).min()
            .orElse(Long.MAX_VALUE);
    }

    private void ignoreLateMembers(Entry entry)
    {
        long now = System.nanoTime();

        entry.awaitedMembers.entrySet().removeIf(member -> {
            boolean late = member.getValue() != null && member.getValue() - now <= 0;
            if (late) {
                this.logger.warn("The cluster member [{}] did not answer when asked if extensions can be modified,"
                    + " ignoring it. Its own extensions might not be synchronized.", member.getKey());
            }

            return late;
        });
    }

    /**
     * Allow other members to execute jobs.
     *
     * @param key the key returned by {@link #acquire()}
     */
    public void release(ClusterJobKey key)
    {
        List<ClusterJobKey> granted = new ArrayList<>();
        List<Entry> repeated = new ArrayList<>();

        this.lock.lock();
        try {
            this.entries.remove(key);

            for (Iterator<ClusterJobKey> it = this.deferredRequests.iterator(); it.hasNext();) {
                ClusterJobKey request = it.next();
                if (isGranted(request)) {
                    granted.add(request);
                    repeated.addAll(getEntriesToRepeat(request));
                    it.remove();
                }
            }
        } finally {
            this.lock.unlock();
        }

        granted.forEach(request -> this.network.send(new LockReply(request, true)));
        sendRequests(repeated);
    }

    /**
     * Handle the request of another member.
     *
     * @param request the request
     */
    public void onRequest(LockRequest request)
    {
        boolean granted;
        List<Entry> repeated = List.of();

        this.lock.lock();
        try {
            granted = isGranted(request.key());
            if (granted) {
                repeated = getEntriesToRepeat(request.key());
            } else {
                this.deferredRequests.add(request.key());
            }
        } finally {
            this.lock.unlock();
        }

        this.network.send(new LockReply(request.key(), granted));
        sendRequests(repeated);
    }

    /**
     * Handle the answer of another member.
     *
     * @param member the identifier of the member
     * @param reply the answer
     */
    public void onReply(String member, LockReply reply)
    {
        this.lock.lock();
        try {
            Entry entry = this.entries.get(reply.key());
            if (entry != null && entry.awaitedMembers.containsKey(member)) {
                if (reply.granted()) {
                    entry.awaitedMembers.remove(member);
                } else {
                    entry.awaitedMembers.put(member, null);
                    this.logger.info("Waiting for the cluster member [{}] to finish modifying extensions", member);
                }

                this.changed.signalAll();
            }
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Take into account a new member, whose agreement is needed too.
     *
     * @param member the identifier of the member
     */
    public void onMemberJoined(String member)
    {
        List<Entry> repeated;

        this.lock.lock();
        try {
            repeated = this.entries.values().stream().filter(entry -> !entry.acquired).toList();
            repeated.forEach(entry -> await(entry, member));
        } finally {
            this.lock.unlock();
        }

        sendRequests(repeated);
    }

    /**
     * Forget everything about a member which is not part of the cluster anymore.
     *
     * @param member the identifier of the member
     */
    public void onMemberLeft(String member)
    {
        this.lock.lock();
        try {
            this.deferredRequests.removeIf(key -> key.memberId().equals(member));
            this.entries.values().forEach(entry -> entry.awaitedMembers.remove(member));

            this.changed.signalAll();
        } finally {
            this.lock.unlock();
        }
    }

    private void sendRequests(List<Entry> repeated)
    {
        Set<ClusterJobKey> sent = new TreeSet<>();
        for (Entry entry : repeated) {
            if (sent.add(entry.key)) {
                this.network.send(new LockRequest(entry.key));
            }
        }
    }

    private boolean isGranted(ClusterJobKey key)
    {
        return this.entries.values().stream().noneMatch(entry -> entry.acquired || entry.key.compareTo(key) < 0);
    }

    /**
     * When agreeing with a member while waiting to execute a job, that member has to be asked (again) for
     * its own agreement. This makes a difference when it was not known yet, or ignored because it was too slow.
     */
    private List<Entry> getEntriesToRepeat(ClusterJobKey key)
    {
        String member = key.memberId();

        List<Entry> repeated = this.entries.values().stream()
            .filter(entry -> !entry.acquired && !entry.awaitedMembers.containsKey(member)).toList();
        repeated.forEach(entry -> await(entry, member));

        return repeated;
    }
}
