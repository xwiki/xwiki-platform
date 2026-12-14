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
package org.xwiki.rest.internal.resources;

import java.net.URI;
import java.util.List;

import jakarta.inject.Named;
import jakarta.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.localization.LocalizationContext;
import org.xwiki.model.reference.EntityReferenceProvider;
import org.xwiki.query.Query;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.QueryManager;
import org.xwiki.rest.internal.ModelFactory;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.xwiki.rest.internal.resources.KeywordSearchScope.CONTENT;
import static org.xwiki.rest.internal.resources.KeywordSearchScope.OBJECTS;

/**
 * Unit tests for {@link DatabaseKeywordSearchSource}, focusing on the order-field HQL injection guard and the
 * {@code null} keywords short-circuit.
 *
 * @version $Id$
 */
@ComponentTest
class DatabaseKeywordSearchSourceTest
{
    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.DEBUG);

    @InjectMockComponents
    private DatabaseKeywordSearchSource source;

    @MockComponent
    private ContextualAuthorizationManager authorizationManager;

    @MockComponent
    @Named("hidden/space")
    private QueryFilter hiddenSpaceFilter;

    @MockComponent
    @Named("hidden/document")
    private QueryFilter hiddenDocumentFilter;

    @MockComponent
    private LocalizationContext localizationContext;

    @MockComponent
    private ModelFactory modelFactory;

    @MockComponent
    private EntityReferenceProvider defaultEntityReferenceProvider;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    private Query query;

    @BeforeEach
    void setUp() throws Exception
    {
        XWikiContext context = mock(XWikiContext.class);
        when(this.contextProvider.get()).thenReturn(context);
        when(context.getWikiId()).thenReturn("xwiki");

        // Fluent Query mock: builder methods return the mock, execute() returns no rows.
        this.query = mock(Query.class, RETURNS_SELF);
        when(this.query.execute()).thenReturn(List.of());
        when(this.queryManager.createQuery(any(), any())).thenReturn(this.query);
    }

    private static final URI BASE_URI = URI.create("http://localhost");

    private static final String PAGES_STATEMENT_START =
        "select distinct doc.fullName, doc.space, doc.name, doc.language%s from XWikiDocument as doc  where ( "
            + "upper(doc.content) like :keywords ) order by %s";

    private static final String OBJECTS_STATEMENT = "select distinct doc.fullName, doc.space, doc.name, "
        + "obj.className, obj.number%s from XWikiDocument as doc, BaseObject as obj, StringProperty as sp, "
        + "LargeStringProperty as lsp where obj.name=doc.fullName and sp.id.id = obj.id and lsp.id.id = obj.id "
        + "and (upper(sp.value) like :keywords or upper(lsp.value) like :keywords)  and doc.space<>'XWiki' "
        + "and doc.space<>'Admin' and doc.space<>'Panels' and doc.name<>'WebPreferences' order by %s";

    private KeywordSearchOptions options(String orderField, KeywordSearchScope... scopes)
    {
        return KeywordSearchOptions.builder()
            .searchScopes(List.of(scopes))
            .orderField(orderField)
            .order("desc")
            .number(10)
            .start(0)
            .withPrettyNames(false)
            .isLocaleAware(false)
            .build();
    }

    @Test
    void searchPagesOrderedByField() throws Exception
    {
        this.source.search("hello", options("title", CONTENT), BASE_URI);

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT_START, ", doc.title", "doc.title desc"),
            Query.HQL);
    }

    @Test
    void searchPagesOrderedByFieldOfBaseQuery() throws Exception
    {
        this.source.search("hello", options("name", CONTENT), BASE_URI);

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT_START, "", "doc.name desc"), Query.HQL);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "doc.title", "title desc", "title, doc.name", "title ASC, doc.fullName DESC",
        "upper(title)", "title'", "titl\u00e9", "1title",
        "fullName from XWikiDocument as doc join StringProperty as p on upper(p.value) like :keywords "
            + "and doc.fullName <> ' order by doc.fullName" })
    void searchPagesWithUnsupportedOrderField(String orderField) throws Exception
    {
        this.source.search("hello", options(orderField, CONTENT), BASE_URI);

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT_START, "", "doc.fullName asc"),
            Query.HQL);
        assertIgnoredOrderFieldLogged(orderField);
    }

    @Test
    void searchObjectsOrderedByField() throws Exception
    {
        this.source.search("hello", options("title", OBJECTS), BASE_URI);

        verify(this.queryManager).createQuery(String.format(OBJECTS_STATEMENT, ", doc.title", "doc.title desc"),
            Query.XWQL);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "doc.title", "title'",
        "fullName from XWikiDocument as doc where doc.fullName <> ' order by doc.fullName" })
    void searchObjectsWithUnsupportedOrderField(String orderField) throws Exception
    {
        this.source.search("hello", options(orderField, OBJECTS), BASE_URI);

        verify(this.queryManager).createQuery(String.format(OBJECTS_STATEMENT, "", "doc.fullName asc"),
            Query.XWQL);
        assertIgnoredOrderFieldLogged(orderField);
    }

    private void assertIgnoredOrderFieldLogged(String orderField)
    {
        if (orderField.isBlank()) {
            // No order field requested: nothing to ignore.
            assertEquals(0, this.logCapture.size());
        } else {
            assertEquals(1, this.logCapture.size());
            assertEquals(String.format("Ignoring the unsupported order field [%s]: it's not a document field name.",
                orderField), this.logCapture.getMessage(0));
        }
    }

    @Test
    void nullKeywordsReturnsNoResultsAndRunsNoQuery() throws Exception
    {
        List<?> results = this.source.search(null, options("title", CONTENT, OBJECTS), BASE_URI);

        assertTrue(results.isEmpty());
        verify(this.queryManager, never()).createQuery(any(), any());
    }
}
