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
package org.xwiki.web;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.xwiki.model.script.ModelScriptService;
import org.xwiki.query.QueryException;
import org.xwiki.query.internal.DefaultQueryParameter;
import org.xwiki.query.internal.ScriptQuery;
import org.xwiki.query.script.QueryManagerScriptService;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.script.SecurityScriptServiceComponentList;
import org.xwiki.template.TemplateManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.velocity.VelocityManager;
import org.xwiki.velocity.internal.XWikiDateTool;
import org.xwiki.velocity.tools.JSONTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Test the {@code getdocuments.vm} template. Assert that the returned results are well-formed.
 *
 * @version $Id$
 * @since 13.9RC1
 * @since 13.4.4
 */
@ComponentList({
    XWikiDateTool.class,
    ModelScriptService.class,
})
@SecurityScriptServiceComponentList
@WCAG
class GetdocumentsPageTest extends PageTest
{
    private static final String GETDOCUMENTS = "getdocuments.vm";

    @Mock
    private QueryManagerScriptService queryService;

    @Mock
    private ScriptQuery query;

    private TemplateManager templateManager;

    private VelocityManager velocityManager;

    private JSONTool jsonTool;

    @BeforeEach
    void setUp() throws Exception
    {
        this.templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);
        this.velocityManager = this.oldcore.getMocker().getInstance(VelocityManager.class);
        this.oldcore.getMocker().registerComponent(ScriptService.class, "query", this.queryService);

        this.jsonTool = spy(new JSONTool());
        registerVelocityTool("jsontool", this.jsonTool);
    }

    @Test
    void removeObfuscatedResultsWhenTotalrowsLowerThanLimit() throws Exception
    {
        when(this.oldcore.getMockRightService().hasAccessLevel(eq("view"), any(), any(), any()))
            .thenReturn(false, true);
        this.request.put("limit", "2");
        initDefaultQueryMocks(3);
        when(this.query.execute()).thenReturn(Arrays.asList("XWiki.NotViewable", "XWiki.Viewable"));

        Map<String, Object> result = getJsonResultMap();

        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
        assertEquals(2, rows.size());
        assertEquals(2, result.get("returnedrows"));
        Map<String, Object> obfuscated = rows.get(0);
        assertFalse((boolean) obfuscated.get("doc_viewable"));
        assertEquals("obfuscated", obfuscated.get("doc_fullName"));

        Map<String, Object> viewable = rows.get(1);
        assertTrue((boolean) viewable.get("doc_viewable"));
        assertEquals("xwiki:XWiki.Viewable", viewable.get("doc_fullName"));
    }

    @Test
    void nonViewableResultsAreObfuscated() throws Exception
    {
        when(this.oldcore.getMockRightService().hasAccessLevel(eq("view"), any(), any(), any())).thenReturn(false,
            true);
        this.request.put("limit", "2");
        initDefaultQueryMocks(2);
        when(this.query.execute()).thenReturn(Arrays.asList("XWiki.NotViewable", "XWiki.Viewable"));

        Map<String, Object> result = getJsonResultMap();

        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
        assertEquals(1, rows.size());
        assertEquals(1, result.get("returnedrows"));

        Map<String, Object> viewable = rows.get(0);
        assertTrue((boolean) viewable.get("doc_viewable"));
        assertEquals("xwiki:XWiki.Viewable", viewable.get("doc_fullName"));
    }

    /**
     * Request the {@code doc.date} field, filtered by a date range using ISO 8601 based time intervals.
     */
    @Test
    void dateFilterBetweenISO8601() throws Exception
    {
        initDefaultQueryMocks(0);

        this.request.put("offset", "1");
        this.request.put("limit", "15");
        this.request.put("collist", "doc.date");
        this.request.put("doc.date_match", "between");
        this.request.put("doc.date/join_mode", "OR");
        this.request.put("childrenOf", "Sandbox");
        this.request.put("doc.date", "2021-09-22T00:00:00+02:00/2021-09-22T23:59:59+02:00");
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql(
            "WHERE 1=1 AND doc.fullName LIKE ?1 AND doc.fullName <> ?2 and doc.date between ?3 and ?4 ");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertNull(queryParams.get(0));
        assertEquals("Sandbox.WebHome", queryParams.get(1));
        assertEquals(1632261600000L, ((Date) queryParams.get(2)).getTime());
        assertEquals(1632347999000L, ((Date) queryParams.get(3)).getTime());
    }

    /**
     * Request the {@code doc.date} field, filtered by a date range using timestamp based time intervals.
     */
    @Test
    void dateFilterBetweenTimestamp() throws Exception
    {
        long start = 1632348000000L;
        long end = 1632434399999L;

        initDefaultQueryMocks(0);

        this.request.put("outputSyntax", "plain");
        this.request.put("transprefix", "platform.index.");
        this.request.put("classname", "");
        this.request.put("collist", "doc.title,doc.location,doc.date,doc.author,_likes");
        this.request.put("queryFilters", "currentlanguage,hidden");
        this.request.put("offset", "1");
        this.request.put("limit", "15");
        this.request.put("reqNo", "3");

        this.request.put("doc.date", String.format("%d-%d", start, end));
        this.request.put("sort", "doc.date");
        this.request.put("dir", "asc");
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql(
            "WHERE 1=1 and doc.date between ?1 and ?2 order by doc.date asc");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertEquals(start, ((Date) queryParams.get(0)).getTime());
        assertEquals(end, ((Date) queryParams.get(1)).getTime());
    }

    @Test
    void authorFilter() throws Exception
    {
        initDefaultQueryMocks(0);
        when(this.queryService.parameter()).thenAnswer(invocation -> new DefaultQueryParameter(null));

        this.request.put("childrenOf", "Sandbox");
        this.request.put("doc.author", "admin");
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql(
            "WHERE 1=1 AND doc.fullName LIKE ?1 AND doc.fullName <> ?2 AND upper(doc.author) like upper(?3) ");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertEquals(new DefaultQueryParameter(null).anyChars().literal("admin").anyChars(), queryParams.get(2));
    }

    private static Stream<Arguments> provideAuthorMatchTypes()
    {
        return Stream.of(
            Arguments.of("partial", "upper(doc.author) like upper(?1)",
                new DefaultQueryParameter(null).anyChars().literal("admin").anyChars()),
            Arguments.of("prefix", "upper(doc.author) like upper(?1)",
                new DefaultQueryParameter(null).literal("admin").anyChars()),
            Arguments.of("exact", "doc.author = ?1", "admin")
        );
    }

    @ParameterizedTest
    @MethodSource("provideAuthorMatchTypes")
    void authorFilterMatchTypes(String matchType, String expectedConstraint, Object expectedParameter)
        throws Exception
    {
        initDefaultQueryMocks(0);
        when(this.queryService.parameter()).thenAnswer(invocation -> new DefaultQueryParameter(null));

        this.request.put("doc.author", "admin");
        this.request.put("doc.author_match", matchType);
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql("WHERE 1=1 AND " + expectedConstraint + " ");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertEquals(List.of(expectedParameter), queryParams);
    }

    @Test
    void authorFilterEmpty() throws Exception
    {
        initDefaultQueryMocks(0);

        // Live Data sends a placeholder value with the "empty" operator.
        this.request.put("doc.author", "-");
        this.request.put("doc.author_match", "empty");
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql("WHERE 1=1 AND (doc.author = '' or doc.author is null) ");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertEquals(List.of(), queryParams);
    }

    @Test
    void authorFilterMatchesWildcardCharactersLiterally() throws Exception
    {
        initDefaultQueryMocks(0);
        when(this.queryService.parameter()).thenAnswer(invocation -> new DefaultQueryParameter(null));

        this.request.put("doc.author", "j_doe%");
        this.templateManager.render(GETDOCUMENTS);
        verify(this.queryService).hql("WHERE 1=1 AND upper(doc.author) like upper(?1) ");
        List<Object> queryParams = (List<Object>) this.velocityManager.getVelocityContext().get("queryParams");
        assertEquals(List.of(new DefaultQueryParameter(null).anyChars().literal("j_doe%").anyChars()), queryParams);
    }

    @Test
    void preventDOSAttackOnQueryItemsReturned() throws Exception
    {
        this.request.put("limit", "2000");

        this.templateManager.render(GETDOCUMENTS);

        // Unfortunately, we cannot verify that an error was sent as the request in the test doesn't store it.
        // So we can just verify that no query was performed.
        verifyNoInteractions(this.queryService);
    }

    /**
     * @return the captured JSON map before serialization, to make it easier for each test to assert the map content.
     */
    private Map<String, Object> getJsonResultMap() throws Exception
    {
        this.templateManager.render(GETDOCUMENTS);

        ArgumentCaptor<Object> argument = ArgumentCaptor.forClass(Object.class);
        verify(this.jsonTool).serialize(argument.capture());

        return (Map<String, Object>) argument.getValue();
    }

    private void initDefaultQueryMocks(long count) throws QueryException
    {
        when(this.queryService.hql(anyString())).thenReturn(this.query);
        when(this.query.addFilter(anyString())).thenReturn(this.query);
        when(this.query.setLimit(anyInt())).thenReturn(this.query);
        when(this.query.setOffset(anyInt())).thenReturn(this.query);
        when(this.query.bindValues(any(Map.class))).thenReturn(this.query);
        when(this.query.bindValues(any(List.class))).thenReturn(this.query);
        when(this.query.count()).thenReturn(count);
    }
}
