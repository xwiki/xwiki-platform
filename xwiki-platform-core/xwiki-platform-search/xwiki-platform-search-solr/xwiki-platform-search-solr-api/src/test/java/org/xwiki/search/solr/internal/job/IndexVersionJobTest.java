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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrDocumentList;
import org.apache.solr.common.params.CursorMarkParams;
import org.apache.solr.common.params.SolrParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.job.JobGroupPath;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.search.solr.internal.version.SolrIndexVersionManager;
import org.xwiki.store.ReadyIndicator;
import org.xwiki.store.StoreStoppedException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link IndexVersionJob}.
 *
 * @version $Id$
 */
@ComponentTest
class IndexVersionJobTest
{
    private static final String WIKI = "wiki";

    private static final String VERSION = "core=1&locales=en";

    @MockComponent
    private SolrIndexer indexer;

    @MockComponent
    private SolrInstance solrInstance;

    @MockComponent
    private SolrIndexVersionManager versionManager;

    @MockComponent
    private EntityReferenceResolver<SolrDocument> solrEntityReferenceResolver;

    @MockComponent
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @MockComponent
    private WikiDescriptorManager wikiDescriptorManager;

    @InjectMockComponents
    private IndexVersionJob job;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO, IndexVersionJob.class.getName());

    /**
     * The parameters of each query, copied since the job reuses the same query.
     */
    private final List<SolrQuery> queries = new ArrayList<>();

    private final List<SolrDocumentList> pages = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.versionManager.getIndexVersion(WIKI)).thenReturn(VERSION);
        when(this.versionManager.getIndexVersion("empty")).thenReturn("");
        when(this.solrEntityReferenceResolver.resolve(any(SolrDocument.class), any(EntityType.class)))
            .thenAnswer(invocation -> new DocumentReference(WIKI, "Space",
                (String) invocation.<SolrDocument>getArgument(0).getFieldValue(FieldUtils.ID)));
        ReadyIndicator readyIndicator = readyIndicator(CompletableFuture.completedFuture(null));
        when(this.indexer.waitReady()).thenReturn(readyIndicator);
        when(this.solrInstance.query(any(SolrParams.class))).thenAnswer(invocation -> {
            SolrQuery query = invocation.getArgument(0);
            this.queries.add(query.getCopy());
            int index = this.queries.size() - 1;
            QueryResponse response = mock();
            SolrDocumentList page = index < this.pages.size() ? this.pages.get(index) : new SolrDocumentList();
            when(response.getResults()).thenReturn(page);
            // The cursor stays the same once there are no more results.
            String cursor = query.get(CursorMarkParams.CURSOR_MARK_PARAM);
            when(response.getNextCursorMark()).thenReturn(page.isEmpty() ? cursor : "cursor" + index);
            return response;
        });
    }

    private ReadyIndicator readyIndicator(CompletableFuture<Void> future)
    {
        ReadyIndicator readyIndicator = mock();
        try {
            when(readyIndicator.get()).thenAnswer(invocation -> future.get());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return readyIndicator;
    }

    private void addPage(long numFound, String... ids)
    {
        SolrDocumentList page = new SolrDocumentList();
        page.setNumFound(numFound);
        for (String id : ids) {
            SolrDocument entry = new SolrDocument();
            entry.setField(FieldUtils.ID, id);
            page.add(entry);
        }
        this.pages.add(page);
    }

    private void run(String wiki) throws Exception
    {
        this.job.initialize(new IndexVersionRequest(wiki));
        this.job.runInternal();
    }

    private EntityReference reference(String name)
    {
        return new DocumentReference(WIKI, "Space", name);
    }

    @Test
    void refreshOutdatedEntries() throws Exception
    {
        addPage(3, "a", "b");
        addPage(3, "c");

        run(WIKI);

        verify(this.indexer).refresh(reference("a"), "a");
        verify(this.indexer).refresh(reference("b"), "b");
        verify(this.indexer).refresh(reference("c"), "c");

        SolrQuery firstQuery = this.queries.get(0);
        assertEquals(List.of("wiki:wiki", "-indexversion:core=1\\&locales=en"),
            List.of(firstQuery.getFilterQueries()));
        assertEquals(CursorMarkParams.CURSOR_MARK_START, firstQuery.get(CursorMarkParams.CURSOR_MARK_PARAM));
        assertEquals("cursor0", this.queries.get(1).get(CursorMarkParams.CURSOR_MARK_PARAM));
        assertEquals("cursor1", this.queries.get(2).get(CursorMarkParams.CURSOR_MARK_PARAM));
        assertEquals(3, this.queries.size());

        assertEquals("Updating [3] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(0));
        assertEquals("[3] Solr index entries of wiki [wiki] have been queued for update.",
            this.logCapture.getMessage(1));
    }

    @Test
    void nothingToRefresh() throws Exception
    {
        run(WIKI);

        verify(this.indexer, never()).refresh(any(), anyString());
        verify(this.indexer, never()).waitReady();
        assertEquals(1, this.queries.size());
    }

    @Test
    void refreshAllWikis() throws Exception
    {
        when(this.wikiDescriptorManager.getAllIds()).thenReturn(List.of(WIKI, "empty"));
        addPage(1, "a");

        run(null);

        verify(this.indexer).refresh(reference("a"), "a");
        assertEquals("Updating [1] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(0));
        assertEquals("[1] Solr index entries of wiki [wiki] have been queued for update.",
            this.logCapture.getMessage(1));
        // The wiki without any index version part finds the entries that have one.
        assertEquals(List.of("wiki:empty", "indexversion:*"), List.of(this.queries.get(2).getFilterQueries()));
    }

    @Test
    void skipWikiWithUnknownIndexVersion() throws Exception
    {
        when(this.versionManager.getIndexVersion("failing")).thenReturn(null);
        when(this.wikiDescriptorManager.getAllIds()).thenReturn(List.of("failing", WIKI));
        addPage(1, "a");

        run(null);

        // Only the entries of the other wiki are updated.
        verify(this.indexer).refresh(reference("a"), "a");
        assertEquals(List.of("wiki:wiki", "-indexversion:core=1\\&locales=en"),
            List.of(this.queries.get(0).getFilterQueries()));
        assertEquals("The index version of wiki [failing] is unknown, its outdated Solr index entries will be updated "
            + "after the next change of the index version or restart.", this.logCapture.getMessage(0));
        assertEquals("Updating [1] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(1));
        assertEquals("[1] Solr index entries of wiki [wiki] have been queued for update.",
            this.logCapture.getMessage(2));
    }

    @Test
    void stopWhenIndexVersionChanges() throws Exception
    {
        // The index version changes while the first page is indexed.
        when(this.versionManager.getIndexVersion(WIKI)).thenReturn(VERSION, "core=2");
        addPage(2, "a");
        addPage(2, "b");

        run(WIKI);

        verify(this.indexer).refresh(reference("a"), "a");
        verify(this.indexer, never()).refresh(reference("b"), "b");
        assertEquals(1, this.queries.size());
        assertEquals("Updating [2] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(0));
        assertEquals("The index version of wiki [wiki] changed, leaving the update of its Solr index entries to the "
            + "next job.", this.logCapture.getMessage(1));
        assertEquals("[1] Solr index entries of wiki [wiki] have been queued for update.",
            this.logCapture.getMessage(2));
    }

    @Test
    void stopWhenIndexerStops() throws Exception
    {
        when(this.wikiDescriptorManager.getAllIds()).thenReturn(List.of(WIKI, "empty"));
        ReadyIndicator readyIndicator =
            readyIndicator(CompletableFuture.failedFuture(new StoreStoppedException("stopped")));
        when(this.indexer.waitReady()).thenReturn(readyIndicator);
        addPage(2, "a");
        addPage(2, "b");

        run(null);

        verify(this.indexer).refresh(reference("a"), "a");
        verify(this.indexer, never()).refresh(reference("b"), "b");
        // The other wiki isn't handled anymore.
        assertEquals(1, this.queries.size());
        assertEquals("Updating [2] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(0));
        assertEquals("The update of the Solr index entries was interrupted because the indexer stopped.",
            this.logCapture.getMessage(1));
        assertEquals("[1] Solr index entries of wiki [wiki] have been queued for update.",
            this.logCapture.getMessage(2));
    }

    @Test
    void keepUnresolvableEntries() throws Exception
    {
        when(this.solrEntityReferenceResolver.resolve(any(SolrDocument.class), any(EntityType.class)))
            .thenThrow(new IllegalArgumentException("error"));
        addPage(1, "a");

        run(WIKI);

        verify(this.indexer, never()).refresh(any(), anyString());
        assertEquals("Updating [1] Solr index entries of wiki [wiki] to the index version [core=1&locales=en].",
            this.logCapture.getMessage(0));
        assertEquals("Failed to resolve the entity of the Solr index entry [a]", this.logCapture.getMessage(1));
        assertEquals(2, this.logCapture.size());
    }

    @Test
    void getGroupPath()
    {
        when(this.entityReferenceSerializer.serialize(new WikiReference(WIKI))).thenReturn(WIKI);

        this.job.initialize(new IndexVersionRequest(WIKI));
        assertEquals(new JobGroupPath(List.of("solr", "indexer", WIKI)), this.job.getGroupPath());
        assertEquals(List.of("solr", "indexversion", WIKI), this.job.getRequest().getId());
        assertEquals(IndexVersionJob.JOBTYPE, this.job.getType());
    }

    @Test
    void getGroupPathForAllWikis()
    {
        this.job.initialize(new IndexVersionRequest((String) null));
        assertEquals(new JobGroupPath(List.of("solr", "indexer")), this.job.getGroupPath());
    }
}
