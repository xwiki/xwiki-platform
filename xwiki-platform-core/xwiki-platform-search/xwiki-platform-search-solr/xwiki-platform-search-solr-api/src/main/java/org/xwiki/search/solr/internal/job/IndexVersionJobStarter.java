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
package org.xwiki.search.solr.internal.job;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.job.JobException;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.event.status.JobStatus;
import org.xwiki.search.solr.internal.api.SolrIndexerException;

/**
 * Starts the {@link IndexVersionJob}s, without starting several jobs for the same work.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component(roles = IndexVersionJobStarter.class)
@Singleton
public class IndexVersionJobStarter
{
    /**
     * The started jobs that may still be waiting to run, by wiki, with the empty string for all wikis. The job executor
     * can't be asked for them: it returns the running job when another one with the same id is waiting.
     */
    private final Map<String, IndexVersionJob> waitingJobs = new HashMap<>();

    @Inject
    private JobExecutor jobs;

    /**
     * Start the update of the entries whose index version differs from the current one of their wiki.
     * <p>
     * No job is created when a job that also covers the wiki is still waiting to run, since it reads the index versions
     * only once it runs.
     *
     * @param wiki the identifier of the wiki whose entries to update, {@code null} for all wikis
     * @return the job to follow the progress, created or still waiting to run
     * @throws SolrIndexerException when failing to create the job
     */
    public synchronized IndexVersionJob start(String wiki) throws SolrIndexerException
    {
        // Also avoids keeping the finished jobs in memory.
        this.waitingJobs.values().removeIf(job -> job.getStatus().getState() != JobStatus.State.NONE);

        String key = Objects.toString(wiki, "");
        IndexVersionJob waitingJob = this.waitingJobs.getOrDefault("", this.waitingJobs.get(key));
        if (waitingJob != null) {
            return waitingJob;
        }

        try {
            IndexVersionJob job =
                (IndexVersionJob) this.jobs.execute(IndexVersionJob.JOBTYPE, new IndexVersionRequest(wiki));
            this.waitingJobs.put(key, job);

            return job;
        } catch (JobException e) {
            throw new SolrIndexerException("Failed to start the index version update job", e);
        }
    }
}
