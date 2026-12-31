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

import java.util.Collection;
import java.util.List;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.ExtensionModified;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobFinished;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobStarted;
import org.xwiki.extension.event.ExtensionEvent;
import org.xwiki.extension.event.ExtensionInstalledEvent;
import org.xwiki.extension.event.ExtensionUninstalledEvent;
import org.xwiki.extension.event.ExtensionUpgradedEvent;
import org.xwiki.extension.job.InstallRequest;
import org.xwiki.extension.job.internal.AbstractExtensionJob;
import org.xwiki.extension.job.internal.InstallJob;
import org.xwiki.extension.job.internal.UninstallJob;
import org.xwiki.job.GroupedJob;
import org.xwiki.job.JobContext;
import org.xwiki.job.JobGroupPath;
import org.xwiki.job.event.JobEvent;
import org.xwiki.job.event.JobFinishedEvent;
import org.xwiki.job.event.JobStartedEvent;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.event.Event;

/**
 * Announces to the other members of the cluster the modifications made to extensions by the current one, after making
 * sure that no other member is doing the same.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(ExtensionClusterListener.NAME)
@Singleton
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class ExtensionClusterListener extends AbstractEventListener
{
    /**
     * The unique identifier of the event listener.
     */
    public static final String NAME = "extension.cluster";

    /**
     * The jobs which modify extensions. The type of the last one is defined by the XAR extension handler.
     */
    private static final Set<String> JOBS = Set.of(InstallJob.JOBTYPE, UninstallJob.JOBTYPE, "repairxar");

    private static final class CurrentJob
    {
        private final ClusterJobKey key;

        private int depth = 1;

        private CurrentJob(ClusterJobKey key)
        {
            this.key = key;
        }
    }

    @Inject
    private ExtensionClusterNetwork network;

    @Inject
    private ExtensionClusterLock lock;

    @Inject
    private RemoteExtensionJobs remoteJobs;

    @Inject
    private JobContext jobContext;

    /**
     * The job the current thread is executing. A job executed as part of another one does not need its own lock (which
     * could lead to a deadlock).
     */
    private final ThreadLocal<CurrentJob> currentJob = new ThreadLocal<>();

    /**
     * The default constructor.
     */
    public ExtensionClusterListener()
    {
        super(NAME, new JobStartedEvent(), new JobFinishedEvent(), new ExtensionInstalledEvent(),
            new ExtensionUpgradedEvent(), new ExtensionUninstalledEvent());
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        // Ignore what is done on behalf of other members
        if (!this.network.isEnabled() || this.network.isRemoteState()) {
            return;
        }

        if (event instanceof JobEvent jobEvent) {
            if (JOBS.contains(jobEvent.getJobType()) && !jobEvent.getRequest().isRemote()) {
                if (event instanceof JobStartedEvent) {
                    onJobStarted(jobEvent, source);
                } else {
                    onJobFinished();
                }
            }
        } else if (!(this.jobContext.getCurrentJob() instanceof RemoteExtensionJob)) {
            onExtensionModified((ExtensionEvent) event, data);
        }
    }

    private void onJobStarted(JobEvent event, Object source)
    {
        CurrentJob job = this.currentJob.get();

        if (job != null) {
            ++job.depth;
        } else {
            JobGroupPath path = source instanceof GroupedJob groupedJob ? groupedJob.getGroupPath() : null;
            if (path == null) {
                path = AbstractExtensionJob.ROOT_GROUP;
            }

            ClusterJobKey key = this.lock.acquire();
            this.currentJob.set(new CurrentJob(key));

            // The members which had the lock announced everything they did before releasing it
            this.remoteJobs.complete();

            this.network.send(new JobStarted(key, event.getJobType(), event.getRequest(), path));
        }
    }

    private void onJobFinished()
    {
        CurrentJob job = this.currentJob.get();

        if (job != null && --job.depth == 0) {
            this.currentJob.remove();

            try {
                this.network.send(new JobFinished(job.key));
            } finally {
                this.lock.release(job.key);
            }
        }
    }

    private void onExtensionModified(ExtensionEvent event, Object data)
    {
        CurrentJob job = this.currentJob.get();

        if (job != null) {
            this.network.send(new ExtensionModified(job.key, event, getPreviousExtensions(data)));
        } else {
            // The extension was not modified by a job (copy of a wiki, import of a XAR, etc.)
            ClusterJobKey key = this.network.createKey();
            JobGroupPath path = event.getNamespace() == null ? AbstractExtensionJob.ROOT_GROUP
                : new JobGroupPath(event.getNamespace(), AbstractExtensionJob.ROOT_GROUP);

            this.network.send(new JobStarted(key, InstallJob.JOBTYPE, new InstallRequest(), path));
            this.network.send(new ExtensionModified(key, event, getPreviousExtensions(data)));
            this.network.send(new JobFinished(key));
        }
    }

    private List<ExtensionId> getPreviousExtensions(Object data)
    {
        // The result must be serializable
        return data instanceof Collection<?> extensions ? List.copyOf(extensions.stream()
            .filter(Extension.class::isInstance).map(extension -> ((Extension) extension).getId()).toList())
            : List.of();
    }
}
