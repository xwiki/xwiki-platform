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
package org.xwiki.tag.internal.selector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.query.Query;
import org.xwiki.query.QueryManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.internal.XWikiBridge;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.store.XWikiStoreInterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.xwiki.security.authorization.Right.VIEW;

/**
 * Test of {@link ExhaustiveCheckTagsSelector}.
 *
 * @version $Id$
 * @since 15.0RC1
 * @since 14.4.8
 * @since 14.10.4
 */
@ComponentTest
class ExhaustiveCheckTagsSelectorTest
{
    public static final DocumentReference PAGE0 = new DocumentReference("xwiki", "Space", "Page0");

    public static final DocumentReference PAGE1 = new DocumentReference("xwiki", "Space", "Page1");

    private static final String ALL_TAGS_SELECT = "select distinct lower(item), item, doc.fullName "
        + "from XWikiDocument as doc, BaseObject as obj, DBStringListProperty as prop join prop.list item "
        + "where obj.name=doc.fullName "
        + "and obj.className='XWiki.TagClass' "
        + "and obj.id=prop.id.id "
        + "and prop.id.name='tags' ";

    private static final String ALL_TAGS_ORDER = "order by lower(item), item, doc.fullName";

    @InjectMockComponents
    private ExhaustiveCheckTagsSelector tagsSelector;

    @MockComponent
    protected Provider<XWikiContext> contextProvider;

    @MockComponent
    protected ContextualAuthorizationManager contextualAuthorizationManager;

    @MockComponent
    @Named("current")
    protected DocumentReferenceResolver<String> stringDocumentReferenceResolver;

    @MockComponent
    private XWikiBridge xwikiBridge;

    @Mock
    private XWikiContext context;

    @Mock
    private XWiki wiki;

    @Mock
    private XWikiStoreInterface store;

    @Mock
    private QueryManager queryManager;

    @Mock
    private Query query;

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.contextProvider.get()).thenReturn(this.context);
        when(this.context.getWiki()).thenReturn(this.wiki);
        when(this.wiki.getStore()).thenReturn(this.store);
        when(this.store.getQueryManager()).thenReturn(this.queryManager);
        when(this.queryManager.createQuery(anyString(), anyString())).thenReturn(this.query);
        when(this.query.addFilter(any())).thenReturn(this.query);
        when(this.query.setOffset(anyInt())).thenReturn(this.query);
        when(this.query.setLimit(anyInt())).thenReturn(this.query);
        when(this.query.bindValue(anyString(), any())).thenReturn(this.query);
        initializeDocumentReferenceResolver();
    }

    /**
     * The stream of arguments contains three {@link Arguments}
     * <ol>
     *     <li>The first one is a {@link List} of {@link Object} arrays. Index 0 is a tag, and Index 1 is a document
     *     reference. This corresponds to the values returned by the database. The order is important and the entries
     *     must be sorted by tag ignoring the case, like the database does
     *     <li>The second one is a {@link Map} of {@link DocumentReference} and {@link Boolean}. The document reference
     *     corresponds to the serialized forms from the first argument (two document references are available
     *     {@code xwiki:Space.Page0}, and {@code xwiki:Space.Page1})
     *     <li>The third one is a {@link List} of {@link String} of the expected tags
     * </ol>
     *
     * @return a {@link Stream} of arguments.
     */
    public static Stream<Arguments> getAllTagsSource()
    {
        return Stream.of(
            // No results
            Arguments.of(
                List.of(),
                Map.of(),
                List.of()
            ),
            // A single result, the page is viewable
            Arguments.of(
                List.<Object[]>of(
                    new Object[] { "Tag0", "xwiki:Space.Page0" }
                ),
                Map.of(
                    PAGE0, true
                ),
                List.of("Tag0")
            ),
            // A single result, the page is not viewable
            Arguments.of(
                List.<Object[]>of(
                    new Object[] { "Tag0", "xwiki:Space.Page0" }
                ),
                Map.of(
                    PAGE0, false
                ),
                List.of()
            ),
            // Two pages, Page0 is viewable, Page 1 is not
            Arguments.of(
                List.of(
                    new Object[] { "All", "xwiki:Space.Page0" },
                    new Object[] { "all", "xwiki:Space.Page1" },
                    new Object[] { "Page0", "xwiki:Space.Page0" },
                    new Object[] { "Page1", "xwiki:Space.Page1" }
                ),
                Map.of(
                    PAGE0, true,
                    PAGE1, false
                ),
                List.of("All", "Page0")
            ),
            // Two pages, both are viewable
            Arguments.of(
                List.of(
                    new Object[] { "All", "xwiki:Space.Page0" },
                    new Object[] { "All", "xwiki:Space.Page1" },
                    new Object[] { "all", "xwiki:Space.Page1" },
                    new Object[] { "Page0", "xwiki:Space.Page0" },
                    new Object[] { "Page1", "xwiki:Space.Page1" }
                ),
                Map.of(
                    PAGE0, true,
                    PAGE1, true
                ),
                List.of("All", "all", "Page0", "Page1")
            ),
            // A tag carried by a non-viewable page and by a viewable one is returned, whatever their order
            Arguments.of(
                List.of(
                    new Object[] { "Shared", "xwiki:Space.Page1" },
                    new Object[] { "Shared", "xwiki:Space.Page0" }
                ),
                Map.of(
                    PAGE0, true,
                    PAGE1, false
                ),
                List.of("Shared")
            )
        );
    }

    @ParameterizedTest
    @MethodSource("getAllTagsSource")
    void getAllTags(List<Object[]> values, Map<DocumentReference, Boolean> viewRightsMap, List<String> expectedTags)
        throws Exception
    {
        viewRightsMap
            .forEach((key, value) -> when(this.contextualAuthorizationManager.hasAccess(VIEW, key)).thenReturn(value));

        when(this.query.<Object[]>execute()).thenReturn(toRows(values));
        assertEquals(expectedTags, this.tagsSelector.getAllTags());
        // The results must be ordered by tag, otherwise the documents of an already accepted tag can't be skipped.
        verify(this.queryManager).createQuery(ALL_TAGS_SELECT + ALL_TAGS_ORDER, Query.HQL);
        // All the tags are requested, so there's no point in starting with a small batch.
        verify(this.query).setLimit(10000);
        verify(this.query, never()).bindValue(anyString(), any());
    }

    @Test
    void getAllTagsWithOffsetAndLimit() throws Exception
    {
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(true);
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE1)).thenReturn(false);

        // The offset only counts the viewable tags.
        when(this.query.<Object[]>execute()).thenReturn(toRows(List.of(
            new Object[] { "Hidden", "xwiki:Space.Page1" },
            new Object[] { "Tag0", "xwiki:Space.Page0" },
            new Object[] { "Tag1", "xwiki:Space.Page1" },
            new Object[] { "Tag1", "xwiki:Space.Page0" },
            new Object[] { "Tag2", "xwiki:Space.Page0" },
            new Object[] { "Tag3", "xwiki:Space.Page0" }
        )));

        assertEquals(List.of("Tag1", "Tag2"), this.tagsSelector.getAllTags(1, 2));
    }

    @Test
    void getAllTagsContinuesAfterTheLastDocument() throws Exception
    {
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(true);
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE1)).thenReturn(false);

        // The first batch contains twice the requested number of rows, none of them viewable.
        List<Object[]> firstBatch = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            firstBatch.add(new Object[] { "Tag" + i, "xwiki:Space.Page1" });
        }
        when(this.query.<Object[]>execute()).thenReturn(toRows(firstBatch),
            toRows(List.<Object[]>of(new Object[] { "Viewable", "xwiki:Space.Page0" })));

        assertEquals(List.of("Viewable"), this.tagsSelector.getAllTags(0, 10));
        verify(this.queryManager).createQuery(ALL_TAGS_SELECT + ALL_TAGS_ORDER, Query.HQL);
        // The last tag hasn't been accepted, so its other documents still need to be checked.
        verify(this.queryManager).createQuery(ALL_TAGS_SELECT
            + "and (lower(item) > :lowerTag or (lower(item) = :lowerTag "
            + "and (item > :tag or (item = :tag and doc.fullName > :fullName)))) " + ALL_TAGS_ORDER, Query.HQL);
        verify(this.query).bindValue("lowerTag", "tag19");
        verify(this.query).bindValue("tag", "Tag19");
        verify(this.query).bindValue("fullName", "xwiki:Space.Page1");
        verify(this.query).setLimit(20);
        verify(this.query).setLimit(40);
        verify(this.query, times(2)).execute();
        verify(this.query, never()).setOffset(anyInt());
    }

    @Test
    void getAllTagsSkipsTheDocumentsOfTheLastAcceptedTag() throws Exception
    {
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(true);
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE1)).thenReturn(true);

        // The first batch only contains documents of a tag that is accepted on its first document, so the next batch
        // must start after the last document of this tag instead of loading its remaining documents.
        when(this.query.<Object[]>execute()).thenReturn(toRows(List.of(
            new Object[] { "Shared", "xwiki:Space.Page0" },
            new Object[] { "Shared", "xwiki:Space.Page1" },
            new Object[] { "Shared", "xwiki:Space.Page2" },
            new Object[] { "Shared", "xwiki:Space.Page3" }
        )), toRows(List.<Object[]>of(new Object[] { "Tag0", "xwiki:Space.Page0" })));

        assertEquals(List.of("Shared", "Tag0"), this.tagsSelector.getAllTags(0, 2));
        verify(this.queryManager).createQuery(ALL_TAGS_SELECT
            + "and (lower(item) > :lowerTag or (lower(item) = :lowerTag and item > :tag)) " + ALL_TAGS_ORDER,
            Query.HQL);
        verify(this.query).bindValue("lowerTag", "shared");
        verify(this.query).bindValue("tag", "Shared");
        verify(this.query, never()).bindValue(eq("fullName"), any());
        verify(this.query).setLimit(4);
        verify(this.query).setLimit(8);
        verify(this.contextualAuthorizationManager, never()).hasAccess(VIEW, PAGE1);
    }

    @Test
    void getAllTagsStopsOnceTheLimitIsReached() throws Exception
    {
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(true);

        List<Object[]> firstBatch = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            firstBatch.add(new Object[] { "Tag" + i, "xwiki:Space.Page0" });
        }
        when(this.query.<Object[]>execute()).thenReturn(toRows(firstBatch));

        assertEquals(List.of("Tag0", "Tag1"), this.tagsSelector.getAllTags(0, 2));
        verify(this.query).execute();
    }

    @Test
    void getAllTagsLimitsTheBatchSize() throws Exception
    {
        when(this.query.<Object[]>execute()).thenReturn(List.of());

        assertEquals(List.of(), this.tagsSelector.getAllTags(Integer.MAX_VALUE, 1000));
        verify(this.query).setLimit(10000);
    }

    @Test
    void getAllTagsWithZeroLimit() throws Exception
    {
        assertEquals(List.of(), this.tagsSelector.getAllTags(0, 0));
        verifyNoInteractions(this.queryManager);
    }

    @Test
    void guestWhenViewRequiresAuthentication() throws Exception
    {
        when(this.xwikiBridge.needsAuthentication(VIEW)).thenReturn(true);

        assertEquals(List.of(), this.tagsSelector.getAllTags());
        assertEquals(List.of(), this.tagsSelector.getAllTags(0, 10));
        assertEquals(Map.of(), this.tagsSelector.getTagCountForQuery(null, null, (List<Object>) null));
        assertEquals(Map.of(), this.tagsSelector.getTagCountForQuery(null, null, (Map<String, Object>) null));
        assertEquals(List.of(), this.tagsSelector.getDocumentsWithTag("Tag0", false, false));
        verifyNoInteractions(this.queryManager);
        verifyNoInteractions(this.contextualAuthorizationManager);
    }

    @Test
    void userWhenViewRequiresAuthentication() throws Exception
    {
        when(this.context.getUserReference()).thenReturn(new DocumentReference("xwiki", "XWiki", "User"));
        when(this.xwikiBridge.needsAuthentication(VIEW)).thenReturn(true);
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(true);
        when(this.query.<Object[]>execute())
            .thenReturn(toRows(List.<Object[]>of(new Object[] { "Tag0", "xwiki:Space.Page0" })));

        assertEquals(List.of("Tag0"), this.tagsSelector.getAllTags());
    }

    /**
     * Add the lower case variant of the tag that the query selects to order the tags.
     */
    private static List<Object[]> toRows(List<Object[]> values)
    {
        return values.stream().map(row -> new Object[] { ((String) row[0]).toLowerCase(), row[0], row[1] }).toList();
    }

    @Test
    void getAllTagsChecksEachDocumentOnlyOnce() throws Exception
    {
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE0)).thenReturn(false);
        when(this.contextualAuthorizationManager.hasAccess(VIEW, PAGE1)).thenReturn(true);

        // Page0 is never viewable, so it is met again for each tag, but its right must be checked only once. Page1 is
        // viewable, so the second document of "Shared" doesn't need to be checked at all.
        when(this.query.<Object[]>execute()).thenReturn(toRows(List.of(
            new Object[] { "Shared", "xwiki:Space.Page1" },
            new Object[] { "Shared", "xwiki:Space.Page0" },
            new Object[] { "Tag0", "xwiki:Space.Page0" },
            new Object[] { "Tag1", "xwiki:Space.Page0" }
        )));

        assertEquals(List.of("Shared"), this.tagsSelector.getAllTags());
        verify(this.contextualAuthorizationManager).hasAccess(VIEW, PAGE0);
        verify(this.contextualAuthorizationManager).hasAccess(VIEW, PAGE1);
    }

    /**
     * The stream of arguments contains three {@link Arguments}
     * <ol>
     *     <li>The first one is a {@link List} of {@link Object} arrays. Index 0 is a document reference, and Index 1
     *     is a tag. This corresponds to the values returned by the database. The order is important and the entries
     *     must be sorted by document reference
     *     <li>The second one is a {@link Map} of {@link DocumentReference} and {@link Boolean}. The document reference
     *     corresponds to the serialized forms from the first argument (two document references are available
     *     {@code xwiki:Space.Page0}, and {@code xwiki:Space.Page1})
     *     <li>The third one is a {@link Map} of {@link String} and {@link Integer} of the expected tags and their
     *     respective count
     * </ol>
     *
     * @return a {@link Stream} of arguments.
     */
    public static Stream<Arguments> getTagCountForQuerySource()
    {
        return Stream.of(
            // No results
            Arguments.of(
                List.of(),
                Map.of(),
                Map.of()
            ),
            // A single result, the page is viewable
            Arguments.of(
                List.<Object[]>of(
                    new Object[] { "xwiki:Space.Page0", "Tag0" }
                ),
                Map.of(
                    PAGE0, true
                ),
                Map.of("Tag0", 1)
            ),
            // A single result, the page is not viewable
            Arguments.of(
                List.<Object[]>of(
                    new Object[] { "xwiki:Space.Page0", "Tag0" }
                ),
                Map.of(
                    PAGE0, false
                ),
                Map.of()
            ),
            // Two pages, Page0 is viewable, Page 1 is not
            Arguments.of(
                List.of(
                    new Object[] { "xwiki:Space.Page0", "Page0" },
                    new Object[] { "xwiki:Space.Page0", "All" },
                    new Object[] { "xwiki:Space.Page1", "Page1" },
                    new Object[] { "xwiki:Space.Page1", "all" }
                ),
                Map.of(
                    PAGE0, true,
                    PAGE1, false
                ),
                Map.of(
                    "All", 1,
                    "Page0", 1
                )
            ),
            // Two pages, both are viewable
            Arguments.of(
                List.of(
                    new Object[] { "xwiki:Space.Page0", "Page0" },
                    new Object[] { "xwiki:Space.Page0", "All" },
                    new Object[] { "xwiki:Space.Page1", "Page1" },
                    new Object[] { "xwiki:Space.Page1", "All" }
                ),
                Map.of(
                    PAGE0, true,
                    PAGE1, true
                ),
                Map.of(
                    "All", 2,
                    "Page0", 1,
                    "Page1", 1
                )
            )
        );
    }

    @ParameterizedTest
    @MethodSource("getTagCountForQuerySource")
    void getTagCountForQuery(List<Object[]> values, Map<DocumentReference, Boolean> viewRightsMap,
        Map<String, Integer> expectedTags) throws Exception
    {
        viewRightsMap
            .forEach((key, value) -> when(this.contextualAuthorizationManager.hasAccess(VIEW, key)).thenReturn(value));

        when(this.query.<Object[]>execute()).thenReturn(values);
        assertEquals(expectedTags, this.tagsSelector.getTagCountForQuery(null, null, (List<Object>) null));
    }

    /**
     * The stream of arguments contains three {@link Arguments}
     * <ol>
     *     <li>The first one is a {@link Map} of {@link DocumentReference} and {@link Boolean}. The document reference
     *     corresponds to the serialized forms from the first argument (two document references are available
     *     {@code xwiki:Space.Page0}, and {@code xwiki:Space.Page1})
     *     <li>The second one is a {@link List} of {@link String}. The element are document references of document with
     *     the given tag
     *     <li>The third one is a {@link List} of {@link String} of the expected returned document references
     * </ol>
     *
     * @return a {@link Stream} of arguments.
     */
    public static Stream<Arguments> getDocumentsWithTagSource()
    {
        return Stream.of(
            Arguments.of(
                Map.of(),
                List.of(),
                List.of()
            ),
            Arguments.of(
                Map.of(
                    PAGE0, true,
                    PAGE1, false
                ),
                List.of("xwiki:Space.Page0", "xwiki:Space.Page1"),
                List.of("xwiki:Space.Page0")
            )
        );
    }

    @ParameterizedTest
    @MethodSource("getDocumentsWithTagSource")
    void getDocumentsWithTag(Map<DocumentReference, Boolean> viewRightsMap, List<String> results, List<String> expected)
        throws Exception
    {
        viewRightsMap
            .forEach((key, value) -> when(this.contextualAuthorizationManager.hasAccess(VIEW, key)).thenReturn(value));
        when(this.query.<String>execute()).thenReturn(results);

        assertEquals(expected, this.tagsSelector.getDocumentsWithTag("Tag0", false, false));
    }

    private void initializeDocumentReferenceResolver()
    {
        when(this.stringDocumentReferenceResolver.resolve("xwiki:Space.Page0"))
            .thenReturn(PAGE0);
        when(this.stringDocumentReferenceResolver.resolve("xwiki:Space.Page1"))
            .thenReturn(PAGE1);
    }
}
