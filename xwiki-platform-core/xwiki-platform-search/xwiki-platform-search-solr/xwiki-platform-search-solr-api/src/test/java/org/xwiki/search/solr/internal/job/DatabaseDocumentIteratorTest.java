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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

import javax.inject.Named;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.QueryManager;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.job.AbstractDocumentIterator.DocumentIteratorEntry;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DatabaseDocumentIterator}.
 * 
 * @version $Id$
 * @since 5.4.5
 */
@ComponentTest
class DatabaseDocumentIteratorTest
{
    private static final String ORDER_CLAUSE = " order by doc.id asc";

    @MockComponent
    private WikiDescriptorManager wikiDescriptorManager;

    @MockComponent
    @Named("local")
    private EntityReferenceSerializer<String> localEntityReferenceSerializer;

    @MockComponent
    @Named("explicit")
    private EntityReferenceResolver<String> explicitEntityReferenceResolver;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    @Named("count")
    private QueryFilter countQueryFilter;

    @MockComponent
    private SolrConfiguration configuration;

    @InjectMockComponents
    private DatabaseDocumentIterator databaseIterator;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private ImmutablePair<DocumentReference, DocumentIteratorEntry> entry(DocumentReference reference, long docId,
        String version)
    {
        return new ImmutablePair<DocumentReference, DocumentIteratorEntry>(reference,
            new DocumentIteratorEntry(reference.getWikiReference(), docId, version));
    }

    @BeforeEach
    void configure() throws Exception
    {
        // We explicitly leave the list of wikis unsorted.
        when(this.wikiDescriptorManager.getAllIds()).thenReturn(Arrays.asList("chess", "tennis"));
    }

    @Test
    void sizeWithException() throws Exception
    {
        doThrow(QueryException.class).when(this.queryManager).createQuery(anyString(), anyString());

        assertThrows(IllegalStateException.class, () -> this.databaseIterator.size(),
            "Failed to query the Solr index.");
    }

    @Test
    void iterateAllWikis() throws Exception
    {
        int batchSize = 83;
        when(this.configuration.getSynchronizationBatchSize()).thenReturn(batchSize);
        Query emptyQuery = mock(Query.class);
        when(emptyQuery.execute()).thenReturn(Collections.emptyList());

        Query chessQuery = mock(Query.class);
        when(chessQuery.setOffset(0)).thenReturn(chessQuery);
        when(chessQuery.setOffset(batchSize)).thenReturn(emptyQuery);
        when(chessQuery.execute()).thenReturn(Arrays.asList(new Object[] { "Blog.Code", "WebHome", "", "3.2", 1L },
            new Object[] { "Main", "Welcome", "en", "1.1", 2L }, new Object[] { "XWiki.Syntax", "Links", "fr", "2.5", 3L }));

        DocumentReference chessBlogCodeWebHome =
            createDocumentReference("chess", Arrays.asList("Blog", "Code"), "WebHome", null);
        DocumentReference chessMainWelcome =
            createDocumentReference("chess", Arrays.asList("Main"), "Welcome", Locale.ENGLISH);
        DocumentReference chessXWikiSyntaxLinks =
            createDocumentReference("chess", Arrays.asList("XWiki", "Syntax"), "Links", Locale.FRENCH);

        Query tennisQuery = mock(Query.class);
        when(tennisQuery.setOffset(0)).thenReturn(tennisQuery);
        when(tennisQuery.setOffset(batchSize)).thenReturn(emptyQuery);
        when(tennisQuery.execute()).thenReturn(Arrays.asList(new Object[] { "Main", "Welcome", "en", "2.1", 1L },
            new Object[] { "XWiki.Syntax", "Links", "fr", "1.3", 2L }));

        DocumentReference tennisMainWelcome =
            createDocumentReference("tennis", Arrays.asList("Main"), "Welcome", Locale.ENGLISH);
        DocumentReference tennisXWikiSyntaxLinks =
            createDocumentReference("tennis", Arrays.asList("XWiki", "Syntax"), "Links", Locale.FRENCH);

        Query query = mock(Query.class);
        when(query.setLimit(anyInt())).thenReturn(query);
        when(query.setWiki("chess")).thenReturn(chessQuery);
        when(query.setWiki("tennis")).thenReturn(tennisQuery);

        Query chessCountQuery = mock(Query.class);
        when(chessCountQuery.execute()).thenReturn(Collections.singletonList(3L));

        Query tennisCountQuery = mock(Query.class);
        when(tennisCountQuery.execute()).thenReturn(Collections.singletonList(2L));

        Query countQuery = mock(Query.class);
        when(countQuery.addFilter(this.countQueryFilter)).thenReturn(countQuery);
        when(countQuery.setWiki("chess")).thenReturn(chessCountQuery);
        when(countQuery.setWiki("tennis")).thenReturn(tennisCountQuery);

        when(this.queryManager.createQuery(
            "select doc.space, doc.name, doc.language, doc.version, doc.id from XWikiDocument doc" + ORDER_CLAUSE,
            Query.HQL)).thenReturn(query);
        when(this.queryManager.createQuery("", Query.HQL)).thenReturn(countQuery);

        DocumentIterator<DocumentIteratorEntry> iterator = this.databaseIterator;

        assertEquals(5L, iterator.size());

        List<Pair<DocumentReference, DocumentIteratorEntry>> actualResults = new ArrayList<>();
        while (iterator.hasNext()) {
            actualResults.add(iterator.next());
        }

        assertThrows(NoSuchElementException.class, () -> iterator.next());

        List<Pair<DocumentReference, DocumentIteratorEntry>> expectedResults = new ArrayList<>();
        expectedResults.add(entry(chessBlogCodeWebHome, 1, "3.2"));
        expectedResults.add(entry(chessMainWelcome, 2, "1.1"));
        expectedResults.add(entry(chessXWikiSyntaxLinks, 3, "2.5"));
        expectedResults.add(entry(tennisMainWelcome, 1, "2.1"));
        expectedResults.add(entry(tennisXWikiSyntaxLinks, 2, "1.3"));

        assertEquals(expectedResults, actualResults);
    }

    @Test
    void iterateOneWiki() throws Exception
    {
        int batchSize = 23;
        when(this.configuration.getSynchronizationBatchSize()).thenReturn(batchSize);
        DocumentReference rootReference = createDocumentReference("gang", Arrays.asList("A", "B"), "C", null);

        Query emptyQuery = mock(Query.class);
        when(emptyQuery.execute()).thenReturn(Collections.emptyList());

        Query query = mock(Query.class);
        when(query.setLimit(anyInt())).thenReturn(query);
        when(query.setWiki(rootReference.getWikiReference().getName())).thenReturn(query);
        when(query.setOffset(0)).thenReturn(query);
        when(query.setOffset(batchSize)).thenReturn(emptyQuery);
        when(query.execute()).thenReturn(Collections.singletonList(new Object[] { "A.B", "C", "de", "3.1", 1L }));

        Query countQuery = mock(Query.class);
        when(countQuery.addFilter(this.countQueryFilter)).thenReturn(countQuery);

        String whereClause = " where doc.space = :space and doc.name = :name";
        when(this.queryManager
            .createQuery("select doc.space, doc.name, doc.language, doc.version, doc.id from XWikiDocument doc"
                + whereClause + ORDER_CLAUSE, Query.HQL)).thenReturn(query);
        when(this.queryManager.createQuery(whereClause, Query.HQL)).thenReturn(countQuery);

        DocumentIterator<DocumentIteratorEntry> iterator = this.databaseIterator;
        iterator.setRootReference(rootReference);

        List<Pair<DocumentReference, DocumentIteratorEntry>> actualResults = new ArrayList<>();
        while (iterator.hasNext()) {
            actualResults.add(iterator.next());
        }

        assertThrows(NoSuchElementException.class, () -> iterator.next());

        List<Pair<DocumentReference, DocumentIteratorEntry>> expectedResults = new ArrayList<>();
        expectedResults.add(entry(new DocumentReference(rootReference, Locale.GERMAN), 1, "3.1"));

        assertEquals(expectedResults, actualResults);

        verify(query).bindValue("space", "A.B");
        verify(query).bindValue("name", "C");

        verify(countQuery).bindValue("space", "A.B");
        verify(countQuery).bindValue("name", "C");
    }

    @Test
    void iterateWhenWikiCannotBeCounted() throws Exception
    {
        Query brokenQuery = mock(Query.class);
        when(brokenQuery.execute()).thenThrow(new QueryException("No database", null, null));
        Query tennisCountQuery = mock(Query.class);
        when(tennisCountQuery.execute()).thenReturn(List.of(1L));

        mockQueries(brokenQuery, tennisCountQuery, brokenQuery, mockTennisQuery());

        assertEquals(1L, this.databaseIterator.size());
        assertOnlyTennis();
    }

    @Test
    void iterateWhenWikiCannotBeRead() throws Exception
    {
        Query countQuery = mock(Query.class);
        when(countQuery.execute()).thenReturn(List.of(1L));
        Query brokenQuery = mock(Query.class);
        when(brokenQuery.setOffset(anyInt())).thenReturn(brokenQuery);
        when(brokenQuery.execute()).thenThrow(new QueryException("No database", null, null));

        mockQueries(countQuery, countQuery, brokenQuery, mockTennisQuery());

        assertEquals(2L, this.databaseIterator.size());
        assertOnlyTennis();
    }

    @Test
    void iterateWhenWikiCannotBeReadAnymore() throws Exception
    {
        DocumentReference chess = createDocumentReference("chess", List.of("Main"), "Welcome", Locale.ENGLISH);
        Query countQuery = mock(Query.class);
        when(countQuery.execute()).thenReturn(List.of(1L));
        Query brokenQuery = mock(Query.class);
        when(brokenQuery.setOffset(anyInt())).thenReturn(brokenQuery);
        when(brokenQuery.execute())
            .thenReturn(Collections.singletonList(new Object[] {"Main", "Welcome", "en", "1.1", 1L}))
            .thenThrow(new QueryException("No database", null, null));

        mockQueries(countQuery, countQuery, brokenQuery, mockTennisQuery());

        assertEquals(entry(chess, 1, "1.1"), this.databaseIterator.next());
        assertOnlyTennis();
    }

    @Test
    void iterateWhenRootWikiCannotBeRead() throws Exception
    {
        Query brokenQuery = mock(Query.class);
        when(brokenQuery.setOffset(anyInt())).thenReturn(brokenQuery);
        when(brokenQuery.execute()).thenThrow(new QueryException("No database", null, null));
        mockQueries(brokenQuery, brokenQuery, brokenQuery, brokenQuery);
        this.databaseIterator.setRootReference(new WikiReference("chess"));

        assertThrows(IllegalStateException.class, () -> this.databaseIterator.size());
        assertThrows(IllegalStateException.class, () -> this.databaseIterator.hasNext());
    }

    @Test
    void iterateWithInvalidDocument() throws Exception
    {
        DocumentReference valid = createDocumentReference("tennis", List.of("Main"), "Welcome", Locale.ENGLISH);
        Query emptyQuery = mock(Query.class);
        when(emptyQuery.execute()).thenReturn(List.of());
        Query tennisQuery = mock(Query.class);
        when(tennisQuery.setOffset(0)).thenReturn(tennisQuery);
        when(tennisQuery.execute()).thenReturn(List.of(new Object[] {"Main", "Welcome", "wrong", "1.1", 1L},
            new Object[] {"Main", "Welcome", "en", "2.1", 2L}));
        when(this.configuration.getSynchronizationBatchSize()).thenReturn(2);
        when(this.wikiDescriptorManager.getAllIds()).thenReturn(List.of("tennis"));
        mockQueries(emptyQuery, emptyQuery, emptyQuery, tennisQuery);

        assertEquals(new ImmutablePair<>(null, new DocumentIteratorEntry(new WikiReference("tennis"), 1, "1.1")),
            this.databaseIterator.next());
        assertEquals(entry(valid, 2, "2.1"), this.databaseIterator.next());

        assertEquals("Skipping an invalid document in the database of the wiki [tennis] (space: [Main],"
            + " name: [Welcome], locale: [wrong], id: [1]). Root cause is [IllegalArgumentException: Invalid locale"
            + " format: wrong].", this.logCapture.getMessage(0));
    }

    private void assertOnlyTennis()
    {
        DocumentReference tennis = createDocumentReference("tennis", List.of("Main"), "Welcome", Locale.ENGLISH);

        assertEquals(entry(tennis, 1, "2.1"), this.databaseIterator.next());
        assertFalse(this.databaseIterator.hasNext());

        assertEquals(1, this.logCapture.size());
        assertEquals("Failed to get the documents of the wiki [chess], skipping it.", this.logCapture.getMessage(0));
        assertEquals(Set.of(new WikiReference("chess")), this.databaseIterator.getUnreadableWikis());
    }

    private Query mockTennisQuery() throws Exception
    {
        Query emptyQuery = mock(Query.class);
        when(emptyQuery.execute()).thenReturn(List.of());
        Query tennisQuery = mock(Query.class);
        when(tennisQuery.setOffset(anyInt())).thenReturn(emptyQuery);
        when(tennisQuery.setOffset(0)).thenReturn(tennisQuery);
        when(tennisQuery.execute())
            .thenReturn(Collections.singletonList(new Object[] {"Main", "Welcome", "en", "2.1", 1L}));

        return tennisQuery;
    }

    private void mockQueries(Query chessCount, Query tennisCount, Query chess, Query tennis) throws Exception
    {
        when(this.configuration.getSynchronizationBatchSize()).thenReturn(10);

        Query query = mock(Query.class);
        when(query.setLimit(anyInt())).thenReturn(query);
        when(query.setWiki("chess")).thenReturn(chess);
        when(query.setWiki("tennis")).thenReturn(tennis);
        when(this.queryManager.createQuery(
            "select doc.space, doc.name, doc.language, doc.version, doc.id from XWikiDocument doc" + ORDER_CLAUSE,
            Query.HQL)).thenReturn(query);

        Query countQuery = mock(Query.class);
        when(countQuery.addFilter(this.countQueryFilter)).thenReturn(countQuery);
        when(countQuery.setWiki("chess")).thenReturn(chessCount);
        when(countQuery.setWiki("tennis")).thenReturn(tennisCount);
        when(this.queryManager.createQuery("", Query.HQL)).thenReturn(countQuery);
    }

    private DocumentReference createDocumentReference(String wiki, List<String> spaces, String name, Locale locale)
    {
        DocumentReference documentReference = new DocumentReference(wiki, spaces, name);
        if (locale != null) {
            documentReference = new DocumentReference(documentReference, locale);
        }
        String localSpaceReference = StringUtils.join(spaces, '.');
        when(this.localEntityReferenceSerializer.serialize(documentReference.getParent()))
            .thenReturn(localSpaceReference);
        when(this.explicitEntityReferenceResolver.resolve(localSpaceReference, EntityType.SPACE,
            documentReference.getWikiReference())).thenReturn(documentReference.getParent());
        return documentReference;
    }
}
