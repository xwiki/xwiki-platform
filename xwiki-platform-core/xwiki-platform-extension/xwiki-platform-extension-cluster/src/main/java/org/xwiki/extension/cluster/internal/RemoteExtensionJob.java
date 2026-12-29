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
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.inject.Named;

import org.apache.commons.lang3.ArrayUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.extension.ExtensionException;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.InstallException;
import org.xwiki.extension.InstalledExtension;
import org.xwiki.extension.LocalExtension;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.ExtensionModified;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobStarted;
import org.xwiki.extension.event.ExtensionEvent;
import org.xwiki.extension.event.ExtensionInstallFailedEvent;
import org.xwiki.extension.event.ExtensionInstalledEvent;
import org.xwiki.extension.event.ExtensionInstallingEvent;
import org.xwiki.extension.event.ExtensionUninstallFailedEvent;
import org.xwiki.extension.event.ExtensionUninstalledEvent;
import org.xwiki.extension.event.ExtensionUninstallingEvent;
import org.xwiki.extension.event.ExtensionUpgradeFailedEvent;
import org.xwiki.extension.event.ExtensionUpgradedEvent;
import org.xwiki.extension.event.ExtensionUpgradingEvent;
import org.xwiki.extension.job.ExtensionRequest;
import org.xwiki.extension.job.internal.AbstractExtensionJob;
import org.xwiki.extension.repository.internal.installed.DefaultInstalledExtension;
import org.xwiki.extension.repository.internal.installed.DefaultInstalledExtensionRepository;
import org.xwiki.extension.repository.internal.local.DefaultLocalExtensionRepository;
import org.xwiki.job.DefaultJobStatus;
import org.xwiki.logging.LogLevel;
import org.xwiki.logging.event.LogEvent;

/**
 * The counterpart of a job executed by another member of the cluster. That other member is the only one modifying the
 * storage: this job waits for the modifications it announces and applies them to the memory of the current instance
 * (repositories, class loaders, components, etc.), until the other member indicates that its job is finished.
 * <p>
 * It has the same type, request and group as the original job, so that listeners are notified in the same conditions
 * and so that no conflicting job is executed by the current instance in the meantime.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(RemoteExtensionJob.HINT)
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class RemoteExtensionJob extends AbstractExtensionJob<ExtensionRequest, DefaultJobStatus<ExtensionRequest>>
{
    /**
     * The role hint of the component. It's not the type of the job, which is the one of the original job.
     */
    public static final String HINT = "extension.cluster.remote";

    private ClusterJobKey key;

    private String type;

    private Runnable finishedCallback;

    /**
     * The modifications to apply, an empty element indicating the end of the job.
     */
    private final BlockingQueue<Optional<ExtensionModified>> modifications = new LinkedBlockingQueue<>();

    private final AtomicReference<Thread> executionThread = new AtomicReference<>();

    private final CountDownLatch done = new CountDownLatch(1);

    /**
     * @param started the information about the job executed by the other member
     * @param finishedCallback called when this job is finished
     */
    public void initialize(JobStarted started, Runnable finishedCallback)
    {
        this.key = started.key();
        this.type = started.jobType();
        this.finishedCallback = finishedCallback;

        initialize(started.request());

        // Based on the request by default, which is not enough to know the group of any type of job
        this.groupPath = started.path();
    }

    @Override
    public String getType()
    {
        return this.type;
    }

    /**
     * @return the identifier of the job executed by the other member
     */
    public ClusterJobKey getKey()
    {
        return this.key;
    }

    /**
     * @param modification a modification made by the other member
     */
    public void addModification(ExtensionModified modification)
    {
        this.modifications.add(Optional.of(modification));
    }

    /**
     * Indicate that there won't be any other modification.
     */
    public void end()
    {
        this.modifications.add(Optional.empty());
    }

    /**
     * Execute the job, unless another thread already did or is doing it.
     */
    @Override
    public void run()
    {
        if (this.executionThread.compareAndSet(null, Thread.currentThread())) {
            try {
                super.run();

                logErrors();
            } finally {
                this.finishedCallback.run();
                this.done.countDown();
            }
        }
    }

    /**
     * What is logged during the execution of a job is only available in its status, but nobody on this instance is
     * looking at it since the job was started by another member.
     */
    private void logErrors()
    {
        for (LogEvent event : getStatus().getLogTail().getLogEvents(LogLevel.ERROR)) {
            this.logger.error(event.getMarker(), event.getMessage(),
                ArrayUtils.add(event.getArgumentArray(), event.getThrowable()));
        }
    }

    /**
     * Make sure the job is finished: execute it in the current thread if it's not started yet, or wait for the thread
     * executing it. Does nothing when called by the job itself.
     *
     * @throws InterruptedException when the thread is interrupted while waiting
     */
    public void complete() throws InterruptedException
    {
        run();

        if (this.executionThread.get() != Thread.currentThread()) {
            this.done.await();
        }
    }

    @Override
    protected void runInternal() throws Exception
    {
        for (Optional<ExtensionModified> modification = this.modifications.take(); modification.isPresent();
            modification = this.modifications.take()) {
            apply(modification.get());
        }
    }

    private void apply(ExtensionModified modification)
    {
        ExtensionEvent event = modification.event();
        ExtensionId extensionId = event.getExtensionId();
        String namespace = event.getNamespace();

        try {
            if (event instanceof ExtensionUninstalledEvent) {
                uninstall(extensionId, namespace);
            } else {
                install(extensionId, modification.previousExtensions(), namespace);
            }
        } catch (Exception e) {
            // Try to apply the other modifications anyway, to be as close as possible to the state of the cluster
            this.logger.error("Failed to apply the event [{}] sent by the cluster member [{}] for extension [{}] on"
                + " namespace [{}]", event.getClass().getSimpleName(), this.key.memberId(), extensionId, namespace, e);
        }
    }

    private DefaultInstalledExtensionRepository getInstalledRepository()
    {
        return (DefaultInstalledExtensionRepository) this.installedExtensionRepository;
    }

    private void uninstall(ExtensionId extensionId, String namespace) throws ExtensionException
    {
        InstalledExtension installedExtension = this.installedExtensionRepository.getInstalledExtension(extensionId);

        if (installedExtension == null || !installedExtension.isInstalled(namespace)) {
            // Already up to date, when this instance was started after the modification for example
            return;
        }

        this.observationManager.notify(new ExtensionUninstallingEvent(extensionId, namespace), installedExtension);

        boolean success = false;
        try {
            this.extensionHandlerManager.uninstall(installedExtension, namespace, getRequest());
            getInstalledRepository().unloadInstalledExtension(extensionId, namespace);

            success = true;
        } finally {
            this.observationManager.notify(success ? new ExtensionUninstalledEvent(extensionId, namespace)
                : new ExtensionUninstallFailedEvent(extensionId, namespace), installedExtension);
        }
    }

    private void install(ExtensionId extensionId, List<ExtensionId> previousIds, String namespace)
        throws ExtensionException
    {
        InstalledExtension currentExtension = this.installedExtensionRepository.getInstalledExtension(extensionId);
        boolean upToDate = currentExtension != null && currentExtension.isInstalled(namespace)
            && currentExtension.isValid(namespace) && !previousIds.contains(extensionId);

        LocalExtension extension =
            ((DefaultLocalExtensionRepository) this.localExtensionRepository).reloadExtension(extensionId);

        if (extension == null) {
            throw new InstallException(("The extension [%s] cannot be found in the local extension repository. Make"
                + " sure that all the members of the cluster share the same one.").formatted(extensionId));
        }

        if (!DefaultInstalledExtension.isInstalled(extension, namespace)) {
            // The storage is always right: the extension was uninstalled or replaced since then, and the corresponding
            // modification will come next
            this.logger.debug("The extension [{}] is not installed anymore on namespace [{}]", extensionId, namespace);
        } else if (upToDate) {
            // Only the properties might have changed
            getInstalledRepository().loadInstalledExtension(extensionId, namespace);
        } else {
            install(extension, getPreviousExtensions(previousIds, namespace), namespace);
        }
    }

    private Collection<InstalledExtension> getPreviousExtensions(List<ExtensionId> previousIds, String namespace)
    {
        List<InstalledExtension> previousExtensions = new ArrayList<>(previousIds.size());
        for (ExtensionId previousId : previousIds) {
            InstalledExtension previousExtension = this.installedExtensionRepository.getInstalledExtension(previousId);
            if (previousExtension != null && previousExtension.isInstalled(namespace)) {
                previousExtensions.add(previousExtension);
            }
        }

        return previousExtensions;
    }

    private void install(LocalExtension extension, Collection<InstalledExtension> previousExtensions, String namespace)
        throws InstallException
    {
        ExtensionId extensionId = extension.getId();
        boolean upgrade = !previousExtensions.isEmpty();
        Object data = upgrade ? previousExtensions : null;

        this.observationManager.notify(upgrade ? new ExtensionUpgradingEvent(extensionId, namespace)
            : new ExtensionInstallingEvent(extensionId, namespace), extension, data);

        InstalledExtension installedExtension = null;
        try {
            if (upgrade) {
                this.extensionHandlerManager.upgrade(previousExtensions, extension, namespace, getRequest());
                for (InstalledExtension previousExtension : previousExtensions) {
                    getInstalledRepository().unloadInstalledExtension(previousExtension.getId(), namespace);
                }
            } else {
                this.extensionHandlerManager.install(extension, namespace, getRequest());
            }

            installedExtension = getInstalledRepository().loadInstalledExtension(extensionId, namespace);
        } finally {
            if (installedExtension != null) {
                this.observationManager.notify(upgrade ? new ExtensionUpgradedEvent(extensionId, namespace)
                    : new ExtensionInstalledEvent(extensionId, namespace), installedExtension, data);
            } else {
                this.observationManager.notify(upgrade ? new ExtensionUpgradeFailedEvent(extensionId, namespace)
                    : new ExtensionInstallFailedEvent(extensionId, namespace), extension, data);
            }
        }
    }
}
