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
package org.xwiki.rest.test;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.httpclient.methods.GetMethod;
import org.apache.commons.httpclient.util.URIUtil;
import org.apache.commons.io.input.ReaderInputStream;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rest.Relations;
import org.xwiki.rest.model.jaxb.Attachment;
import org.xwiki.rest.model.jaxb.Attachments;
import org.xwiki.rest.model.jaxb.Link;
import org.xwiki.rest.model.jaxb.PageSummary;
import org.xwiki.rest.model.jaxb.Pages;
import org.xwiki.rest.model.jaxb.SearchResult;
import org.xwiki.rest.model.jaxb.SearchResults;
import org.xwiki.rest.model.jaxb.Wiki;
import org.xwiki.rest.model.jaxb.Wikis;
import org.xwiki.rest.resources.wikis.WikiAttachmentsResource;
import org.xwiki.rest.resources.wikis.WikiChildrenResource;
import org.xwiki.rest.resources.wikis.WikiPagesResource;
import org.xwiki.rest.resources.wikis.WikiSearchQueryResource;
import org.xwiki.rest.resources.wikis.WikiSearchResource;
import org.xwiki.rest.resources.wikis.WikisResource;
import org.xwiki.rest.resources.wikis.WikisSearchQueryResource;
import org.xwiki.rest.test.framework.AbstractHttpIT;
import org.xwiki.test.ui.TestUtils;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WikisResourceIT extends AbstractHttpIT
{
    private static final int MAX_REPORTED_INVERSIONS = 10;

    private String wikiName;

    private List<String> spaces;

    private String pageName;

    private String fullName;

    private DocumentReference reference;

    @Before
    @Override
    public void setUp() throws Exception
    {
        super.setUp();

        this.wikiName = getWiki();
        this.spaces = Arrays.asList(getTestClassName());
        this.pageName = getTestMethodName();
        this.fullName = getTestClassName() + '.' + getTestMethodName();

        this.reference = new DocumentReference(this.wikiName, this.spaces, this.pageName);
    }

    private SearchResults search(int expectedSize, String query)
    {
        try {
            GetMethod getMethod = executeGet(URIUtil.encodeQuery(query));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            SearchResults searchResults =
                (SearchResults) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            int resultSize = searchResults.getSearchResults().size();
            if (resultSize == expectedSize) {
                return searchResults;
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }

        return null;
    }

    @Override
    @Test
    public void testRepresentation() throws Exception
    {
        GetMethod getMethod = executeGet(getFullUri(WikisResource.class));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        Wikis wikis = (Wikis) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
        Assert.assertTrue(getHttpMethodInfo(getMethod), wikis.getWikis().size() > 0);

        for (Wiki wiki : wikis.getWikis()) {
            Link link = getFirstLinkByRelation(wiki, Relations.SPACES);
            Assert.assertNotNull(link);

            link = getFirstLinkByRelation(wiki, Relations.CLASSES);
            Assert.assertNotNull(link);

            link = getFirstLinkByRelation(wiki, Relations.MODIFICATIONS);
            Assert.assertNotNull(link);

            link = getFirstLinkByRelation(wiki, Relations.SEARCH);
            Assert.assertNotNull(link);

            link = getFirstLinkByRelation(wiki, Relations.QUERY);
            Assert.assertNotNull(link);

            checkLinks(wiki);
        }
    }

    @Test
    public void testSearchWikisNameDatabase() throws Exception
    {
        testSearchWikisName("database");
    }

    @Test
    public void testSearchWikisNameSolr() throws Exception
    {
        testSearchWikisName("solr");
    }

    // This method should be turned into a parameterized test when migrating to JUnit 5.
    private void testSearchWikisName(String sourceHint) throws Exception
    {
        setSearchSource(sourceHint);

        try {
            this.testUtils.rest().delete(reference);
            this.testUtils.rest().savePage(reference, "Name Content", "Name Title " + this.pageName);
            List<String> nonTerminalSpaces = List.of(this.spaces.get(0), this.pageName);
            DocumentReference nonTerminalReference = new DocumentReference(this.wikiName, nonTerminalSpaces, "WebHome");
            this.testUtils.rest().delete(nonTerminalReference);

            this.solrUtils.waitEmptyQueue();

            GetMethod getMethod = executeGet(
                String.format("%s?scope=name&q=" + this.pageName, buildURI(WikiSearchResource.class, getWiki())));
            SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            // Ensure that the terminal page is found by its name.
            int resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);
            Assert.assertEquals(this.fullName, searchResults.getSearchResults().get(0).getPageFullName());

            // Create a non-terminal page with the same "name" but this time as last space.
            String nonTerminalFullName = String.join(".", nonTerminalSpaces) + "." + "WebHome";
            this.testUtils.rest().savePage(nonTerminalReference, "content2" + this.pageName, "title2" + this.pageName);

            this.solrUtils.waitEmptyQueue();

            getMethod = executeGet(
                String.format("%s?scope=name&q=" + this.pageName, buildURI(WikiSearchResource.class, getWiki())));
            searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            // Ensure that searching by name finds both terminal and non-terminal page.
            resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(2, resultSize);
            List<String> foundPages = searchResults.getSearchResults().stream()
                .map(SearchResult::getPageFullName)
                .collect(Collectors.toList());
            assertTrue(foundPages.contains(this.fullName));
            assertTrue(foundPages.contains(nonTerminalFullName));

            // Ensure that searching by space finds both pages in Solr but none in the database (stricter filtering).
            getMethod =
                executeGet(String.format("%s?scope=name&q=" + this.spaces.get(0),
                    buildURI(WikiSearchResource.class, getWiki())));
            searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            foundPages = searchResults.getSearchResults().stream()
                .map(SearchResult::getPageFullName)
                .toList();

            if ("solr".equals(sourceHint)) {
                assertTrue(foundPages.contains(this.fullName));
                assertTrue(foundPages.contains(nonTerminalFullName));
            } else {
                Assert.assertEquals(List.of(), foundPages);
            }
        } finally {
            resetSearchSource(sourceHint);
        }
    }

    private void resetSearchSource(String sourceHint) throws Exception
    {
        Assert.assertEquals(sourceHint, this.testUtils.executeWikiPlain("""
            {{groovy}}
            System.clearProperty("xconf.xwikiproperties.rest.keywordSearchSource")
            {{/groovy}}
            """, Syntax.XWIKI_2_1).trim());
    }

    private void setSearchSource(String sourceHint) throws Exception
    {
        Assert.assertEquals("", this.testUtils.executeWikiPlain("""
            {{groovy}}
            System.setProperty("xconf.xwikiproperties.rest.keywordSearchSource", "%s")
            {{/groovy}}
            """.formatted(sourceHint), Syntax.XWIKI_2_1).trim());
    }

    @Test
    public void testSearchWikisContentNameTitleSpaceDatabase() throws Exception
    {
        testSearchWikisContentNameTitleSpace("database");
    }

    @Test
    public void testSearchWikisContentNameTitleSpaceSolr() throws Exception
    {
        testSearchWikisContentNameTitleSpace("solr");
    }

    private void testSearchWikisContentNameTitleSpace(String sourceHint) throws Exception
    {
        setSearchSource(sourceHint);

        try {
            // Create the document in a nested space to ensure that the space name is unique.
            List<String> nestedSpace = List.of(this.spaces.get(0), this.pageName);
            String nestedPageName = this.pageName + "PageName";
            DocumentReference nestedDocumentReference =
                new DocumentReference(this.wikiName, nestedSpace, nestedPageName);
            this.testUtils.rest().delete(nestedDocumentReference);
            this.testUtils.rest().savePage(nestedDocumentReference, "content" + this.pageName, "title" + this.pageName);

            this.solrUtils.waitEmptyQueue();

            GetMethod getMethod =
                executeGet(
                    String.format("%s?q=content" + this.pageName, buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            int resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);

            for (SearchResult searchResult : searchResults.getSearchResults()) {
                checkLinks(searchResult);
            }

            getMethod = executeGet(
                String.format("%s?q=" + nestedPageName + "&scope=name", buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);

            for (SearchResult searchResult : searchResults.getSearchResults()) {
                checkLinks(searchResult);
            }

            // Search in titles
            getMethod = executeGet(String.format("%s?q=title" + this.pageName + "&scope=title",
                buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);

            for (SearchResult searchResult : searchResults.getSearchResults()) {
                checkLinks(searchResult);
            }

            // Search for space names
            getMethod = executeGet(String.format("%s?q=" + this.pageName + "&scope=spaces",
                buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            List<String> searchResultNames = searchResults.getSearchResults()
                .stream()
                .map(SearchResult::getSpace)
                .toList();
            Assert.assertEquals(List.of(String.join(".", nestedSpace)), searchResultNames);

            for (SearchResult searchResult : searchResults.getSearchResults()) {
                checkLinks(searchResult);
            }
        } finally {
            resetSearchSource(sourceHint);
        }
    }

    @Test
    public void testObjectSearchNotAuthenticated() throws Exception
    {
        /* Check search for an object containing XWiki.Admin (i.e., the admin profile) */
        GetMethod getMethod =
            executeGet(String.format("%s?q=XWiki.Admin&scope=objects", buildURI(WikiSearchResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        int resultSize = searchResults.getSearchResults().size();
        Assert.assertTrue(String.format("Found %s results", resultSize), resultSize == 0);
    }

    @Test
    public void testObjectSearchAuthenticated() throws Exception
    {
        /* Check search for an object containing XWiki.Admin (i.e., the admin profile) */
        GetMethod getMethod = executeGet(
            String.format("%s?q=XWiki.XWikiGuest&scope=objects", buildURI(WikiSearchResource.class, getWiki())),
            TestUtils.SUPER_ADMIN_CREDENTIALS.getUserName(), TestUtils.SUPER_ADMIN_CREDENTIALS.getPassword());
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        /*
         * We get more results because previous tests have also created comments on behalf of XWiki.Admin. They will
         * appear in the results.
         */
        int resultSize = searchResults.getSearchResults().size();
        Assert.assertTrue(String.format("Found %s results", resultSize), resultSize >= 1);
    }

    @Test
    public void testPages() throws Exception
    {
        // Create a clean test page.
        this.testUtils.rest().delete(this.reference);
        this.testUtils.rest().savePage(this.reference);

        // Get all pages
        GetMethod getMethod = executeGet(String.format("%s", buildURI(WikiPagesResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        Pages pages = (Pages) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        Assert.assertTrue(pages.getPageSummaries().size() > 0);

        for (PageSummary pageSummary : pages.getPageSummaries()) {
            checkLinks(pageSummary);
        }

        // Get all pages having a document name that contains "WebHome" (for all spaces)
        getMethod = executeGet(String.format("%s?name=" + this.pageName, buildURI(WikiPagesResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        pages = (Pages) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        List<PageSummary> pageSummaries = pages.getPageSummaries();
        Assert.assertTrue(pageSummaries.size() == 1);
        PageSummary pageSummary = pageSummaries.get(0);
        Assert.assertEquals(this.fullName, pageSummary.getFullName());
        checkLinks(pageSummary);

        // Get all pages having a document name that contains "WebHome" and a space with an "s" in its name.
        getMethod = executeGet(String.format("%s?name=" + this.pageName + "&space=" + this.fullName.charAt(2),
            buildURI(WikiPagesResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        pages = (Pages) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        pageSummaries = pages.getPageSummaries();
        Assert.assertTrue(pageSummaries.size() == 1);
        pageSummary = pageSummaries.get(0);
        Assert.assertEquals(this.fullName, pageSummary.getFullName());
        checkLinks(pageSummary);
    }

    @Test
    public void testAttachments() throws Exception
    {
        this.testUtils.rest().delete(reference);
        this.testUtils.rest().attachFile(new AttachmentReference(getTestClassName() + ".txt", reference),
            new ReaderInputStream(new StringReader("attachment content"), StandardCharsets.UTF_8), true);

        // Verify there are attachments in the whole wiki
        GetMethod getMethod = executeGet(buildURI(WikiAttachmentsResource.class, getWiki()).toString());
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        Attachments attachments = (Attachments) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        Assert.assertTrue(attachments.getAttachments().size() > 0);

        for (Attachment attachment : attachments.getAttachments()) {
            checkLinks(attachment);
        }

        // Verify we can search for a specific attachment name in the whole wiki
        getMethod = executeGet(
            String.format("%s?name=" + getTestClassName(), buildURI(WikiAttachmentsResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        attachments = (Attachments) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        Assert.assertEquals(getAttachmentsInfo(attachments), 1, attachments.getAttachments().size());

        for (Attachment attachment : attachments.getAttachments()) {
            checkLinks(attachment);
        }

        // Verify we can search for all attachments in a given space (sandbox)
        // Also verify that a space can be looked up independtly of its case ("sandbox" will match the "Sandbox" space)
        getMethod = executeGet(
            String.format("%s?space=" + getTestClassName(), buildURI(WikiAttachmentsResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        attachments = (Attachments) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        Assert.assertEquals(getAttachmentsInfo(attachments), 1, attachments.getAttachments().size());

        for (Attachment attachment : attachments.getAttachments()) {
            checkLinks(attachment);
        }

        // Verify we can search for an attachment in a given space (sandbox)
        getMethod = executeGet(String.format("%s?name=" + getTestClassName() + "&space=" + getTestClassName(),
            buildURI(WikiAttachmentsResource.class, getWiki())));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        attachments = (Attachments) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        Assert.assertEquals(getAttachmentsInfo(attachments), 1, attachments.getAttachments().size());

        for (Attachment attachment : attachments.getAttachments()) {
            checkLinks(attachment);
        }
    }

    @Test
    public void testHQLQuerySearch() throws Exception
    {
        setAllowedQueryTypes("solr,hql");
        try {
            this.testUtils.rest().delete(this.reference);
            this.testUtils.rest().savePage(this.reference);

            GetMethod getMethod = executeGet(URIUtil
                .encodeQuery(String.format("%s?q=where doc.name='" + this.pageName + "' order by doc.space desc&type=hql",
                    buildURI(WikiSearchQueryResource.class, getWiki()))));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            int resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);
            Assert.assertEquals(this.fullName, searchResults.getSearchResults().get(0).getPageFullName());
        } finally {
            resetAllowedQueryTypes();
        }
    }

    @Test
    public void testHQLQuerySearchWithClassnameAuthenticated() throws Exception
    {
        setAllowedQueryTypes("solr,hql");
        try {
            GetMethod getMethod = executeGet(
                URIUtil.encodeQuery(String.format(
                    "%s?q=where doc.space='XWiki' and doc.name='XWikiPreferences'&type=hql&className=XWiki.XWikiGlobalRights",
                    buildURI(WikiSearchQueryResource.class, getWiki()))),
                TestUtils.SUPER_ADMIN_CREDENTIALS.getUserName(), TestUtils.SUPER_ADMIN_CREDENTIALS.getPassword());
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            int resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);
            assertNotNull(searchResults.getSearchResults().get(0).getObject());
        } finally {
            resetAllowedQueryTypes();
        }
    }

    @Test
    public void testHQLQuerySearchWithClassnameNotAuthenticated() throws Exception
    {
        setAllowedQueryTypes("solr,hql");
        try {
            GetMethod getMethod = executeGet(URIUtil.encodeQuery(String.format(
                "%s?q=where doc.space='XWiki' and doc.name='XWikiPreferences'&type=hql&className=XWiki.XWikiGlobalRights",
                buildURI(WikiSearchQueryResource.class, getWiki()))));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

            SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            int resultSize = searchResults.getSearchResults().size();
            Assert.assertEquals(1, resultSize);
            assertNull(searchResults.getSearchResults().get(0).getObject());
        } finally {
            resetAllowedQueryTypes();
        }
    }

    @Test
    public void testSolrSearch() throws Exception
    {
        this.testUtils.rest().delete(this.reference);
        this.testUtils.rest().savePage(this.reference);

        this.solrUtils.waitEmptyQueue();

        GetMethod getMethod = executeGet(URIUtil.encodeQuery(String.format("%s?q=\"" + this.pageName + "\"&type=solr",
            buildURI(WikiSearchQueryResource.class, getWiki()))));
        Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());

        SearchResults searchResults = (SearchResults) unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

        int resultSize = searchResults.getSearchResults().size();
        Assert.assertEquals(1, resultSize);
        Assert.assertEquals(this.fullName, searchResults.getSearchResults().get(0).getPageFullName());
    }

    @Test
    public void testGlobalSearch() throws Exception
    {
        this.testUtils.rest().delete(this.reference);
        this.testUtils.rest().savePage(this.reference);

        // Wait for the Solr queue to be empty
        this.solrUtils.waitEmptyQueue();

        String query = String.format("%s?q=\"%s\"", buildURI(WikisSearchQueryResource.class, getWiki()), this.pageName);
        // Even if the Solr queue appear to be empty we also make sure to wait for the number of results we expect, in
        // case there is some race condition on server side
        SearchResults searchResults = this.testUtils.getDriver().waitUntilCondition(d -> search(1, query));

        Assert.assertEquals(this.fullName, searchResults.getSearchResults().get(0).getPageFullName());
    }

    /**
     * Check that the pages are returned ordered by full name, which is what makes paginating them with
     * number/start stable.
     */
    @Test
    public void testPagesOrder() throws Exception
    {
        // Names whose order differs between a binary and a locale-aware collation, see also SolrIndexerIT#sortOrder:
        // XWiki requires a binary collation in all databases, also for consistency with Solr.
        List<String> suffixes = List.of("Abc", "aBc", "Bac", "bAc", "Äbc", "äBc");
        List<DocumentReference> references = suffixes.stream()
            .map(suffix -> new DocumentReference(this.wikiName, this.spaces, this.pageName + suffix))
            .toList();
        // The expected order is the binary order of the full names.
        List<String> createdOrdered = suffixes.stream().map(suffix -> this.fullName + suffix).sorted().toList();
        try {
            for (DocumentReference reference : references) {
                this.testUtils.rest().savePage(reference, "content", "title");
            }

            GetMethod getMethod =
                executeGet(String.format("%s?number=1000", buildURI(WikiPagesResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            Pages pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            List<String> fullNames = pages.getPageSummaries().stream().map(PageSummary::getFullName).toList();
            // The whole result must be ordered by full name, translations of the same document compare equal.
            Assert.assertEquals("The pages aren't ordered by full name.", "",
                describeInversions(fullNames, Comparator.naturalOrder()));
            // Check the pages created by this test explicitly, so that the assertion above cannot pass just because
            // no page exercised the ordering.
            Assert.assertEquals(createdOrdered,
                fullNames.stream().filter(createdOrdered::contains).distinct().toList());
        } finally {
            for (DocumentReference reference : references) {
                this.testUtils.rest().delete(reference);
            }
        }
    }

    /**
     * Check that the attachments are returned ordered by page and file name, which is what makes paginating them
     * with number/start stable.
     */
    @Test
    public void testAttachmentsOrder() throws Exception
    {
        this.testUtils.rest().delete(this.reference);

        // Names whose order differs between a binary and a locale-aware collation, see also SolrIndexerIT#sortOrder:
        // XWiki requires a binary collation in all databases, also for consistency with Solr.
        List<String> fileNames = Stream.of("Abc", "aBc", "Bac", "bAc", "Äbc", "äBc")
            .map(name -> getTestMethodName() + name + ".txt")
            .toList();
        // The expected order is the binary order of the file names, all attachments are on the same page.
        List<String> createdOrdered = fileNames.stream().sorted().toList();
        try {
            for (String fileName : fileNames) {
                this.testUtils.rest().attachFile(new AttachmentReference(fileName, this.reference),
                    new ByteArrayInputStream(fileName.getBytes(StandardCharsets.UTF_8)), true);
            }

            GetMethod getMethod =
                executeGet(String.format("%s?number=1000", buildURI(WikiAttachmentsResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            Attachments attachments = (Attachments) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());

            // The whole result must be ordered by page and then file name.
            List<List<String>> keys = attachments.getAttachments().stream()
                .map(attachment -> List.of(attachment.getPageId(), attachment.getName()))
                .toList();
            Comparator<List<String>> keyComparator =
                Comparator.<List<String>, String>comparing(key -> key.get(0)).thenComparing(key -> key.get(1));
            Assert.assertEquals("The attachments aren't ordered by page and file name.", "",
                describeInversions(keys, keyComparator));
            // Check the attachments created by this test explicitly, so that the assertion above cannot pass just
            // because no attachment exercised the ordering.
            Assert.assertEquals(createdOrdered, attachments.getAttachments().stream()
                .map(Attachment::getName)
                .filter(createdOrdered::contains)
                .toList());
        } finally {
            this.testUtils.rest().delete(this.reference);
        }
    }

    /**
     * @return a description of the pairs of consecutive items that are in the wrong order, so that a failure reports
     *     the actual problem and not the whole result, empty when the items are correctly ordered
     */
    private static <T> String describeInversions(List<T> items, Comparator<T> comparator)
    {
        List<String> inversions = IntStream.range(1, items.size())
            .filter(i -> comparator.compare(items.get(i - 1), items.get(i)) > 0)
            .mapToObj(i -> "[%d] %s > [%d] %s".formatted(i - 1, items.get(i - 1), i, items.get(i)))
            .toList();

        if (inversions.isEmpty()) {
            return "";
        }

        // Only report the first few pairs, an unordered result inverts a lot of them.
        return "%d of %d consecutive pairs are in the wrong order: %s".formatted(inversions.size(),
            Math.max(items.size() - 1, 0), inversions.stream().limit(MAX_REPORTED_INVERSIONS).toList());
    }

    @Test
    public void testAttachmentsNumberParameter() throws Exception
    {
        // Setup: Ensure at least 2 attachments exist
        this.testUtils.rest().delete(this.reference);

        try {
            this.testUtils.rest().attachFile(new AttachmentReference(getTestClassName() + "1.txt", this.reference),
                new ByteArrayInputStream("attachment content 1".getBytes(StandardCharsets.UTF_8)), true);
            this.testUtils.rest().attachFile(new AttachmentReference(getTestClassName() + "2.txt", this.reference),
                new ByteArrayInputStream("attachment content 2".getBytes(StandardCharsets.UTF_8)), true);

            // Test: number=-1 should return error
            GetMethod getMethod = executeGet(
                String.format("%s?number=-1", buildURI(WikiAttachmentsResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_MINUS_1, getMethod.getResponseBodyAsString());

            // Test: number=1001 should return error
            getMethod = executeGet(
                String.format("%s?number=1001", buildURI(WikiAttachmentsResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_1001, getMethod.getResponseBodyAsString());

            // Test: pagination with number=1
            getMethod = executeGet(
                String.format("%s?number=1", buildURI(WikiAttachmentsResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            Attachments attachments = (Attachments) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, attachments.getAttachments().size());

            String firstName = attachments.getAttachments().get(0).getName();

            // Test: pagination with number=1 and start=1
            getMethod = executeGet(
                String.format("%s?number=1&start=1", buildURI(WikiAttachmentsResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            attachments = (Attachments) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, attachments.getAttachments().size());
            // Check that we got a different attachment
            Assert.assertNotEquals(firstName, attachments.getAttachments().get(0).getName());
        } finally {
            // Clean up attachments
            this.testUtils.rest().delete(this.reference);
        }
    }

    @Test
    public void testPagesNumberParameter() throws Exception
    {
        // Setup: Ensure at least 2 pages exist
        DocumentReference ref1 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "1");
        DocumentReference ref2 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "2");
        try {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
            this.testUtils.rest().savePage(ref1, "content1", "title1");
            this.testUtils.rest().savePage(ref2, "content2", "title2");

            // Test: number=-1 should return error
            GetMethod getMethod = executeGet(
                String.format("%s?number=-1", buildURI(WikiPagesResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_MINUS_1, getMethod.getResponseBodyAsString());

            // Test: number=1001 should return error
            getMethod = executeGet(
                String.format("%s?number=1001", buildURI(WikiPagesResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_1001, getMethod.getResponseBodyAsString());

            // Test: pagination with number=1
            getMethod = executeGet(
                String.format("%s?number=1", buildURI(WikiPagesResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            Pages pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, pages.getPageSummaries().size());

            String firstName = pages.getPageSummaries().get(0).getName();

            // Test: pagination with number=1 and start=1
            getMethod = executeGet(
                String.format("%s?number=1&start=1", buildURI(WikiPagesResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, pages.getPageSummaries().size());
            // Check that we got a different page
            Assert.assertNotEquals(firstName, pages.getPageSummaries().get(0).getName());
        } finally {
            // Clean up pages
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
        }
    }

    @Test
    public void testWikiChildrenLimitParameter() throws Exception
    {
        // Setup: Ensure at least 2 top-level pages exist
        DocumentReference ref1 = new DocumentReference(this.wikiName, List.of("ChildSpace1"), "WebHome");
        DocumentReference ref2 = new DocumentReference(this.wikiName, List.of("ChildSpace2"), "WebHome");
        try {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
            this.testUtils.rest().savePage(ref1, "content1", "title1");
            this.testUtils.rest().savePage(ref2, "content2", "title2");

            // Test: limit=-1 should return error.
            GetMethod getMethod = executeGet("%s?limit=-1".formatted(buildURI(WikiChildrenResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_MINUS_1, getMethod.getResponseBodyAsString());

            // Test: limit=1001 should return error.
            getMethod = executeGet("%s?limit=1001".formatted(buildURI(WikiChildrenResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_1001, getMethod.getResponseBodyAsString());

            // Test: pagination with limit=1.
            getMethod = executeGet("%s?limit=1".formatted(buildURI(WikiChildrenResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            Pages pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, pages.getPageSummaries().size());
            Assert.assertEquals("ChildSpace1.WebHome", pages.getPageSummaries().get(0).getFullName());

            // Test: pagination with limit=1 and offset=1.
            getMethod = executeGet("%s?limit=1&offset=1".formatted(buildURI(WikiChildrenResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, pages.getPageSummaries().size());
            Assert.assertEquals("ChildSpace2.WebHome", pages.getPageSummaries().get(0).getFullName());

            // Test: the search text is matched against the page title, ignoring case.
            getMethod = executeGet("%s?search=TITLE2".formatted(buildURI(WikiChildrenResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            pages = (Pages) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, pages.getPageSummaries().size());
            Assert.assertEquals("ChildSpace2.WebHome", pages.getPageSummaries().get(0).getFullName());
        } finally {
            // Clean up pages
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
        }
    }

    @Test
    public void testWikiSearchNumberParameter() throws Exception
    {
        // Setup: Ensure at least 2 pages exist for search
        DocumentReference ref1 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "A");
        DocumentReference ref2 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "B");
        try {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
            this.testUtils.rest().savePage(ref1, "searchcontent", "searchtitleA");
            this.testUtils.rest().savePage(ref2, "searchcontent", "searchtitleB");

            this.solrUtils.waitEmptyQueue();

            // Test: number=-1 should return error
            GetMethod getMethod = executeGet(
                "%s?q=searchcontent&number=-1".formatted(buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_MINUS_1, getMethod.getResponseBodyAsString());

            // Test: number=1001 should return error
            getMethod = executeGet(
                "%s?q=searchcontent&number=1001".formatted(buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_1001, getMethod.getResponseBodyAsString());

            // Test: pagination with number=1
            getMethod = executeGet(
                "%s?q=searchcontent&number=1&scope=content".formatted(buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            SearchResults results = (SearchResults) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, results.getSearchResults().size());
            Assert.assertEquals(ref1.getName(), results.getSearchResults().get(0).getPageName());

            // Test: pagination with number=1 and start=1
            getMethod = executeGet(
                "%s?q=searchcontent&number=1&start=1&scope=content".formatted(
                    buildURI(WikiSearchResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            results = (SearchResults) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, results.getSearchResults().size());
            Assert.assertEquals(ref2.getName(), results.getSearchResults().get(0).getPageName());
        } finally {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
        }
    }

    @Test
    public void testWikiSearchQueryNumberParameter() throws Exception
    {
        // Setup: Ensure at least 2 pages exist for query search
        DocumentReference ref1 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "Q1");
        DocumentReference ref2 = new DocumentReference(this.wikiName, this.spaces, this.pageName + "Q2");
        try {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
            this.testUtils.rest().savePage(ref1, "querycontent", "querytitle1");
            this.testUtils.rest().savePage(ref2, "querycontent", "querytitle2");

            this.solrUtils.waitEmptyQueue();

            // Test: number=-1 should return error
            GetMethod getMethod = executeGet(
                "%s?q=querycontent1&number=-1".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_MINUS_1, getMethod.getResponseBodyAsString());

            // Test: number=1001 should return error
            getMethod = executeGet(
                "%s?q=querycontent1&number=1001".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
            Assert.assertEquals(400, getMethod.getStatusCode());
            Assert.assertEquals(INVALID_LIMIT_1001, getMethod.getResponseBodyAsString());

            // Test: pagination with number=1
            getMethod = executeGet(
                "%s?q=querycontent&number=1&type=solr".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            SearchResults results = (SearchResults) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, results.getSearchResults().size());
            Assert.assertEquals(ref1.getName(), results.getSearchResults().get(0).getPageName());

            // Test: pagination with number=1 and start=1
            getMethod = executeGet(
                "%s?q=querycontent&number=1&start=1&type=solr".formatted(buildURI(WikiSearchQueryResource.class,
                    getWiki())));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
            results = (SearchResults) this.unmarshaller.unmarshal(getMethod.getResponseBodyAsStream());
            Assert.assertEquals(1, results.getSearchResults().size());
            Assert.assertEquals(ref2.getName(), results.getSearchResults().get(0).getPageName());
        } finally {
            this.testUtils.rest().delete(ref1);
            this.testUtils.rest().delete(ref2);
        }
    }

    @Test
    public void testForbiddenQueryType() throws Exception
    {
        // By default, only "solr" is allowed; "hql" and "xwql" are forbidden.
        GetMethod getMethod = executeGet(
            "%s?q=somequery&type=hql".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
        Assert.assertEquals(400, getMethod.getStatusCode());
        Assert.assertEquals("Query type [hql] is not allowed. Allowed query types are: [solr].",
            getMethod.getResponseBodyAsString());

        getMethod = executeGet(
            "%s?q=somequery&type=xwql".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
        Assert.assertEquals(400, getMethod.getStatusCode());
        Assert.assertEquals("Query type [xwql] is not allowed. Allowed query types are: [solr].",
            getMethod.getResponseBodyAsString());

        // "solr" is allowed by default (no pages needed, just check the status is not 400).
        getMethod = executeGet(
            "%s?q=somequery&type=solr".formatted(buildURI(WikiSearchQueryResource.class, getWiki())));
        Assert.assertNotEquals(400, getMethod.getStatusCode());

        // After allowing "hql" via configuration, it should succeed.
        setAllowedQueryTypes("solr,hql");
        try {
            getMethod = executeGet(URIUtil.encodeQuery(
                "%s?q=where 1=0&type=hql".formatted(buildURI(WikiSearchQueryResource.class, getWiki()))));
            Assert.assertEquals(getHttpMethodInfo(getMethod), HttpStatus.SC_OK, getMethod.getStatusCode());
        } finally {
            resetAllowedQueryTypes();
        }
    }

    private void setAllowedQueryTypes(String allowedQueryTypes) throws Exception
    {
        Assert.assertEquals("", this.testUtils.executeWikiPlain("""
            {{groovy}}
            System.setProperty("xconf.xwikiproperties.rest.allowedQueryTypes", "%s")
            {{/groovy}}
            """.formatted(allowedQueryTypes), Syntax.XWIKI_2_1).trim());
    }

    private void resetAllowedQueryTypes() throws Exception
    {
        this.testUtils.executeWikiPlain("""
            {{groovy}}
            System.clearProperty("xconf.xwikiproperties.rest.allowedQueryTypes")
            {{/groovy}}
            """, Syntax.XWIKI_2_1);
    }
}
