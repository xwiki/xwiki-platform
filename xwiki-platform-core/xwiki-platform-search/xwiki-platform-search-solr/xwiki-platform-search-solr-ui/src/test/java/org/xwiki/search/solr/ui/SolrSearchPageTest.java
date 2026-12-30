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
package org.xwiki.search.solr.ui;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrDocumentList;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.icon.IconManagerScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryExecutor;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.internal.DefaultQuery;
import org.xwiki.query.internal.ScriptQuery;
import org.xwiki.query.script.QueryManagerScriptService;
import org.xwiki.query.solr.SolrQueryScriptService;
import org.xwiki.query.solr.internal.SafeSolrQueryValidator;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.script.service.ScriptService;
import org.xwiki.search.solr.internal.DefaultSolrUtils;
import org.xwiki.search.solr.script.SolrIndexScriptService;
import org.xwiki.security.script.SecurityScriptService;
import org.xwiki.template.internal.macro.TemplateMacro;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.TestNoScriptMacro;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.text.StringUtils;
import org.xwiki.user.DefaultUserComponentList;
import org.xwiki.user.internal.AllUserPropertiesResolver;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.plugin.feed.FeedPlugin;
import com.xpn.xwiki.web.XWikiServletResponseStub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Page test for {@code Main.SolrSearch}.
 *
 * @version $Id$
 */
@ComponentList({
    TemplateMacro.class,
    TestNoScriptMacro.class,
    AllUserPropertiesResolver.class,
    SolrQueryScriptService.class,
    SafeSolrQueryValidator.class,
    DefaultSolrUtils.class
})
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@HTML50ComponentList
@XWikiSyntax21ComponentList
@DefaultUserComponentList
@WCAG
class SolrSearchPageTest extends PageTest
{
    private static final String WIKI_NAME = "xwiki";

    private static final String MAIN_SPACE = "Main";

    private static final DocumentReference SOLR_SEARCH_REFERENCE =
        new DocumentReference(WIKI_NAME, MAIN_SPACE, "SolrSearch");

    private static final DocumentReference SOLR_SEARCH_MACROS_REFERENCE =
        new DocumentReference(WIKI_NAME, MAIN_SPACE, "SolrSearchMacros");

    // 2025-12-01T10:00:00Z
    private static final Date DATE = new Date(1764583200000L);

    @BeforeEach
    void setUp() throws Exception
    {
        this.xwiki.initializeMandatoryDocuments(this.context);

        this.xwiki.getPluginManager().addPlugin("feed", FeedPlugin.class.getName(), this.context);

        loadPage(SOLR_SEARCH_MACROS_REFERENCE);
    }

    @Test
    void noEmptyParagraph() throws Exception
    {
        // Prevent that the search UI triggers a redirect.
        this.request.put("r", "1");
        Document searchDocument = renderHTMLPage(SOLR_SEARCH_REFERENCE);
        Element firstElement = searchDocument.body().firstElementChild();
        assertNotNull(firstElement);
        // When there is whitespace inserted in the Velocity macro output, the first tag is a paragraph instead.
        assertEquals("div", firstElement.tagName());
        assertEquals("search-ui", firstElement.className());
    }

    @Test
    void checkRSSFeedContent() throws Exception
    {
        String unescapedText = "<b>}}}{{noscript}}</b>";
        String escapedText = "&lt;b&gt;}}}{{noscript}}&lt;/b&gt;";

        this.request.put("text", unescapedText);

        String rssFeed = getRSSFeed();

        assertTrue(rssFeed.contains("<title>search.rss [[" + escapedText + "]]</title>"));
        assertTrue(rssFeed.contains("<description>search.rss [[" + escapedText + "]]</description>"));
    }

    @Test
    void supportedRequestParameters() throws Exception
    {
        List<Query> executedQueries = mockQueryExecution();

        this.request.put("text", "text");
        this.request.put("f_type", "DOCUMENT");
        this.request.put("f_property.My$20Space.Été.prop_string", "(value* OR other*)");
        this.request.put("f_property.My-App.Code.TagClass.tags_string", "tag");
        this.request.put("f_date", "[NOW-1DAY TO NOW]");
        this.request.put("f_creationdate", "[2024-01-01T00:00:00.000Z TO NOW/DAY+1DAY}");
        this.request.put("f_attsize", "{1024 TO *]");
        this.request.put("sort", "property.My$20Space.Été.prop_sortString");
        this.request.put("sortOrder", "asc");
        this.request.put("boost", "title^2 name^1.5 doccontent");

        getRSSFeed();

        assertEquals(1, executedQueries.size());
        Map<String, Object> parameters = executedQueries.get(0).getNamedParameters();
        List<?> filterQueries = (List<?>) parameters.get("fq");
        assertTrue(filterQueries.containsAll(List.of(
            "{!tag=type}type:(\"DOCUMENT\")",
            "{!tag=property.My$20Space.Été.prop_string}property.My$20Space.Été.prop_string:((value* OR other*))",
            "{!tag=property.My-App.Code.TagClass.tags_string}property.My-App.Code.TagClass.tags_string:(\"tag\")",
            "{!tag=date}date:([NOW-1DAY TO NOW])",
            "{!tag=creationdate}creationdate:([2024-01-01T00:00:00.000Z TO NOW/DAY+1DAY})",
            "{!tag=attsize}attsize:({1024 TO *])")),
            filterQueries.toString());
        assertEquals("property.My$20Space.Été.prop_sortString asc", parameters.get("sort"));
        assertEquals("title^2 name^1.5 doccontent", parameters.get("qf"));
    }

    @Test
    void unsupportedRequestParametersAreIgnored() throws Exception
    {
        List<Query> executedQueries = mockQueryExecution();

        this.request.put("text", "text");
        this.request.put("f_type", "DOCUMENT");
        this.request.put("f_some field", "value");
        this.request.put("f_$other", "value");
        this.request.put("f__query_", "{!term f=name}value");
        this.request.put("f_space", "{!lucene TO v=$text}");
        this.request.put("f_date", "[NOW-1DAY TO NOW] {!tag=date}");
        this.request.put("f_attsize", "[1 TO 2] OR name:value");
        this.request.put("f_creationdate", "[\"2024-01-01T00:00:00Z\" TO *]");
        this.request.put("f_name", "(name:value*)");
        this.request.put("f_title", "${text}");
        this.request.put("sort", "sum(1,2)");

        getRSSFeed();

        assertEquals(1, executedQueries.size());
        Map<String, Object> parameters = executedQueries.get(0).getNamedParameters();
        List<?> filterQueries = (List<?>) parameters.get("fq");
        assertTrue(filterQueries.stream().map(Object::toString).noneMatch(filterQuery -> filterQuery.contains("some field")
            || filterQuery.contains("other") || filterQuery.contains("_query_")), filterQueries.toString());
        // The unsupported values are used as literal values.
        assertTrue(filterQueries.containsAll(List.of(
            "{!tag=date}date:(\"\\[NOW\\-1DAY\\ TO\\ NOW\\]\\ \\{\\!tag=date\\}\")",
            "{!tag=attsize}attsize:(\"\\[1\\ TO\\ 2\\]\\ \\OR\\ name\\:value\")",
            "{!tag=creationdate}creationdate:(\"\\[\\\"2024\\-01\\-01T00\\:00\\:00Z\\\"\\ TO\\ \\*\\]\")",
            "{!tag=name}name:(\"\\(name\\:value\\*\\)\")",
            "{!tag=title}title:(\"$\\{text\\}\")",
            "{!tag=space}space:(\"\\{\\!lucene\\ TO\\ v=$text\\}\")")), filterQueries.toString());
        assertEquals("score desc", parameters.get("sort"));
    }

    /**
     * Verifies that the RSS feed of a search lists every search result with its date, version and last author.
     * <ol>
     * <li>Create two pages matching the search text, with different titles, versions and last authors.</li>
     * <li>Search for the text {@code wiki}.</li>
     * <li>Request the RSS feed of this search, as its link does: most recent results first, output as RSS.</li>
     * <li>Check that the search is sorted by date, most recent first.</li>
     * <li>Check that the response is an RSS feed with one item per search result, each with its title, link, date,
     * version and last author.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Search%20Tests/RSS%20for%20Search%20feature">Manual test:
     *     RSS for Search feature</a>
     */
    @Test
    void rssFeedListsSearchResults() throws Exception
    {
        DocumentReference firstPage = createPage("First", "First wiki page", "Alice", "2.1");
        DocumentReference secondPage = createPage("Second", "Second wiki page", "Bob", "1.1");
        List<Query> executedQueries = mockQueryExecution(firstPage, secondPage);
        this.request.put("text", "wiki");

        // The parameters the RSS feed link adds to the search page (see searchResultsDisplayRSSFeedLink).
        this.request.put("sort", "date");
        this.request.put("sortOrder", "desc");
        this.request.put("outputSyntax", "plain");
        String rssFeed = getRSSFeed();

        assertEquals(1, executedQueries.size());
        assertEquals("date desc", executedQueries.get(0).getNamedParameters().get("sort"));
        assertEquals("application/rss+xml", this.response.getContentType());
        Document feed = Jsoup.parse(rssFeed, Parser.xmlParser());
        Elements items = feed.select("rss > channel > item");
        assertEquals(2, items.size(), rssFeed);
        assertFeedItem(items.get(0), "First wiki page", "/xwiki/bin/view/Sandbox/First", "2.1", "Alice");
        assertFeedItem(items.get(1), "Second wiki page", "/xwiki/bin/view/Sandbox/Second", "1.1", "Bob");
    }

    /**
     * Verifies that the search results page links to the RSS feed of the current search.
     * <ol>
     * <li>Display the search page for the text {@code wiki}, filtered on pages, from the 11th result.</li>
     * <li>Check that the matching page is listed.</li>
     * <li>Check that the "RSS feed for search on [wiki]" link, with an RSS icon, is displayed at the bottom of the
     * results.</li>
     * <li>Check that this link targets the RSS feed of the same search (same text and filters), listing the most
     * recent results first, starting from the first one.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Search%20Tests/RSS%20for%20Search%20feature">Manual test:
     *     RSS for Search feature</a>
     */
    @Test
    void searchResultsDisplayRSSFeedLink() throws Exception
    {
        mockQueryExecution(createPage("First", "First wiki page", "Alice", "1.1"));
        IconManagerScriptService iconManagerScriptService = mock(IconManagerScriptService.class);
        when(iconManagerScriptService.renderHTML(anyString()))
            .then(invocation -> "<span class=\"icon-" + invocation.getArgument(0) + "\"></span>");
        this.componentManager.registerComponent(ScriptService.class, "icon", iconManagerScriptService);
        // The results pagination validates its limit against the configured query items limit.
        this.componentManager.registerComponent(ScriptService.class, SecurityScriptService.ROLEHINT,
            mock(SecurityScriptService.class));

        this.request.put("r", "1");
        this.request.put("text", "wiki");
        this.request.put("f_type", "DOCUMENT");
        this.request.put("firstIndex", "10");
        Document searchPage = renderHTMLPage(SOLR_SEARCH_REFERENCE);
        Elements resultTitles = searchPage.select(".search-result-title a");
        assertEquals(1, resultTitles.size(), searchPage.outerHtml());
        assertTrue(resultTitles.get(0).text().endsWith("First wiki page"), resultTitles.get(0).text());

        Element rssLink = searchPage.selectFirst(".search-results-left > a:last-child");
        assertNotNull(rssLink, searchPage.outerHtml());
        assertEquals("search.rss [[wiki]]", rssLink.text());
        assertNotNull(rssLink.selectFirst("span.icon-rss"), rssLink.outerHtml());
        String[] href = rssLink.attr("href").split("\\?", 2);
        assertEquals("/xwiki/bin/get/Main/SolrSearch", href[0]);
        // The feed keeps the search text and filters, and lists the most recent results, starting from the first one.
        assertEquals(Set.of("r=1", "text=wiki", "f_type=DOCUMENT", "sort=date", "sortOrder=desc", "outputSyntax=plain",
            "media=rss"), Set.of(href[1].split("&")));
    }

    private void assertFeedItem(Element item, String title, String link, String version, String author)
    {
        assertEquals(title, item.selectFirst("title").text());
        String itemLink = item.selectFirst("link").text();
        assertTrue(itemLink.contains(link), itemLink);
        assertEquals("Mon, 01 Dec 2025 10:00:00 GMT", item.selectFirst("pubDate").text());
        String description = item.selectFirst("description").text();
        assertEquals("Version " + version + " edited by " + author + " on " + DATE, description);
    }

    private DocumentReference createPage(String name, String title, String author, String version)
        throws Exception
    {
        DocumentReference reference = new DocumentReference(WIKI_NAME, "Sandbox", name);
        XWikiDocument document = this.xwiki.getDocument(reference, this.context);
        document.setTitle(title);
        document.setAuthorReference(new DocumentReference(WIKI_NAME, "XWiki", author));
        document.setVersion(version);
        document.setDate(DATE);
        // A dirty document gets its version incremented and its date reset when saved: clear the dirty flags so that
        // the version and date set above are the ones saved.
        document.setContentDirty(false);
        document.setMetaDataDirty(false);
        this.xwiki.saveDocument(document, this.context);
        return reference;
    }

    private List<Query> mockQueryExecution(DocumentReference... results) throws Exception
    {
        SolrIndexScriptService solrScriptService = mock();
        this.componentManager.registerComponent(ScriptService.class, "solr", solrScriptService);
        SolrDocumentList solrResults = new SolrDocumentList();
        for (DocumentReference result : results) {
            SolrDocument solrResult = new SolrDocument();
            solrResult.setField("id", result.toString());
            solrResult.setField("type", "DOCUMENT");
            solrResult.setField("title_", this.xwiki.getDocument(result, this.context).getTitle());
            solrResults.add(solrResult);
            when(solrScriptService.resolveDocument(same(solrResult))).thenReturn(result);
            when(solrScriptService.resolve(same(solrResult))).thenReturn(result);
        }
        solrResults.setNumFound(results.length);
        return mockQueryExecution(solrResults);
    }

    private List<Query> mockQueryExecution() throws Exception
    {
        return mockQueryExecution(new SolrDocumentList());
    }

    private List<Query> mockQueryExecution(SolrDocumentList results) throws Exception
    {
        List<Query> executedQueries = new ArrayList<>();
        QueryExecutor queryExecutor = mock();
        QueryResponse queryResponse = mock();
        when(queryResponse.getResults()).thenReturn(results);
        when(queryExecutor.execute(any())).then(invocation -> {
            executedQueries.add(invocation.getArgument(0));
            return List.of(queryResponse);
        });

        QueryManagerScriptService queryManagerScriptService = mock();
        when(queryManagerScriptService.createQuery(anyString(), eq("solr"))).then(
            invocation -> new ScriptQuery(new DefaultQuery(invocation.getArgument(0), "solr", queryExecutor),
                this.componentManager));
        when(queryManagerScriptService.get("solr"))
            .thenReturn(this.componentManager.getInstance(ScriptService.class, "query.solr"));
        this.componentManager.registerComponent(ScriptService.class, "query", queryManagerScriptService);
        this.componentManager.registerMockComponent(QueryFilter.class, "searchExclusions/solr");

        return executedQueries;
    }

    private String getRSSFeed() throws Exception
    {
        this.request.put("media", "rss");
        this.context.setAction("get");

        XWikiDocument solrSearchDocument = loadPage(SOLR_SEARCH_REFERENCE);
        this.context.setDoc(solrSearchDocument);

        // Get directly the writer to check the RSS feed.
        StringWriter out = new StringWriter();
        PrintWriter writer = new PrintWriter(out);
        this.response = new XWikiServletResponseStub() {
            private String contentType;

            @Override
            public PrintWriter getWriter()
            {
                return writer;
            }

            @Override
            public void setContentType(String type)
            {
                this.contentType = type;
            }

            @Override
            public String getContentType()
            {
                return this.contentType;
            }
        };
        this.context.setResponse(this.response);

        String rssFeed = solrSearchDocument.displayDocument(Syntax.PLAIN_1_0, this.context);
        assertTrue(StringUtils.isAllBlank(rssFeed));

        return out.toString();
    }
}
