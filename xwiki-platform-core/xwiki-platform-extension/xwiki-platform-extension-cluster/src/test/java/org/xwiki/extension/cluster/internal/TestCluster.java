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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import org.xwiki.component.annotation.ComponentAnnotationLoader;
import org.xwiki.component.descriptor.DefaultComponentDescriptor;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.environment.Environment;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.InstalledExtension;
import org.xwiki.extension.LocalExtension;
import org.xwiki.extension.handler.ExtensionHandler;
import org.xwiki.extension.handler.internal.AbstractExtensionHandler;
import org.xwiki.extension.job.AbstractExtensionRequest;
import org.xwiki.extension.job.InstallRequest;
import org.xwiki.extension.job.UninstallRequest;
import org.xwiki.extension.repository.InstalledExtensionRepository;
import org.xwiki.extension.repository.LocalExtensionRepository;
import org.xwiki.extension.test.EmptyExtension;
import org.xwiki.job.Job;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.Request;
import org.xwiki.observation.EventListener;
import org.xwiki.observation.ObservationManager;
import org.xwiki.observation.event.Event;
import org.xwiki.observation.remote.LocalEventData;
import org.xwiki.observation.remote.NetworkChannel;
import org.xwiki.observation.remote.NetworkMember;
import org.xwiki.observation.remote.NetworkMemberJoinedEvent;
import org.xwiki.observation.remote.NetworkMemberLeftEvent;
import org.xwiki.observation.remote.RemoteEventData;
import org.xwiki.observation.remote.RemoteObservationManager;
import org.xwiki.observation.remote.RemoteObservationManagerConfiguration;
import org.xwiki.observation.remote.RemoteObservationManagerContext;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Several XWiki instances in the same JVM, sharing the same extension repository and exchanging serialized events.
 *
 * @version $Id$
 */
class TestCluster implements AutoCloseable
{
    /**
     * The type of the test extensions.
     */
    static final String TYPE = "test";

    /**
     * Remember what it was asked to do.
     */
    class TestHandler extends AbstractExtensionHandler
    {
        private final String memberId;

        final List<String> calls = new CopyOnWriteArrayList<>();

        /**
         * Block the calls, after registering them, while it's locked.
         */
        final ReentrantLock pause = new ReentrantLock();

        TestHandler(String memberId)
        {
            this.memberId = memberId;
        }

        // The sleep is not used to wait for something: it's the duration of the simulated operation
        @SuppressWarnings("java:S2925")
        private void call(String action, LocalExtension extension, String namespace, Request request)
        {
            this.calls.add("%s %s %s%s".formatted(action, extension.getId(), namespace,
                request.isRemote() ? " remote" : ""));

            this.pause.lock();
            this.pause.unlock();

            if (!request.isRemote()) {
                // Check that no other member is modifying the extensions
                enter(this.memberId);
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                exit();
            }
        }

        @Override
        public void install(LocalExtension extension, String namespace, Request request)
        {
            call("install", extension, namespace, request);
        }

        @Override
        public void uninstall(InstalledExtension extension, String namespace, Request request)
        {
            call("uninstall", extension, namespace, request);
        }

        @Override
        public void upgrade(Collection<InstalledExtension> previous, LocalExtension extension, String namespace,
            Request request)
        {
            call("upgrade " + previous.iterator().next().getId() + " to", extension, namespace, request);
        }

        @Override
        public void checkInstall(Extension extension, String namespace, Request request)
        {
            // Always allowed
        }

        @Override
        public void checkUninstall(InstalledExtension extension, String namespace, Request request)
        {
            // Always allowed
        }

        @Override
        public void initialize(LocalExtension extension, String namespace)
        {
            // Nothing to do
        }
    }

    /**
     * An XWiki instance.
     */
    class Member implements RemoteObservationManager
    {
        final String id;

        final MockitoComponentManager componentManager = new MockitoComponentManager();

        final TestHandler handler;

        /**
         * Block the reception of messages while it's locked.
         */
        final ReentrantLock pause = new ReentrantLock();

        private final ExecutorService inbox = Executors.newSingleThreadExecutor();

        Member(String id) throws Exception
        {
            this.id = id;
            this.handler = new TestHandler(id);

            new ComponentAnnotationLoader().initialize(this.componentManager, getClass().getClassLoader());
            // Loading the components registered another one
            this.componentManager.registerComponent(ComponentManager.class, this.componentManager);
            // The logs of all the members are received by each of them since they share the same JVM, which this
            // listener does not expect
            this.componentManager.unregisterComponent(EventListener.class, "ObservationContextListener");
            this.componentManager.registerMemoryConfigurationSource().setProperty("extension.repositories",
                List.of(""));
            this.componentManager.registerComponent(Environment.class, new TestEnvironment(id));
            this.componentManager.registerComponent(RemoteObservationManager.class, this);

            RemoteObservationManagerConfiguration configuration =
                this.componentManager.registerMockComponent(RemoteObservationManagerConfiguration.class);
            when(configuration.isEnabled()).thenReturn(true);
            when(configuration.getId()).thenReturn(id);

            DefaultComponentDescriptor<ExtensionHandler> descriptor = new DefaultComponentDescriptor<>();
            descriptor.setRoleType(ExtensionHandler.class);
            descriptor.setRoleHint(TYPE);
            this.componentManager.registerComponent(descriptor, this.handler);
        }

        <T> T get(Class<T> role) throws Exception
        {
            return this.componentManager.getInstance(role);
        }

        InstalledExtensionRepository installed() throws Exception
        {
            return get(InstalledExtensionRepository.class);
        }

        ExtensionId store(String extensionId, String version) throws Exception
        {
            ExtensionId extension = new ExtensionId(extensionId, version);
            get(LocalExtensionRepository.class).storeExtension(new EmptyExtension(extension, TYPE));

            return extension;
        }

        Job execute(String type, AbstractExtensionRequest request, ExtensionId extension, String namespace)
            throws Exception
        {
            request.setId(this.id, type, extension.toString());
            request.addExtension(extension);
            if (namespace != null) {
                request.addNamespace(namespace);
            }

            return get(JobExecutor.class).execute(type, request);
        }

        Job install(ExtensionId extension, String namespace) throws Exception
        {
            return execute("install", new InstallRequest(), extension, namespace);
        }

        Job uninstall(ExtensionId extension, String namespace) throws Exception
        {
            return execute("uninstall", new UninstallRequest(), extension, namespace);
        }

        private void receive(Event event, Object source, Object data)
        {
            this.inbox.execute(() -> {
                this.pause.lock();
                try {
                    Execution execution = get(Execution.class);
                    if (execution.getContext() == null) {
                        execution.setContext(new ExecutionContext());
                    }
                    RemoteObservationManagerContext context = get(RemoteObservationManagerContext.class);
                    context.pushRemoteState();
                    try {
                        get(ObservationManager.class).notify(event, source, data);
                    } finally {
                        context.popRemoteState();
                    }
                } catch (Exception e) {
                    failures.add(e);
                } finally {
                    this.pause.unlock();
                }
            });
        }

        // RemoteObservationManager

        @Override
        public void notify(LocalEventData localEvent)
        {
            try {
                if (localEvent.getEvent() instanceof ExtensionClusterEvent event
                    && !get(RemoteObservationManagerContext.class).isRemoteState() && members.containsKey(this.id)) {
                    byte[] message = serialize(event);
                    for (Member member : members.values()) {
                        if (member != this) {
                            member.receive(deserialize(message), null, null);
                        }
                    }
                }
            } catch (Exception e) {
                failures.add(e);
            }
        }

        @Override
        public void notify(RemoteEventData remoteEvent)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public void stopChannel(String channelId)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public void startChannel(String channelId)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public Collection<NetworkChannel> getChannels()
        {
            List<NetworkMember> channelMembers = members.keySet().stream().map(TestCluster::networkMember).toList();
            NetworkChannel channel = mock();
            when(channel.getMembers()).thenReturn(channelMembers);

            return List.of(channel);
        }
    }

    private class TestEnvironment implements Environment
    {
        private final File temporaryDirectory;

        private final File permanentDirectory;

        TestEnvironment(String id) throws IOException
        {
            this.temporaryDirectory = new File(directory, "tmp-" + id);
            this.permanentDirectory = new File(directory, "data-" + id);

            // Only the extension repository is shared
            Files.createDirectories(getExtensionRepository());
            Path extensionDirectory = this.permanentDirectory.toPath().resolve("extension");
            Files.createDirectories(extensionDirectory);
            Files.createSymbolicLink(extensionDirectory.resolve("repository"), getExtensionRepository());
        }

        @Override
        public File getTemporaryDirectory()
        {
            return this.temporaryDirectory;
        }

        @Override
        public File getPermanentDirectory()
        {
            return this.permanentDirectory;
        }

        @Override
        public URL getResource(String resourceName)
        {
            return null;
        }

        @Override
        public InputStream getResourceAsStream(String resourceName)
        {
            return null;
        }
    }

    final Collection<Exception> failures = new ConcurrentLinkedQueue<>();

    final AtomicInteger overlaps = new AtomicInteger();

    private String activeMember;

    private int activeCalls;

    private final Map<String, Member> members = new ConcurrentHashMap<>();

    private final Collection<Member> allMembers = new ConcurrentLinkedQueue<>();

    private final File directory;

    TestCluster(File directory)
    {
        this.directory = directory;
    }

    private synchronized void enter(String memberId)
    {
        // A member can execute several unrelated jobs at the same time
        if (this.activeCalls > 0 && !memberId.equals(this.activeMember)) {
            this.overlaps.incrementAndGet();
        }
        this.activeMember = memberId;
        ++this.activeCalls;
    }

    private synchronized void exit()
    {
        --this.activeCalls;
    }

    private static NetworkMember networkMember(String id)
    {
        NetworkMember member = mock();
        when(member.getId()).thenReturn(id);

        return member;
    }

    Member join(String id) throws Exception
    {
        Member newMember = new Member(id);
        this.allMembers.add(newMember);
        // Load what is already installed
        newMember.installed();
        // The listeners must be fully registered before receiving events from several threads
        newMember.get(ObservationManager.class).getListener("");

        this.members.put(id, newMember);
        for (Member member : this.members.values()) {
            if (member != newMember) {
                member.receive(new NetworkMemberJoinedEvent("channel"), null, networkMember(id));
            }
        }

        return newMember;
    }

    void leave(Member member)
    {
        this.members.remove(member.id);
        this.members.values()
            .forEach(other -> other.receive(new NetworkMemberLeftEvent("channel"), null, networkMember(member.id)));
    }

    Path getExtensionRepository()
    {
        return this.directory.toPath().toAbsolutePath().resolve("shared");
    }

    static byte[] serialize(Object object) throws IOException
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ObjectOutputStream stream = new ObjectOutputStream(output)) {
            stream.writeObject(object);
        }

        return output.toByteArray();
    }

    static ExtensionClusterEvent deserialize(byte[] content) throws Exception
    {
        try (ObjectInputStream stream = new ObjectInputStream(new ByteArrayInputStream(content))) {
            return (ExtensionClusterEvent) stream.readObject();
        }
    }

    @Override
    @SuppressWarnings("try")
    public void close() throws Exception
    {
        // Wait for everything in progress
        for (Member member : this.allMembers) {
            member.inbox.submit(() -> {
            }).get();
            member.get(RemoteExtensionJobs.class).complete();
        }

        for (Member member : this.allMembers) {
            member.inbox.shutdownNow();
            member.componentManager.dispose();
        }
    }
}
