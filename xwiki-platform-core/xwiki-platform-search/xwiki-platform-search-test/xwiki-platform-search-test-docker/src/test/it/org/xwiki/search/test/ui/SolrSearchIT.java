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
package org.xwiki.search.test.ui;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.administration.test.po.AdministrationPage;
import org.xwiki.administration.test.po.LocalizationAdministrationSectionPage;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.repository.test.SolrTestUtils;
import org.xwiki.search.test.po.QuickSearchElement;
import org.xwiki.search.test.po.QuickSearchResult;
import org.xwiki.search.test.po.SearchAdministrationPage;
import org.xwiki.search.test.po.SolrSearchPage;
import org.xwiki.search.test.po.SolrSearchResult;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.SuggestInputElement.SuggestionElement;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesRegex;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests Solr search features.
 *
 * @version $Id$
 */
@UITest(properties = {
    // Exclude the Groovy script below from the PR checker.
    "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*Test\\.Execute\\..*",
    // The date facets of the Solr search page compute their date intervals with the JodaTime plugin. Without it every
    // date matches every interval.
    "xwikiCfgPlugins=com.xpn.xwiki.plugin.jodatime.JodaTimePlugin"
}, extraJARs = {
    // Solr initialization isn't reliable when it's not part of the WAR.
    "org.xwiki.platform:xwiki-platform-search-solr-query",
    // Plugins cannot be installed as extensions, they need to be part of the WAR.
    "org.xwiki.platform:xwiki-platform-jodatime"
})
class SolrSearchIT
{
    private static final Pattern EXPECTED_ERROR_CODE =
        Pattern.compile(".*HTTP\\s(ERROR|Status)\\s400.*", Pattern.DOTALL);
    private static final String EXPECTED_ERROR =
        "Invalid parameter value 2000 for %s: Must be a positive integer and less than or equal to 1000";

    private static final String NB_PARAMETER = "nb";

    private static final String GET_ACTION = "get";

    private static final String FACETED_SEARCH_USER = "FacetedSearchUser";

    private static final String FACETED_SEARCH_USER_PASSWORD = "FacetedSearchPassword";

    private static final String LOCATION_FACET = "Location";

    private static final String CREATOR_FACET = "Creator";

    private static final String DATE_FACET = "Last modification date";

    @Test
    @Order(1)
    void verifySpaceFaucetEscaping(TestUtils setup) throws Exception
    {
        setup.loginAsSuperAdmin();

        String testDocumentLocation = "{{/html}}";
        setup.createPage(testDocumentLocation, "WebHome", "Test Document", testDocumentLocation);

        new SolrTestUtils(setup).waitEmptyQueue();

        SolrSearchPage searchPage = SolrSearchPage.gotoPage();
        searchPage = searchPage.search("\"Test Document\"");
        searchPage.toggleSpaceFacet();
        assertEquals(testDocumentLocation + "\n1", searchPage.getSpaceFacetContent());
    }

    @ParameterizedTest
    @ValueSource(strings = { "de_DE", "fr_FR", "fr_BE" })
    @Order(2)
    void verifySearchInLocale(String locale, TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        AdministrationPage adminPage = AdministrationPage.gotoPage();
        LocalizationAdministrationSectionPage sectionPage = adminPage.clickLocalizationSection();
        sectionPage.setDefaultLanguage(locale);
        sectionPage.clickSave();

        try {
            String testContent = "Unique%sContent".formatted(locale);
            setup.deletePage(testReference);
            setup.createPage(testReference, testContent, locale);

            new SolrTestUtils(setup).waitEmptyQueue();

            SolrSearchPage searchPage = SolrSearchPage.gotoPage();
            searchPage = searchPage.search(testContent);
            List<SolrSearchResult> searchResults = searchPage.getSearchResults();
            assertEquals(1, searchResults.size());
            SolrSearchResult searchResult = searchResults.get(0);
            assertEquals(locale, searchResult.getTitle());
            Map<String, List<String>> highlights = searchResult.getHighlights();
            assertTrue(highlights.values().stream().flatMap(List::stream).anyMatch(testContent::equals),
                "The snippets [%s] don't contain the expected content [%s]".formatted(
                    highlights.entrySet()
                        .stream()
                        .map(entry -> "%s: %s".formatted(entry.getKey(), String.join(", ", entry.getValue())))
                        .collect(Collectors.joining("\n")),
                    testContent));
        } finally {
            // Reset the locale to be English.
            adminPage = AdministrationPage.gotoPage();
            sectionPage = adminPage.clickLocalizationSection();
            sectionPage.setDefaultLanguage("en");
            sectionPage.clickSave();
        }
    }

    @Test
    @Order(3)
    void searchLimit(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        setup.rest().savePage(testReference, "TestSearchLimit", "Test Search Limit Page");

        // Create 20 pages.
        for (int i = 0; i < 20; i++) {
            DocumentReference pageReference = new DocumentReference("Page" + i, testReference.getLastSpaceReference());
            setup.rest().savePage(pageReference, "Content of Page " + i, "Title " + i);
        }

        new SolrTestUtils(setup).waitEmptyQueue();

        SolrSearchPage searchPage = SolrSearchPage.gotoPage();
        searchPage = searchPage.search("Content of Page");
        assertEquals(10, searchPage.getSearchResults().size(), "The search should return only 10 results by default.");

        searchPage = searchPage.setResultsPerPage(20, true);
        assertEquals(20, searchPage.getSearchResults().size(),
            "The search should return 20 results when the results per page is set to 20.");

        searchPage.setResultsPerPage(2000, false);
        String pageSource = setup.getDriver().getPageSource();
        String formattedExpectedError = EXPECTED_ERROR.formatted("rows");
        // Depending on the servlet engine the error might be in the title or in the page body.
        assertThat(pageSource, matchesRegex(EXPECTED_ERROR_CODE));
        assertThat(pageSource, containsString(formattedExpectedError));
    }

    @Test
    @Order(4)
    void suggestService(TestUtils setup, TestConfiguration testConfiguration, TestReference testReference)
        throws Exception
    {
        setup.loginAsSuperAdmin();

        String testDocumentTitle = "SuggestServiceTestTitle";
        setup.rest().savePage(testReference, "Hello World!", testDocumentTitle);

        new SolrTestUtils(setup).waitEmptyQueue();

        Map<String, String> parameters = new HashMap<>();
        parameters.put("outputSyntax", "plain");
        parameters.put("query", "__INPUT__");
        parameters.put("input", testDocumentTitle);

        DocumentReference suggestSolrService = new DocumentReference("xwiki", "XWiki", "SuggestSolrService");
        setup.gotoPage(suggestSolrService, GET_ACTION, parameters);

        String pageSource = setup.getDriver().getPageSource();
        assertThat(pageSource, containsString(testDocumentTitle));

        parameters.put(NB_PARAMETER, "2000");
        setup.gotoPage(suggestSolrService, GET_ACTION, parameters);

        pageSource = setup.getDriver().getPageSource();
        String formattedExpectedError = EXPECTED_ERROR.formatted(NB_PARAMETER);
        // Depending on the servlet engine the error might be in the title or in the page body.
        assertThat(pageSource, matchesRegex(EXPECTED_ERROR_CODE));
        assertThat(pageSource, containsString(formattedExpectedError));
    }

    /**
     * Verifies the "Delete from index", "Add to index" and "Reindex" administration actions. The three actions are
     * tested together in a single flow (delete, then add to index, then reindex) so that the test restores the index
     * state for the other tests running on the same instance.
     */
    @Test
    @Order(5)
    void verifyIndexingActionsFromAdministration(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        String matchedWord = "antidisestablishmentarianism";
        String pageTitle = "Delete Reindex Test";
        DocumentReference pageReference = new DocumentReference("WebHome",
            new SpaceReference("DeleteReindex", testReference.getLastSpaceReference()));
        setup.rest().savePage(pageReference, matchedWord, pageTitle);

        SolrTestUtils solrUtils = new SolrTestUtils(setup);
        solrUtils.waitEmptyQueue();

        // The page is initially indexed and thus found by the search.
        SolrSearchPage searchPage = SolrSearchPage.gotoPage().search(matchedWord);
        assertThat("The page should be found before deleting it from the index.",
            searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(), hasItem(pageTitle));

        // Delete the entire farm from the index (Administer Wiki > Search > Search > Delete from index > Entire farm).
        SearchAdministrationPage adminPage = SearchAdministrationPage.gotoPage();
        adminPage.getIndexingActionField().selectByValue("delete");
        adminPage.getIndexingWikiField().selectByValue("");
        adminPage.submitIndexingAction();
        assertThat(adminPage.getActionResultMessage(), containsString("Delete successfully triggered"));

        solrUtils.waitEmptyQueue();
        // Once the deletion is done the queue size displayed in the administration section is 0.
        assertEquals(0, SearchAdministrationPage.gotoPage().getQueueSize());

        // The page is no longer found by the search.
        searchPage = SolrSearchPage.gotoPage().search(matchedWord);
        assertTrue(searchPage.getSearchResults().isEmpty(),
            "The page should not be found after deleting it from the index.");

        // Add the entire farm to the index (Administer Wiki > Search > Search > Add to index > Entire farm).
        adminPage = SearchAdministrationPage.gotoPage();
        adminPage.getIndexingActionField().selectByValue("index");
        adminPage.getIndexingWikiField().selectByValue("");
        adminPage.submitIndexingAction();
        assertThat(adminPage.getActionResultMessage(), containsString("Index successfully triggered"));

        solrUtils.waitEmptyQueue();

        // The page is found again after adding it back to the index.
        searchPage = SolrSearchPage.gotoPage().search(matchedWord);
        assertThat("The page should be found again after adding it to the index.",
            searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(), hasItem(pageTitle));

        // Reindex the entire farm (Administer Wiki > Search > Search > Reindex > Entire farm).
        adminPage = SearchAdministrationPage.gotoPage();
        adminPage.getIndexingActionField().selectByValue("reindex");
        adminPage.getIndexingWikiField().selectByValue("");
        adminPage.submitIndexingAction();
        assertThat(adminPage.getActionResultMessage(), containsString("Reindex successfully triggered"));

        solrUtils.waitEmptyQueue();

        // The page is found again after reindexing.
        searchPage = SolrSearchPage.gotoPage().search(matchedWord);
        assertThat("The page should be found again after reindexing.",
            searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(), hasItem(pageTitle));
    }

    @Test
    @Order(6)
    void searchExclusions(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        // Create some pages to appear in search results.
        String matchedWord = "supercalifragilisticexpialidocious";
        setup.rest().savePage(new DocumentReference("One", testReference.getLastSpaceReference()), matchedWord, "One");
        setup.rest().savePage(new DocumentReference("Two", testReference.getLastSpaceReference()), matchedWord, "Two");
        DocumentReference threeReference =
            new DocumentReference("WebHome", new SpaceReference("Three", testReference.getLastSpaceReference()));
        setup.rest().savePage(threeReference, matchedWord, "Three");
        DocumentReference threeChildReference = new DocumentReference("Child", threeReference.getLastSpaceReference());
        setup.rest().savePage(threeChildReference, matchedWord, "Child of Three");
        DocumentReference fourReference =
            new DocumentReference("WebHome", new SpaceReference("Four", testReference.getLastSpaceReference()));
        setup.rest().savePage(fourReference, matchedWord, "Four");
        DocumentReference fourChildReference = new DocumentReference("Child", fourReference.getLastSpaceReference());
        setup.rest().savePage(fourChildReference, matchedWord, "Child of Four");

        // Wait for the created pages to be indexed.
        new SolrTestUtils(setup).waitEmptyQueue();

        // Reset search exclusions.
        SearchAdministrationPage searchAdminPage = SearchAdministrationPage.gotoPage();
        searchAdminPage.getSearchExclusionsField().clearSelectedSuggestions().hideSuggestions();
        searchAdminPage.clickSave();

        // Check the search results without search exclusions.
        SolrSearchPage searchPage = SolrSearchPage.gotoPage();
        searchPage = searchPage.search(matchedWord);
        assertThat("All matched pages should appear in the search results before configuring search exclusions.",
            searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder("One", "Two", "Three", "Child of Three", "Four", "Child of Four"));

        // Configure search exclusions.
        searchAdminPage = SearchAdministrationPage.gotoPage();
        searchAdminPage.getSearchExclusionsField().sendKeys("Two").selectByVisibleText("Two")
            .clear().sendKeys("Three").selectByVisibleText("Three").hideSuggestions();
        searchAdminPage.clickSave();

        // Check the search results after configuring search exclusions.
        searchPage = SolrSearchPage.gotoPage();
        searchPage = searchPage.search(matchedWord);
        // Children of excluded pages should also be excluded.
        assertThat(searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder("One", "Four", "Child of Four"));

        // Refine the search exclusions.
        searchAdminPage = SearchAdministrationPage.gotoPage();
        searchAdminPage.getSearchExclusionsField().getSelectedSuggestions().stream()
            .filter(suggestion -> suggestion.getLabel().equals("Two")).forEach(SuggestionElement::delete);
        searchAdminPage.getSearchExclusionsField().hideSuggestions();
        searchAdminPage.clickSave();

        // Check again the search results.
        searchPage = SolrSearchPage.gotoPage();
        searchPage = searchPage.search(matchedWord);
        assertThat(searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder("One", "Two", "Four", "Child of Four"));
    }

    /**
     * Searches the title, the content and the attachment names of a nested page and of a terminal page, and verifies
     * that the searched words are highlighted, both on the Solr search page and in the quick search.
     */
    @Test
    @Order(7)
    void highlightSearchedWords(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        String titleWord = "Zephyrine";
        String contentWord = "quixotically";
        String attachmentWord = "xylophonist";
        DocumentReference nestedPageReference =
            new DocumentReference("WebHome", new SpaceReference("Nested", testReference.getLastSpaceReference()));
        DocumentReference terminalPageReference =
            new DocumentReference("Terminal", testReference.getLastSpaceReference());
        setup.rest().savePage(nestedPageReference, "Some content written " + contentWord + ".",
            titleWord + " Nested");
        setup.rest().savePage(terminalPageReference, "Other content written " + contentWord + ".",
            titleWord + " Terminal");
        setup.attachFile(nestedPageReference, attachmentWord + "-nested.txt",
            new ByteArrayInputStream("nested".getBytes(StandardCharsets.UTF_8)), false);
        setup.attachFile(terminalPageReference, attachmentWord + "-terminal.txt",
            new ByteArrayInputStream("terminal".getBytes(StandardCharsets.UTF_8)), false);

        new SolrTestUtils(setup).waitEmptyQueue();

        // Search the title on the Solr search page.
        SolrSearchPage searchPage = SolrSearchPage.gotoPage().search(titleWord);
        List<SolrSearchResult> searchResults = searchPage.getSearchResults();
        assertThat(searchResults.stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder(titleWord + " Nested", titleWord + " Terminal"));
        for (SolrSearchResult searchResult : searchResults) {
            assertEquals(List.of(titleWord), searchResult.getHighlightedWords().get("Title"));
        }

        // Search the content on the Solr search page.
        searchPage = searchPage.search(contentWord);
        searchResults = searchPage.getSearchResults();
        assertThat(searchResults.stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder(titleWord + " Nested", titleWord + " Terminal"));
        for (SolrSearchResult searchResult : searchResults) {
            assertEquals(List.of(contentWord), searchResult.getHighlightedWords().get("Document content"));
        }

        // Search the attachment names on the Solr search page: the pages holding the attachments are found.
        searchPage = searchPage.search(attachmentWord);
        searchResults = searchPage.getSearchResults();
        assertThat(searchResults.stream().map(SolrSearchResult::getTitle).toList(),
            containsInAnyOrder(titleWord + " Nested", titleWord + " Terminal"));
        for (SolrSearchResult searchResult : searchResults) {
            assertEquals(List.of(attachmentWord), searchResult.getHighlightedWords().get("Attachment name"));
        }

        // Search the title and the attachment names in the quick search, from one of the pages.
        setup.gotoPage(nestedPageReference);
        QuickSearchElement quickSearch = new QuickSearchElement();
        quickSearch.search(titleWord);
        List<QuickSearchResult> quickSearchResults = quickSearch.getResults("Page titles");
        assertThat(quickSearchResults.stream().map(QuickSearchResult::getTitle).toList(),
            containsInAnyOrder(titleWord + " Nested", titleWord + " Terminal"));
        assertThat(quickSearchResults.stream().map(QuickSearchResult::getHighlights).toList(),
            everyItem(equalTo(List.of(titleWord))));

        setup.gotoPage(terminalPageReference);
        quickSearch = new QuickSearchElement();
        quickSearch.search(attachmentWord);
        quickSearchResults = quickSearch.getResults("Attachment names");
        assertThat(quickSearchResults.stream().map(QuickSearchResult::getTitle).toList(),
            containsInAnyOrder(attachmentWord + "-nested.txt", attachmentWord + "-terminal.txt"));
        assertThat(quickSearchResults.stream().map(QuickSearchResult::getHighlights).toList(),
            everyItem(equalTo(List.of(attachmentWord))));
    }

    /**
     * Verifies that the search suggest service ignores the parameters that it doesn't support.
     */
    @Test
    @Order(8)
    void suggestServiceParameters(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        String matchedWord = "pomegranate";
        SpaceReference space = testReference.getLastSpaceReference();
        setup.rest().savePage(new DocumentReference("Apple", space), matchedWord, "Apple");
        setup.rest().savePage(new DocumentReference("Banana", space), matchedWord + " " + matchedWord, "Banana");

        new SolrTestUtils(setup).waitEmptyQueue();

        String query = String.join("\n", "fq=type:DOCUMENT", "qf=doccontent");
        String results = getSuggestResults(setup, query, matchedWord);
        assertThat(results, containsString("Apple"));
        assertThat(results, containsString("Banana"));
        assertThat(results, containsString("score"));

        // Boost queries change the scores, unless they use unsupported query syntax.
        assertNotEquals(results, getSuggestResults(setup, query + "\nbq=name:Apple^100", matchedWord));
        assertEquals(results, getSuggestResults(setup, query + "\nbq=_val_:\"100\"", matchedWord));

        // Special query syntax in the input is matched as plain text.
        String specialSyntaxResults = getSuggestResults(setup, query, "{!" + matchedWord);
        assertThat(specialSyntaxResults, containsString("Apple"));
        assertThat(specialSyntaxResults, containsString("Banana"));
    }

    /**
     * Searches from the quick search field of the page header and filters the search results with the Location, the
     * Creator and the Last modification date facets, as a simple user and as an administrator. Automates the
     * <a href="https://test.xwiki.org/xwiki/bin/view/Search%20Tests/Faceted%20Search">Faceted Search</a> manual test.
     */
    @Test
    @Order(9)
    void facetedSearch(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();
        setup.createUser(FACETED_SEARCH_USER, FACETED_SEARCH_USER_PASSWORD, null);
        // Creates the Admin user (member of XWikiAdminGroup, which gets the admin right) and logs in as Admin.
        setup.createAdminUser();

        // Pages matching the same word, in two locations, created by two different users: the simple user creates a
        // page in each location and the administrator creates a second page in the first location.
        String matchedWord = "flibbertigibbet";
        SpaceReference alphaSpace = new SpaceReference("Alpha", testReference.getLastSpaceReference());
        SpaceReference betaSpace = new SpaceReference("Beta", testReference.getLastSpaceReference());
        setup.rest().savePage(new DocumentReference("AdminPage", alphaSpace), matchedWord, "Admin Page");
        setup.login(FACETED_SEARCH_USER, FACETED_SEARCH_USER_PASSWORD);
        setup.rest().savePage(new DocumentReference("WebHome", alphaSpace), matchedWord, "Alpha Page");
        DocumentReference betaPage = new DocumentReference("WebHome", betaSpace);
        setup.rest().savePage(betaPage, matchedWord, "Beta Page");

        // Move the last modification date of "Beta Page" more than 30 days back, so that the date facet has a page to
        // filter out. The date is kept by the save only if the document isn't marked as modified, hence the reset of
        // the dirty flags and the comment and minor edit flag passed unchanged.
        setup.loginAsSuperAdmin();
        setup.executeWiki("""
            {{groovy}}
            def document = xcontext.context.wiki.getDocument(services.model.resolveDocument('%s'), xcontext.context)
                .clone()
            def date = new Date(System.currentTimeMillis() - 40L * 24 * 60 * 60 * 1000)
            document.setDate(date)
            document.setContentUpdateDate(date)
            document.setMetaDataDirty(false)
            document.setContentDirty(false)
            xcontext.context.wiki.saveDocument(document, document.comment, document.minorEdit, false, xcontext.context)
            {{/groovy}}
            """.formatted(betaPage), Syntax.XWIKI_2_1);

        new SolrTestUtils(setup).waitEmptyQueue();

        // The manual test is run both as a simple user and as an administrator.
        setup.login(FACETED_SEARCH_USER, FACETED_SEARCH_USER_PASSWORD);
        searchWithFacets(setup, testReference, matchedWord);
        setup.loginAsAdmin();
        searchWithFacets(setup, testReference, matchedWord);
    }

    private void searchWithFacets(TestUtils setup, TestReference testReference, String matchedWord)
    {
        // Step 1: Enter some text in the top right corner field and press Enter.
        setup.gotoPage("Main", "WebHome");
        SolrSearchPage searchPage = new QuickSearchElement().submit(matchedWord);
        assertThat(getResultTitles(searchPage), containsInAnyOrder("Alpha Page", "Admin Page", "Beta Page"));

        // Step 2: Select some facets like location, creator and date.
        // Location: drill down to the space holding the test pages, then select one of the two locations. The
        // locations above the test pages hold all of them, so selecting them keeps all the results.
        for (EntityReference space : testReference.getLastSpaceReference().getReversedReferenceChain()) {
            if (space.getType() == EntityType.SPACE) {
                assertEquals(Map.of(space.getName(), 3), searchPage.getFacetValues(LOCATION_FACET));
                searchPage.toggleFacetValue(LOCATION_FACET, space.getName());
                assertThat(getResultTitles(searchPage), containsInAnyOrder("Alpha Page", "Admin Page", "Beta Page"));
            }
        }
        assertEquals(Map.of("Alpha Page", 2, "Beta Page", 1), searchPage.getFacetValues(LOCATION_FACET));
        searchPage.toggleFacetValue(LOCATION_FACET, "Alpha Page");
        assertThat("Only the pages in the selected location should be listed.", getResultTitles(searchPage),
            containsInAnyOrder("Alpha Page", "Admin Page"));

        // Resetting the facets lists all the results again.
        searchPage.resetFacets();
        assertThat(getResultTitles(searchPage), containsInAnyOrder("Alpha Page", "Admin Page", "Beta Page"));

        // Creator.
        assertEquals(Map.of(FACETED_SEARCH_USER, 2, "Admin", 1), searchPage.getFacetValues(CREATOR_FACET));
        searchPage.toggleFacetValue(CREATOR_FACET, FACETED_SEARCH_USER);
        assertEquals(List.of(FACETED_SEARCH_USER), searchPage.getSelectedFacetValues(CREATOR_FACET));
        assertThat("Only the pages created by the selected user should be listed.", getResultTitles(searchPage),
            containsInAnyOrder("Alpha Page", "Beta Page"));

        // Date, combined with the creator: of the pages of the selected creator, "Alpha Page" was modified today and
        // "Beta Page" more than 30 days ago.
        assertEquals(Map.of("Today", 1, "Last 7 days", 1, "Last 30 days", 1, "Older than 30 days", 1),
            searchPage.getFacetValues(DATE_FACET));
        searchPage.toggleFacetValue(DATE_FACET, "Today");
        assertEquals(List.of("Today"), searchPage.getSelectedFacetValues(DATE_FACET));
        assertEquals(List.of("Alpha Page"), getResultTitles(searchPage),
            "Only the page matching both the selected creator and date should be listed.");

        // Unselecting the creator lists the pages of the other creator matching the selected date.
        searchPage.toggleFacetValue(CREATOR_FACET, FACETED_SEARCH_USER);
        assertEquals(List.of(), searchPage.getSelectedFacetValues(CREATOR_FACET));
        assertThat("Only the pages modified today should be listed.", getResultTitles(searchPage),
            containsInAnyOrder("Alpha Page", "Admin Page"));
    }

    private List<String> getResultTitles(SolrSearchPage searchPage)
    {
        return searchPage.getSearchResults().stream().map(SolrSearchResult::getTitle).toList();
    }

    private String getSuggestResults(TestUtils setup, String query, String input) throws Exception
    {
        return setup.getString("/bin/get/XWiki/SuggestSolrService", Map.of("outputSyntax", "plain", "media", "json",
            "query", encodeCurlyBraces(query), "input", encodeCurlyBraces(input)));
    }

    private String encodeCurlyBraces(String value)
    {
        // The URI builder used to build the request URL treats curly braces as template variables, so encode them.
        return value.replace("{", "%7B").replace("}", "%7D");
    }
}
