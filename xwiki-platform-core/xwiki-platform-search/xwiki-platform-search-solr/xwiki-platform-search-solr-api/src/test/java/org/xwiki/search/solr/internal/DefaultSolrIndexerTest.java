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
package org.xwiki.search.solr.internal;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import javax.inject.Provider;

import org.apache.solr.common.SolrInputDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.xwiki.bridge.internal.DocumentContextExecutor;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.context.ExecutionContextManager;
import org.xwiki.job.DefaultJobStatus;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.event.status.JobStatus;
import org.xwiki.model.internal.reference.EntityReferenceFactory;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.search.solr.internal.job.IndexVersionJob;
import org.xwiki.search.solr.internal.job.IndexVersionRequest;
import org.xwiki.search.solr.internal.metadata.SolrMetadataExtractor;
import org.xwiki.search.solr.internal.metadata.XWikiSolrInputDocument;
import org.xwiki.search.solr.internal.version.SolrIndexVersionManager;
import org.xwiki.store.ReadyIndicator;
import org.xwiki.store.StoreStoppedException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.web.Utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultSolrIndexer}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultSolrIndexerTest
{
    private static final DocumentReference DOCUMENT = new DocumentReference("wiki", "Space", "Page");

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN, DefaultSolrIndexer.class.getName());

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    private SolrConfiguration configuration;

    // Needed by the resolve and index threads to initialize their execution context.
    @MockComponent
    private Execution execution;

    @MockComponent
    private ExecutionContextManager executionContextManager;

    @MockComponent
    private EntityReferenceFactory entityReferenceFactory;

    @MockComponent
    private DocumentContextExecutor documentContextExecutor;

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private SolrIndexVersionManager indexVersionManager;

    @MockComponent
    private SolrInstance solrInstance;

    @MockComponent
    private JobExecutor jobs;

    @InjectMockComponents
    private DefaultSolrIndexer indexer;

    private SolrMetadataExtractor documentExtractor;

    @BeforeComponent
    void beforeComponent()
    {
        when(this.configuration.getIndexerQueueCapacity()).thenReturn(10);

        // The resolve and index threads get their execution context components through the static component manager.
        Utils.setComponentManager(this.componentManager);
    }

    @AfterEach
    void tearDown() throws Exception
    {
        // Stop the resolve and index threads of this test's indexer.
        this.indexer.dispose();
    }

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.configuration.getIndexerBatchSize()).thenReturn(100);
        when(this.configuration.getIndexerBatchMaxLengh()).thenReturn(10000);

        XWikiContext xcontext = mock();
        XWiki xwiki = mock();
        when(xcontext.getWiki()).thenReturn(xwiki);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        doAnswer(invocation -> {
            invocation.<ExecutionContext>getArgument(0).setProperty(XWikiContext.EXECUTIONCONTEXT_KEY, xcontext);
            return null;
        }).when(this.executionContextManager).initialize(any());

        when(this.entityReferenceFactory.getReference(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(this.documentContextExecutor.call(any(), any()))
            .thenAnswer(invocation -> invocation.<Callable<?>>getArgument(0).call());
        when(this.indexVersionManager.getIndexVersion("wiki")).thenReturn("core=1");

        this.documentExtractor = this.componentManager.registerMockComponent(SolrMetadataExtractor.class, "document");
    }

    private XWikiSolrInputDocument extracted(String id)
    {
        XWikiSolrInputDocument solrDocument = new XWikiSolrInputDocument();
        solrDocument.setField(FieldUtils.ID, id);
        return solrDocument;
    }

    private List<SolrInputDocument> getAddedDocuments() throws Exception
    {
        ArgumentCaptor<List<SolrInputDocument>> captor = ArgumentCaptor.captor();
        verify(this.solrInstance).add(captor.capture());
        return captor.getValue();
    }

    private IndexVersionJob indexVersionJob(JobStatus.State state)
    {
        DefaultJobStatus<IndexVersionRequest> status = mock();
        when(status.getState()).thenReturn(state);
        IndexVersionJob job = mock();
        when(job.getStatus()).thenReturn(status);
        return job;
    }

    @Test
    void startIndexVersionUpdateReusesWaitingJob() throws Exception
    {
        IndexVersionJob waitingJob = indexVersionJob(JobStatus.State.NONE);
        IndexVersionJob nextJob = indexVersionJob(JobStatus.State.NONE);
        when(this.jobs.execute(eq(IndexVersionJob.JOBTYPE), any())).thenReturn(waitingJob, nextJob);

        assertSame(waitingJob, this.indexer.startIndexVersionUpdate("wiki"));
        assertSame(waitingJob, this.indexer.startIndexVersionUpdate("wiki"));
        verify(this.jobs).execute(IndexVersionJob.JOBTYPE, new IndexVersionRequest("wiki"));

        // A running job may have read the index version before the change.
        when(waitingJob.getStatus().getState()).thenReturn(JobStatus.State.RUNNING);
        assertSame(nextJob, this.indexer.startIndexVersionUpdate("wiki"));
    }

    @Test
    void startIndexVersionUpdateWithWaitingJobForAllWikis() throws Exception
    {
        IndexVersionJob wikiJob = indexVersionJob(JobStatus.State.NONE);
        IndexVersionJob allWikisJob = indexVersionJob(JobStatus.State.NONE);
        when(this.jobs.execute(eq(IndexVersionJob.JOBTYPE), any())).thenReturn(wikiJob, allWikisJob);

        assertSame(wikiJob, this.indexer.startIndexVersionUpdate("wiki"));
        // A job for a single wiki doesn't cover all wikis.
        assertSame(allWikisJob, this.indexer.startIndexVersionUpdate(null));
        assertSame(allWikisJob, this.indexer.startIndexVersionUpdate("other"));
        assertSame(allWikisJob, this.indexer.startIndexVersionUpdate(null));
        verify(this.jobs, times(2)).execute(eq(IndexVersionJob.JOBTYPE), any());
    }

    @Test
    void indexSetsIndexVersion() throws Exception
    {
        when(this.documentExtractor.getSolrDocument(DOCUMENT)).thenReturn(extracted("id"));

        this.indexer.index(DOCUMENT, false);
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        List<SolrInputDocument> added = getAddedDocuments();
        assertEquals(1, added.size());
        assertEquals("core=1", added.get(0).getFieldValue(FieldUtils.INDEX_VERSION));
    }

    @Test
    void indexWithoutIndexVersion() throws Exception
    {
        when(this.indexVersionManager.getIndexVersion("wiki")).thenReturn("");
        when(this.documentExtractor.getSolrDocument(DOCUMENT)).thenReturn(extracted("id"));

        this.indexer.index(DOCUMENT, false);
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        assertEquals(null, getAddedDocuments().get(0).getFieldValue(FieldUtils.INDEX_VERSION));
    }

    @Test
    void refreshExistingEntity() throws Exception
    {
        when(this.documentExtractor.getSolrDocument(DOCUMENT)).thenReturn(extracted("id"));

        this.indexer.refresh(DOCUMENT, "id");
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        List<SolrInputDocument> added = getAddedDocuments();
        assertEquals("id", added.get(0).getFieldValue(FieldUtils.ID));
        assertEquals("core=1", added.get(0).getFieldValue(FieldUtils.INDEX_VERSION));
        verify(this.solrInstance, never()).delete(anyString());
    }

    @Test
    void refreshDeletedEntity() throws Exception
    {
        this.indexer.refresh(DOCUMENT, "id");
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        verify(this.solrInstance).delete("id");
        verify(this.solrInstance, never()).add(any(List.class));
    }

    @Test
    void refreshEntityWithNewId() throws Exception
    {
        when(this.documentExtractor.getSolrDocument(DOCUMENT)).thenReturn(extracted("newid"));

        this.indexer.refresh(DOCUMENT, "oldid");
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        assertEquals("newid", getAddedDocuments().get(0).getFieldValue(FieldUtils.ID));
        verify(this.solrInstance).delete("oldid");
    }

    @Test
    void refreshWhenExtractionFails() throws Exception
    {
        when(this.documentExtractor.getSolrDocument(DOCUMENT)).thenThrow(new IllegalArgumentException("error"));

        this.indexer.refresh(DOCUMENT, "id");
        this.indexer.waitReady().get(10, TimeUnit.SECONDS);

        assertEquals("Failed to process entry [REFRESH id wiki:Space.Page]", this.logCapture.getMessage(0));
        // The entry is kept: it is found again by the next update of the index version.
        verify(this.solrInstance, never()).delete(anyString());
        verify(this.solrInstance, never()).add(any(List.class));
    }

    @Test
    void waitReadyWhenDisposed() throws Exception
    {
        this.indexer.dispose();

        ReadyIndicator readyIndicator = this.indexer.waitReady();

        // The indexer won't become ready again, which is reported as a stop and not as a failure.
        ExecutionException exception =
            assertThrows(ExecutionException.class, () -> readyIndicator.get(10, TimeUnit.SECONDS));
        StoreStoppedException cause = assertInstanceOf(StoreStoppedException.class, exception.getCause());
        assertEquals("The indexer has been disposed", cause.getMessage());
    }
}
