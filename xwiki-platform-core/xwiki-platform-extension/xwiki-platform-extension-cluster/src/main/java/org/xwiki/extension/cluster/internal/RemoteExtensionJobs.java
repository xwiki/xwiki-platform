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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.classloader.ClassLoaderManager;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.ExtensionModified;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobFinished;
import org.xwiki.extension.cluster.internal.ExtensionClusterMessage.JobStarted;
import org.xwiki.extension.job.ExtensionRequest;
import org.xwiki.extension.job.InstallRequest;
import org.xwiki.extension.job.internal.AbstractExtensionJob;
import org.xwiki.extension.job.internal.InstallJob;
import org.xwiki.job.AbstractRequest;
import org.xwiki.job.Job;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.Request;

/**
 * Manages the {@link RemoteExtensionJob}s: one is started for each job another member of the cluster executes.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component(roles = RemoteExtensionJobs.class)
@Singleton
public class RemoteExtensionJobs
{
    @Inject
    private Provider<JobExecutor> jobExecutorProvider;

    @Inject
    private ComponentManager componentManager;

    @Inject
    private ClassLoaderManager classLoaderManager;

    @Inject
    private Logger logger;

    /**
     * The jobs which are not finished, in the order in which they were started.
     */
    private final Map<ClusterJobKey, RemoteExtensionJob> jobs = new LinkedHashMap<>();

    /**
     * @param message the information about the job executed by another member
     */
    public void onStarted(JobStarted message)
    {
        start(message);
    }

    /**
     * @param message the modification made by another member
     */
    public void onModified(ExtensionModified message)
    {
        RemoteExtensionJob job = get(message.key());

        if (job == null) {
            // The beginning of the job was missed, probably because this instance joined the cluster in the meantime
            job = start(new JobStarted(message.key(), InstallJob.JOBTYPE, new InstallRequest(),
                AbstractExtensionJob.ROOT_GROUP));
        }

        if (job != null) {
            job.addModification(message);
        }
    }

    /**
     * @param message the information about the job finished by another member
     */
    public void onFinished(JobFinished message)
    {
        RemoteExtensionJob job = get(message.key());

        if (job != null) {
            job.end();
        }
    }

    /**
     * End the jobs of a member which is not going to do it itself.
     *
     * @param member the identifier of the member which left the cluster
     */
    public void onMemberLeft(String member)
    {
        for (RemoteExtensionJob job : getAll()) {
            if (job.getKey().memberId().equals(member)) {
                this.logger.debug("Ending the job [{}] since the member executing it left the cluster", job.getKey());

                job.end();
            }
        }
    }

    /**
     * Make sure that everything other members did is taken into account before executing a job. Some of the
     * corresponding jobs might not be started yet, and wouldn't be before the end of the job about to be executed when
     * they are in a related group.
     */
    public void complete()
    {
        boolean completed = false;

        try {
            for (RemoteExtensionJob job : getAll()) {
                job.complete();
                completed = true;
            }
        } catch (InterruptedException e) {
            this.logger.warn("Interrupted while applying the modifications made by other members of the cluster");

            Thread.currentThread().interrupt();
        }

        if (completed) {
            // The class loader of the thread might have been replaced
            Thread.currentThread().setContextClassLoader(this.classLoaderManager.getURLClassLoader(null, false));
        }
    }

    private RemoteExtensionJob start(JobStarted message)
    {
        try {
            RemoteExtensionJob job = this.componentManager.getInstance(Job.class, RemoteExtensionJob.HINT);
            job.initialize(new JobStarted(message.key(), message.jobType(), toRemoteRequest(message.request()),
                message.path()), () -> remove(message.key()));

            synchronized (this.jobs) {
                this.jobs.put(message.key(), job);
            }

            this.jobExecutorProvider.get().execute(job);

            return job;
        } catch (Exception e) {
            remove(message.key());

            this.logger.error("Failed to start the counterpart of the job [{}] of type [{}]", message.key(),
                message.jobType(), e);

            return null;
        }
    }

    private Request toRemoteRequest(Request request)
    {
        AbstractRequest remoteRequest =
            request instanceof ExtensionRequest && request instanceof AbstractRequest abstractRequest ? abstractRequest
                : new InstallRequest(request);
        remoteRequest.setRemote(true);
        if (remoteRequest.getContext() == null) {
            // Make sure the job is always executed in its own context
            remoteRequest.setContext(Map.of());
        }

        return remoteRequest;
    }

    private RemoteExtensionJob get(ClusterJobKey key)
    {
        synchronized (this.jobs) {
            return this.jobs.get(key);
        }
    }

    private List<RemoteExtensionJob> getAll()
    {
        synchronized (this.jobs) {
            return new ArrayList<>(this.jobs.values());
        }
    }

    private void remove(ClusterJobKey key)
    {
        synchronized (this.jobs) {
            this.jobs.remove(key);
        }
    }
}
