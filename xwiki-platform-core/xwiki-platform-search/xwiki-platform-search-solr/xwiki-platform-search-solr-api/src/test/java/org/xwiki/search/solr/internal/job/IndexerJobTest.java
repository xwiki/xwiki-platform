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

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

import javax.inject.Named;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.job.JobGroupPath;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.search.solr.internal.StartupSynchronizationStatus;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrIndexerException;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.search.solr.internal.job.AbstractDocumentIterator.DocumentIteratorEntry;
import org.xwiki.search.solr.internal.reference.SolrReferenceResolver;
import org.xwiki.store.ReadyIndicator;
import org.xwiki.store.StoreStoppedException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link IndexerJob}.
 *
 * @version $Id$
 */
@ComponentTest
class IndexerJobTest
{
    private static final String WIKI = "wiki";

    private static final String SPACE = "space";

    private static final DocumentReference DOCUMENT_ONE = new DocumentReference(WIKI, SPACE, "document1");

    private static final DocumentReference DOCUMENT_TWO = new DocumentReference(WIKI, SPACE, "document2");

    private static final String VERSION_ONE = "1.0";

    private static final String VERSION_TWO = "2.0";

    private static final DocumentIteratorEntry ENTRY_ONE =
        new DocumentIteratorEntry(DOCUMENT_ONE.getWikiReference(), 1, VERSION_ONE);

    private static final DocumentIteratorEntry ENTRY_TWO =
        new DocumentIteratorEntry(DOCUMENT_TWO.getWikiReference(), 1, VERSION_TWO);

    private static final JobGroupPath INDEXER_JOB_GROUP_PATH = new JobGroupPath(List.of("solr", "indexer"));

    @MockComponent
    private SolrIndexer mockIndexer;

    @MockComponent
    @Named("database")
    private DocumentIterator<DocumentIteratorEntry> mockDatabaseIterator;

    @MockComponent
    @Named("solr")
    private DocumentIterator<DocumentIteratorEntry> mockSolrIterator;

    @MockComponent
    private EntityReferenceSerializer<String> mockEntityReferenceSerializer;

    @MockComponent
    private DocumentAccessBridge mockDocumentAccessBridge;

    @MockComponent
    private SolrInstance mockSolrInstance;

    @MockComponent
    private StartupSynchronizationStatus startupSynchronizationStatus;

    @MockComponent
    private SolrReferenceResolver mockSolrReferenceResolver;

    @InjectMockComponents
    private IndexerJob indexerJob;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO);

    private final IndexerRequest request = new IndexerRequest();

    @BeforeEach
    void setUp()
    {
        this.indexerJob.initialize(this.request);
    }

    @Test
    void testRunInternalOverwrite() throws Exception
    {
        this.request.setOverwrite(true);
        this.request.setRootReference(DOCUMENT_ONE);

        this.indexerJob.runInternal();

        verify(this.mockIndexer).index(DOCUMENT_ONE, true);
        assertEquals("Index documents in [{}].", this.logCapture.getLogEvent(0).getMessage());
        assertEquals(DOCUMENT_ONE, this.logCapture.getLogEvent(0).getArgumentArray()[0]);
    }

    @Test
    void testRunInternalUpdateSolrIndexNoChanges() throws Exception
    {
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));

        this.indexerJob.runInternal();

        verifyNoInteractions(this.mockIndexer);
        assertLog(0, 0, 0);
    }

    @Test
    void testRunInternalUpdateSolrIndexAddAction() throws Exception
    {
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_TWO));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));

        this.indexerJob.runInternal();

        verify(this.mockIndexer).index(DOCUMENT_TWO, true);

        assertLog(1, 0, 0);
    }

    @Test
    void testGetGroupPathWithoutRootReference()
    {
        JobGroupPath result = this.indexerJob.getGroupPath();

        assertEquals(INDEXER_JOB_GROUP_PATH, result);
    }

    @Test
    void testGetGroupPathWithRootReference()
    {
        EntityReference rootReference = new DocumentReference(WIKI, SPACE, "documentRoot");
        String expectedPath = "serializedRootReference";
        when(this.mockEntityReferenceSerializer.serialize(rootReference)).thenReturn(expectedPath);

        this.request.setRootReference(rootReference);

        JobGroupPath result = this.indexerJob.getGroupPath();

        assertEquals(new JobGroupPath(expectedPath, INDEXER_JOB_GROUP_PATH), result);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testRunInternalUpdateSolrIndexDeleteAction(boolean exists) throws Exception
    {
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_TWO));

        when(this.mockDocumentAccessBridge.exists(DOCUMENT_TWO)).thenReturn(exists);

        this.indexerJob.runInternal();

        if (!exists) {
            verify(this.mockIndexer).delete(DOCUMENT_TWO, true);
            assertLog(0, 1, 0);
        } else {
            assertLog(0, 0, 0);
        }
        verifyNoMoreInteractions(this.mockIndexer);
    }

    @Test
    void runInternalUpdateSolrIndexWhenWikiCannotBeRead() throws Exception
    {
        DocumentReference broken1 = new DocumentReference("broken", SPACE, "document1");
        DocumentReference broken2 = new DocumentReference("broken", SPACE, "document2");
        mockIterator(this.mockDatabaseIterator);
        mockIterator(this.mockSolrIterator,
            Pair.of(broken1, new DocumentIteratorEntry(broken1.getWikiReference(), 1, VERSION_ONE)),
            Pair.of(broken2, new DocumentIteratorEntry(broken2.getWikiReference(), 2, VERSION_ONE)),
            Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        when(this.mockDocumentAccessBridge.exists(broken1)).thenThrow(new Exception("No database"));

        this.indexerJob.runInternal();

        // The documents of the broken wiki are kept, those of the other wikis are still synchronized.
        verify(this.mockIndexer).delete(DOCUMENT_ONE, true);
        verifyNoMoreInteractions(this.mockIndexer);
        // The error is logged only once per wiki.
        assertEquals("Failed to check if the document [broken:space.document1] exists. The documents of the wiki"
            + " [broken] which are missing from the database won't be removed from the Solr index.",
            this.logCapture.getMessage(0));
        assertEquals("0 documents added, 1 deleted and 0 updated during the synchronization of the Solr index.",
            this.logCapture.getMessage(1));
        verify(this.startupSynchronizationStatus).onCompared(null, Set.of(broken1.getWikiReference()));
    }

    @Test
    void runInternalUpdateSolrIndexCleanInvalidWhenWikiCannotBeRead() throws Exception
    {
        this.request.setCleanInvalid(true);
        DocumentReference broken = new DocumentReference("bro-ken", SPACE, "document1");
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_TWO));
        when(this.mockDatabaseIterator.getUnreadableWikis()).thenReturn(Set.of(broken.getWikiReference()));
        mockIterator(this.mockSolrIterator,
            Pair.of(broken, new DocumentIteratorEntry(broken.getWikiReference(), 1, VERSION_ONE)),
            Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_TWO));
        when(this.mockSolrReferenceResolver.getQuery(null)).thenReturn("*:*");
        ReadyIndicator readyIndicator = mock();
        when(this.mockIndexer.waitReady()).thenReturn(readyIndicator);

        this.indexerJob.runInternal();

        verify(this.mockIndexer, never()).delete(any(), anyBoolean());
        verify(this.mockSolrInstance).deleteByQuery("(*:*) AND -(docid:* AND fullname:*) AND -wiki:bro\\-ken");
        // It's already known that the wiki cannot be read.
        verifyNoInteractions(this.mockDocumentAccessBridge);
        assertLog(0, 0, 0);
    }

    @Test
    void testRunInternalUpdateSolrIndexUpdateAction() throws Exception
    {
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_TWO));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE), Pair.of(DOCUMENT_TWO, ENTRY_ONE));

        this.indexerJob.runInternal();

        verify(this.mockIndexer).index(DOCUMENT_TWO, true);
        verifyNoMoreInteractions(this.mockIndexer);
        assertLog(0, 0, 1);
    }

    @Test
    void runInternalUpdateSolrIndexWhenIndexerStopped() throws Exception
    {
        this.request.setCleanInvalid(true);
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        mockWaitReady(new StoreStoppedException("Indexing stopped."));

        this.indexerJob.runInternal();

        // The comparison itself was done.
        verify(this.startupSynchronizationStatus).onCompared(null, Set.of());
        // The invalid entries are not cleaned since the indexer stopped before applying the indexing.
        verifyNoInteractions(this.mockSolrInstance);
        assertLog(0, 0, 0);
        assertEquals("The synchronization of the Solr index was interrupted because the indexer stopped.",
            this.logCapture.getMessage(1));
    }

    @Test
    void runInternalUpdateSolrIndexWhenWaitingForTheIndexingFails() throws Exception
    {
        this.request.setCleanInvalid(true);
        mockIterator(this.mockDatabaseIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        mockIterator(this.mockSolrIterator, Pair.of(DOCUMENT_ONE, ENTRY_ONE));
        SolrIndexerException cause = new SolrIndexerException("Failed to index");
        mockWaitReady(cause);

        ExecutionException exception = assertThrows(ExecutionException.class, () -> this.indexerJob.runInternal());

        assertSame(cause, exception.getCause());
        verifyNoInteractions(this.mockSolrInstance);
        assertLog(0, 0, 0);
    }

    @Test
    void runInternalUpdateSolrIndexWhenComparisonFails()
    {
        when(this.mockSolrIterator.hasNext()).thenThrow(new IllegalStateException("Failed to query the Solr index."));

        assertThrows(IllegalStateException.class, () -> this.indexerJob.runInternal());

        verifyNoInteractions(this.startupSynchronizationStatus);
    }

    private void mockWaitReady(Exception cause) throws Exception
    {
        ReadyIndicator readyIndicator = mock(ReadyIndicator.class);
        when(readyIndicator.get()).thenThrow(new ExecutionException(cause));
        when(this.mockIndexer.waitReady()).thenReturn(readyIndicator);
    }

    private void assertLog(int added, int deleted, int updated)
    {
        assertEquals("%d documents added, %d deleted and %d updated during the synchronization of the Solr index."
            .formatted(added, deleted, updated), this.logCapture.getLogEvent(0).getFormattedMessage());
    }

    @SafeVarargs
    private void mockIterator(DocumentIterator<DocumentIteratorEntry> mockIterator,
        Pair<DocumentReference, DocumentIteratorEntry>... pairs)
    {
        var iterator = Arrays.asList(pairs).iterator();
        when(mockIterator.hasNext()).then(invocation -> iterator.hasNext());
        when(mockIterator.next()).then(invocation -> iterator.next());
    }
}
