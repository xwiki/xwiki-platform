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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockReply;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.LockRequest;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Validate the protocol implemented by {@link ExtensionClusterLock}, from the point of view of the member "b".
 *
 * @version $Id$
 */
@ComponentTest
@Timeout(30)
class ExtensionClusterLockTest
{
    private static final ClusterJobKey KEY = new ClusterJobKey(10, "b");

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO);

    @InjectMockComponents
    private ExtensionClusterLock lock;

    @MockComponent
    private ExtensionClusterNetwork network;

    private final AtomicLong clock = new AtomicLong(10);

    @BeforeEach
    void beforeEach()
    {
        when(this.network.getOtherMembers()).thenReturn(Set.of("a"));
        when(this.network.createKey()).then(i -> new ClusterJobKey(this.clock.getAndIncrement(), "b"));
    }

    private CompletableFuture<ClusterJobKey> acquire()
    {
        CompletableFuture<ClusterJobKey> future = CompletableFuture.supplyAsync(() -> this.lock.acquire());
        verify(this.network, timeout(10000)).send(new LockRequest(KEY));

        return future;
    }

    private void assertWaiting(CompletableFuture<?> future)
    {
        assertWaiting(future, 50);
    }

    private void assertWaiting(CompletableFuture<?> future, long milliseconds)
    {
        assertThrows(TimeoutException.class, () -> future.get(milliseconds, TimeUnit.MILLISECONDS));
    }

    private void acquireAlone()
    {
        when(this.network.getOtherMembers()).thenReturn(Set.of());
        assertEquals(KEY, this.lock.acquire());
    }

    @Test
    void acquireWhenGranted() throws Exception
    {
        CompletableFuture<ClusterJobKey> future = acquire();
        assertWaiting(future);

        // Not about this request, or not from an expected member
        this.lock.onReply("a", new LockReply(new ClusterJobKey(9, "b"), true));
        this.lock.onReply("c", new LockReply(KEY, true));
        assertWaiting(future);

        this.lock.onReply("a", new LockReply(KEY, true));
        assertEquals(KEY, future.get(10, TimeUnit.SECONDS));
    }

    @Test
    void acquireWhenDeferred() throws Exception
    {
        this.lock.setAnswerTimeout(TimeUnit.MILLISECONDS.toNanos(500));

        CompletableFuture<ClusterJobKey> future = acquire();
        this.lock.onReply("a", new LockReply(KEY, false));

        // There is no timeout for a member which is known to be busy
        assertWaiting(future, 700);

        this.lock.onReply("a", new LockReply(KEY, true));
        assertEquals(KEY, future.get(10, TimeUnit.SECONDS));

        assertEquals("Waiting for the cluster member [a] to finish modifying extensions",
            this.logCapture.getMessage(0));
    }

    @Test
    void acquireWhenNoAnswer() throws Exception
    {
        this.lock.setAnswerTimeout(TimeUnit.MILLISECONDS.toNanos(50));

        assertEquals(KEY, acquire().get(10, TimeUnit.SECONDS));

        assertEquals("The cluster member [a] did not answer when asked if extensions can be modified, ignoring it."
            + " Its own extensions might not be synchronized.",
            this.logCapture.getMessage(0));
    }

    @Test
    void acquireWhenMemberLeaves() throws Exception
    {
        CompletableFuture<ClusterJobKey> future = acquire();
        this.lock.onReply("a", new LockReply(KEY, false));
        this.lock.onMemberLeft("a");

        assertEquals(KEY, future.get(10, TimeUnit.SECONDS));
        this.logCapture.ignoreAllMessages();
    }

    @Test
    void acquireWhenMemberJoins() throws Exception
    {
        CompletableFuture<ClusterJobKey> future = acquire();
        this.lock.onMemberJoined("c");
        verify(this.network, times(2)).send(new LockRequest(KEY));

        this.lock.onReply("a", new LockReply(KEY, true));
        assertWaiting(future);

        this.lock.onReply("c", new LockReply(KEY, true));
        assertEquals(KEY, future.get(10, TimeUnit.SECONDS));
    }

    @Test
    void acquireWhenInterrupted() throws Exception
    {
        CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
        Thread thread = new Thread(() -> {
            this.lock.acquire();
            interrupted.complete(Thread.currentThread().isInterrupted());
        });
        thread.start();
        verify(this.network, timeout(10000)).send(new LockRequest(KEY));
        thread.interrupt();

        assertTrue(interrupted.get(10, TimeUnit.SECONDS));
        assertEquals("Interrupted while waiting for the agreement of the cluster members [a] to modify extensions",
            this.logCapture.getMessage(0));
    }

    @Test
    void onRequestWhenLocked()
    {
        acquireAlone();

        // Even if the request is older, since the lock is already acquired
        ClusterJobKey deferred = new ClusterJobKey(5, "a");
        ClusterJobKey leaving = new ClusterJobKey(6, "c");
        this.lock.onRequest(new LockRequest(deferred));
        this.lock.onRequest(new LockRequest(leaving));

        verify(this.network).send(new LockReply(deferred, false));
        verify(this.network).send(new LockReply(leaving, false));

        this.lock.onMemberLeft("c");
        verify(this.network, never()).send(new LockReply(deferred, true));
        this.lock.release(KEY);

        verify(this.network).send(new LockReply(deferred, true));
        verify(this.network, never()).send(new LockReply(leaving, true));
    }

    @Test
    void onRequestWhenWaiting() throws Exception
    {
        CompletableFuture<ClusterJobKey> future = acquire();

        ClusterJobKey older = new ClusterJobKey(10, "a");
        ClusterJobKey younger = new ClusterJobKey(10, "c");
        this.lock.onRequest(new LockRequest(older));
        this.lock.onRequest(new LockRequest(younger));

        verify(this.network).send(new LockReply(older, true));
        verify(this.network).send(new LockReply(younger, false));

        this.lock.onReply("a", new LockReply(KEY, true));
        this.lock.release(future.get(10, TimeUnit.SECONDS));

        verify(this.network).send(new LockReply(younger, true));
    }

    @Test
    void onRequestFromUnknownMemberWhenWaiting() throws Exception
    {
        CompletableFuture<ClusterJobKey> future = acquire();

        // The member goes first, so its agreement is needed even if nothing indicated yet that it exists
        this.lock.onRequest(new LockRequest(new ClusterJobKey(1, "c")));
        verify(this.network, times(2)).send(new LockRequest(KEY));

        this.lock.onReply("a", new LockReply(KEY, true));
        assertWaiting(future);
        this.lock.onReply("c", new LockReply(KEY, true));
        assertEquals(KEY, future.get(10, TimeUnit.SECONDS));
    }
}
