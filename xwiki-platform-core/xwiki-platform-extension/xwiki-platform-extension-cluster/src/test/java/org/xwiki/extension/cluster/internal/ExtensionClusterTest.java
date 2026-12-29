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

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.InstalledExtension;
import org.xwiki.extension.LocalExtension;
import org.xwiki.extension.cluster.internal.TestCluster.Member;
import org.xwiki.extension.event.ExtensionInstalledEvent;
import org.xwiki.extension.event.ExtensionInstallingEvent;
import org.xwiki.extension.repository.LocalExtensionRepository;
import org.xwiki.job.Job;
import org.xwiki.job.JobExecutor;
import org.xwiki.observation.ObservationManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validate the synchronization of the extensions between several instances sharing the same storage.
 *
 * @version $Id$
 */
@ExtendWith(XWikiTempDirExtension.class)
@Timeout(60)
class ExtensionClusterTest
{
    private static final String WIKI = "wiki:test";

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO);

    @XWikiTempDir
    private File directory;

    private TestCluster cluster;

    private Member member1;

    private Member member2;

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.cluster = new TestCluster(this.directory);
        this.member1 = this.cluster.join("member1");
        this.member2 = this.cluster.join("member2");
    }

    @AfterEach
    void afterEach() throws Exception
    {
        this.cluster.close();

        // Only warnings and errors are unexpected
        this.logCapture.ignoreAllMessages(List.of(event -> event.getLevel() == Level.INFO));

        assertEquals(List.of(), List.copyOf(this.cluster.failures));
    }

    private void waitUntil(Callable<Boolean> condition) throws Exception
    {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!condition.call()) {
            assertTrue(System.nanoTime() < end, "Timeout");
            Thread.sleep(5);
        }
    }

    private void success(Job job) throws Exception
    {
        job.join();
        if (job.getStatus().getError() != null) {
            throw new AssertionError("Failed to execute the job", job.getStatus().getError());
        }
    }

    private boolean isInstalled(Member member, ExtensionId extension, String namespace) throws Exception
    {
        InstalledExtension installed = member.installed().getInstalledExtension(extension);

        return installed != null && installed.isInstalled(namespace);
    }

    private Map<Path, Object> getStorageState() throws Exception
    {
        Map<Path, Object> state = new TreeMap<>();
        try (Stream<Path> files = Files.walk(this.cluster.getExtensionRepository())) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                // The key identifies the file itself, which would change if it was replaced
                state.put(file, List.of(Files.getLastModifiedTime(file), Files.readString(file),
                    String.valueOf(Files.readAttributes(file, "fileKey").get("fileKey"))));
            }
        }

        return state;
    }

    @Test
    void installUpgradeAndUninstall() throws Exception
    {
        ExtensionId version1 = this.member1.store("extension", "1.0");
        ExtensionId version2 = this.member1.store("extension", "2.0");

        success(this.member1.install(version1, WIKI));
        waitUntil(() -> isInstalled(this.member2, version1, WIKI));

        InstalledExtension installed = this.member2.installed().getInstalledExtension("extension", WIKI);
        assertTrue(installed.isValid(WIKI));
        assertFalse(installed.isDependency(WIKI));
        assertNull(this.member2.installed().getInstalledExtension("extension", "wiki:other"));

        success(this.member1.install(version2, WIKI));
        waitUntil(() -> isInstalled(this.member2, version2, WIKI));
        assertFalse(isInstalled(this.member2, version1, WIKI));

        // The other member can take over
        success(this.member2.uninstall(version2, WIKI));
        waitUntil(() -> !isInstalled(this.member1, version2, WIKI));
        assertNull(this.member1.installed().getInstalledExtension("extension", WIKI));

        assertEquals(List.of("install extension/1.0 wiki:test", "upgrade extension/1.0 to extension/2.0 wiki:test",
            "uninstall extension/2.0 wiki:test remote"), normalize(this.member1.handler.calls));
        assertEquals(
            List.of("install extension/1.0 wiki:test remote",
                "upgrade extension/1.0 to extension/2.0 wiki:test remote", "uninstall extension/2.0 wiki:test"),
            normalize(this.member2.handler.calls));
    }

    private List<String> normalize(List<String> calls)
    {
        return calls.stream().map(call -> call.replace("-", "/")).toList();
    }

    @Test
    void onlyOneMemberWritesInTheStorage() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");
        Map<Path, Object> state;

        this.member2.handler.pause.lock();
        try {
            // The job does not wait for the other member to be up to date
            success(this.member1.install(extension, null));
            state = getStorageState();
            assertFalse(isInstalled(this.member2, extension, null));
        } finally {
            this.member2.handler.pause.unlock();
        }

        // The job of the other member has the same identifier
        List<String> jobId = List.of("member1", "install", extension.toString());
        waitUntil(() -> isInstalled(this.member2, extension, null)
            && this.member2.get(JobExecutor.class).getJob(jobId) == null);

        assertEquals(state, getStorageState());
    }

    @Test
    void waitForTheAgreementOfOtherMembers() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");

        this.member2.pause.lock();
        try {
            Job job = this.member1.install(extension, WIKI);
            assertFalse(job.join(200, TimeUnit.MILLISECONDS));
            assertEquals(List.of(), this.member1.handler.calls);
        } finally {
            this.member2.pause.unlock();
        }

        waitUntil(() -> isInstalled(this.member1, extension, WIKI) && isInstalled(this.member2, extension, WIKI));
    }

    @Test
    void memberLeavesWhileExecutingAJob() throws Exception
    {
        ExtensionId extension1 = this.member1.store("extension1", "1.0");
        ExtensionId extension2 = this.member2.store("extension2", "1.0");

        Job job1;
        this.member1.handler.pause.lock();
        try {
            job1 = this.member1.install(extension1, WIKI);
            waitUntil(() -> !this.member1.handler.calls.isEmpty());

            Job job2 = this.member2.install(extension2, WIKI);
            assertFalse(job2.join(200, TimeUnit.MILLISECONDS));

            this.cluster.leave(this.member1);

            success(job2);
            assertTrue(isInstalled(this.member2, extension2, WIKI));
            assertFalse(isInstalled(this.member2, extension1, WIKI));
        } finally {
            this.member1.handler.pause.unlock();
        }

        success(job1);
    }

    @Test
    void concurrentJobsAreNotExecutedAtTheSameTime() throws Exception
    {
        Member member3 = this.cluster.join("member3");
        List<Member> members = List.of(this.member1, this.member2, member3);

        List<ExtensionId> extensions = new ArrayList<>();
        List<Job> jobs = new ArrayList<>();
        for (int i = 0; i < 10; ++i) {
            for (Member member : members) {
                ExtensionId extension = member.store("extension-" + member.id + '-' + i, "1.0");
                extensions.add(extension);
                // Mix related and unrelated job groups
                jobs.add(member.install(extension, i % 3 == 0 ? null : WIKI + i));
            }
        }

        for (Job job : jobs) {
            success(job);
        }

        assertEquals(0, this.cluster.overlaps.get());
        for (Member member : members) {
            for (ExtensionId extension : extensions) {
                waitUntil(() -> member.installed().getInstalledExtension(extension) != null);
            }
        }
    }

    @Test
    void concurrentInstallsOfTheSameExtension() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");
        // Make sure both members know the extension
        success(this.member1.install(extension, WIKI));

        List<Job> jobs = new ArrayList<>();
        Set<String> namespaces = new TreeSet<>(Set.of(WIKI));
        for (int i = 0; i < 10; ++i) {
            for (Member member : List.of(this.member1, this.member2)) {
                String namespace = "wiki:" + member.id + i;
                namespaces.add(namespace);
                jobs.add(member.install(extension, namespace));
            }
        }
        for (Job job : jobs) {
            success(job);
        }

        // All the namespaces are in the descriptor
        InstalledExtension stored = this.cluster.join("member3").installed().getInstalledExtension(extension);
        assertEquals(namespaces, new TreeSet<>(stored.getNamespaces()));
    }

    @Test
    void installTheSameExtensionOnSeveralMembers() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");

        // The second member must know about the first install to not lose it when modifying the descriptor
        success(this.member1.install(extension, "wiki:1"));
        success(this.member2.install(extension, "wiki:2"));
        waitUntil(() -> isInstalled(this.member1, extension, "wiki:2"));
        success(this.member1.uninstall(extension, "wiki:1"));
        success(this.member2.install(extension, "wiki:3"));

        InstalledExtension stored = this.cluster.join("member3").installed().getInstalledExtension(extension);
        assertEquals(List.of("wiki:2", "wiki:3"), stored.getNamespaces().stream().sorted().toList());
    }

    @Test
    void memberJoinsWhileExecutingAJob() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");

        Job job;
        Member member3;
        this.member1.handler.pause.lock();
        try {
            job = this.member1.install(extension, WIKI);
            waitUntil(() -> !this.member1.handler.calls.isEmpty());

            // Missed the beginning of the job
            member3 = this.cluster.join("member3");
            assertFalse(isInstalled(member3, extension, WIKI));
        } finally {
            this.member1.handler.pause.unlock();
        }

        success(job);
        waitUntil(() -> isInstalled(member3, extension, WIKI));
    }

    @Test
    void extensionMissingFromTheSharedRepository() throws Exception
    {
        ExtensionId extension = new ExtensionId("missing", "1.0");
        ClusterJobKey key = new ClusterJobKey(42, "other");

        RemoteExtensionJobs jobs = this.member1.get(RemoteExtensionJobs.class);
        jobs.onModified(new ExtensionClusterMessage.ExtensionModified(key,
            new ExtensionInstalledEvent(extension, WIKI), List.of()));
        jobs.onFinished(new ExtensionClusterMessage.JobFinished(key));
        jobs.complete();

        List<ILoggingEvent> errors = IntStream.range(0, this.logCapture.size()).mapToObj(this.logCapture::getLogEvent)
            .filter(event -> event.getLevel() == Level.ERROR).toList();
        assertEquals(1, errors.size());
        assertEquals("Failed to apply the event [ExtensionInstalledEvent] sent by the cluster member [other] for"
            + " extension [missing/1.0] on namespace [wiki:test]", errors.get(0).getFormattedMessage());
        assertEquals("InstallException: The extension [missing/1.0] cannot be found in the local extension repository."
            + " Make sure that all the members of the cluster share the same one.",
            errors.get(0).getThrowableProxy().getClassName().replaceAll(".*\\.", "") + ": "
                + errors.get(0).getThrowableProxy().getMessage());
        this.logCapture.ignoreAllMessages();
    }

    @Test
    void modificationOutsideOfAJob() throws Exception
    {
        ExtensionId extension = this.member1.store("extension", "1.0");
        LocalExtension localExtension = this.member1.get(LocalExtensionRepository.class).getLocalExtension(extension);

        this.member1.get(Execution.class).setContext(new ExecutionContext());
        ObservationManager observation = this.member1.get(ObservationManager.class);
        observation.notify(new ExtensionInstallingEvent(extension, WIKI), localExtension);
        InstalledExtension installed =
            this.member1.installed().installExtension(localExtension, WIKI, true, Map.of("key", "value"));
        observation.notify(new ExtensionInstalledEvent(extension, WIKI), installed);

        waitUntil(() -> isInstalled(this.member2, extension, WIKI));

        InstalledExtension otherInstalled = this.member2.installed().getInstalledExtension(extension);
        assertNotNull(otherInstalled);
        assertTrue(otherInstalled.isDependency(WIKI));
        assertEquals("value", otherInstalled.getNamespaceProperty("key", WIKI));
    }
}
