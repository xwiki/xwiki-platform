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

import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.query.Query;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.QueryManager;
import org.xwiki.rest.internal.resources.BaseSearchResult.SearchScope;
import org.xwiki.rest.internal.resources.wikis.WikiSearchResourceImpl;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the order field handling of {@link BaseSearchResult}.
 *
 * @version $Id$
 */
@ComponentTest
class BaseSearchResultTest
{
    private static final String PAGES_STATEMENT = "select distinct doc.fullName, doc.space, doc.name, doc.language%s "
        + "from XWikiDocument as doc  where ( upper(doc.content) like :keywords ) order by %s";

    private static final String OBJECTS_STATEMENT = "select distinct doc.fullName, doc.space, doc.name, "
        + "obj.className, obj.number%s from XWikiDocument as doc, BaseObject as obj, StringProperty as sp, "
        + "LargeStringProperty as lsp where obj.name=doc.fullName and sp.id.id = obj.id and lsp.id.id = obj.id "
        + "and (upper(sp.value) like :keywords or upper(lsp.value) like :keywords)  and doc.space<>'XWiki' "
        + "and doc.space<>'Admin' and doc.space<>'Panels' and doc.name<>'WebPreferences' order by %s";

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.DEBUG);

    @InjectMockComponents
    private WikiSearchResourceImpl resource;

    @MockComponent
    @Named("context")
    private ComponentManager componentManager;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    @MockComponent
    private QueryManager queryManager;

    private Query query;

    @BeforeComponent
    void beforeComponent()
    {
        // The resource reads the context when it's initialized.
        XWikiContext context = mock(XWikiContext.class);
        when(context.getWikiId()).thenReturn("xwiki");
        when(this.contextProvider.get()).thenReturn(context);
    }

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.componentManager.getInstance(XWikiContext.TYPE_PROVIDER)).thenReturn(this.contextProvider);
        when(this.componentManager.getInstance(QueryFilter.class, "hidden")).thenReturn(mock(QueryFilter.class));

        // Fluent Query mock: builder methods return the mock, execute() returns no rows.
        this.query = mock(Query.class, RETURNS_SELF);
        when(this.query.execute()).thenReturn(List.of());
        when(this.queryManager.createQuery(any(), any())).thenReturn(this.query);
    }

    private void searchPages(String orderField) throws Exception
    {
        this.resource.searchPages(List.of(SearchScope.CONTENT), "hello", "xwiki", null, false, 10, 0, orderField,
            "desc", false, false);
    }

    private void searchObjects(String orderField) throws Exception
    {
        this.resource.searchObjects("hello", "xwiki", null, false, 10, 0, orderField, "desc", false);
    }

    @Test
    void searchPagesOrderedByField() throws Exception
    {
        searchPages("title");

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT, ", doc.title", "doc.title desc"),
            Query.HQL);
    }

    @Test
    void searchPagesOrderedByFieldOfBaseQuery() throws Exception
    {
        searchPages("name");

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT, "", "doc.name desc"), Query.HQL);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "doc.title", "title desc", "title, doc.name", "title ASC, doc.fullName DESC",
        "upper(title)", "title'", "titlé", "1title",
        "fullName from XWikiDocument as doc join StringProperty as p on upper(p.value) like :keywords "
            + "and doc.fullName <> ' order by doc.fullName" })
    void searchPagesWithUnsupportedOrderField(String orderField) throws Exception
    {
        searchPages(orderField);

        verify(this.queryManager).createQuery(String.format(PAGES_STATEMENT, "", "doc.fullName asc"), Query.HQL);
        assertIgnoredOrderFieldLogged(orderField);
    }

    @Test
    void searchObjectsOrderedByField() throws Exception
    {
        searchObjects("title");

        verify(this.queryManager).createQuery(String.format(OBJECTS_STATEMENT, ", doc.title", "doc.title desc"),
            Query.XWQL);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "doc.title", "title'",
        "fullName from XWikiDocument as doc where doc.fullName <> ' order by doc.fullName" })
    void searchObjectsWithUnsupportedOrderField(String orderField) throws Exception
    {
        searchObjects(orderField);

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
}
