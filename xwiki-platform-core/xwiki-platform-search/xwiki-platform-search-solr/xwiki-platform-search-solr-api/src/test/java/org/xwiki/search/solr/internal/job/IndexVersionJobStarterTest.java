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

import org.junit.jupiter.api.Test;
import org.xwiki.job.DefaultJobStatus;
import org.xwiki.job.JobException;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.event.status.JobStatus;
import org.xwiki.search.solr.internal.api.SolrIndexerException;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link IndexVersionJobStarter}.
 *
 * @version $Id$
 */
@ComponentTest
class IndexVersionJobStarterTest
{
    @MockComponent
    private JobExecutor jobs;

    @InjectMockComponents
    private IndexVersionJobStarter starter;

    private IndexVersionJob indexVersionJob(JobStatus.State state)
    {
        DefaultJobStatus<IndexVersionRequest> status = mock();
        when(status.getState()).thenReturn(state);
        IndexVersionJob job = mock();
        when(job.getStatus()).thenReturn(status);
        return job;
    }

    @Test
    void reuseWaitingJob() throws Exception
    {
        IndexVersionJob waitingJob = indexVersionJob(JobStatus.State.NONE);
        IndexVersionJob nextJob = indexVersionJob(JobStatus.State.NONE);
        when(this.jobs.execute(eq(IndexVersionJob.JOBTYPE), any())).thenReturn(waitingJob, nextJob);

        assertSame(waitingJob, this.starter.start("wiki"));
        assertSame(waitingJob, this.starter.start("wiki"));
        verify(this.jobs).execute(IndexVersionJob.JOBTYPE, new IndexVersionRequest("wiki"));

        // A running job may have read the index version before the change.
        when(waitingJob.getStatus().getState()).thenReturn(JobStatus.State.RUNNING);
        assertSame(nextJob, this.starter.start("wiki"));
    }

    @Test
    void reuseWaitingJobForAllWikis() throws Exception
    {
        IndexVersionJob wikiJob = indexVersionJob(JobStatus.State.NONE);
        IndexVersionJob allWikisJob = indexVersionJob(JobStatus.State.NONE);
        when(this.jobs.execute(eq(IndexVersionJob.JOBTYPE), any())).thenReturn(wikiJob, allWikisJob);

        assertSame(wikiJob, this.starter.start("wiki"));
        // A job for a single wiki doesn't cover all wikis.
        assertSame(allWikisJob, this.starter.start(null));
        assertSame(allWikisJob, this.starter.start("other"));
        assertSame(allWikisJob, this.starter.start(null));
        verify(this.jobs, times(2)).execute(eq(IndexVersionJob.JOBTYPE), any());
    }

    @Test
    void startFailure() throws Exception
    {
        JobException cause = new JobException("error");
        when(this.jobs.execute(eq(IndexVersionJob.JOBTYPE), any())).thenThrow(cause);

        SolrIndexerException exception =
            assertThrows(SolrIndexerException.class, () -> this.starter.start("wiki"));

        assertEquals("Failed to start the index version update job", exception.getMessage());
        assertSame(cause, exception.getCause());
    }
}
