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
package org.xwiki.search.test.po;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.RegExUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.test.ui.po.ViewPage;

/**
 * Page object for the Solr search page.
 *
 * @since 14.10.20
 * @since 15.10RC1
 * @since 15.5.4
 * @version $Id$
 */
public class SolrSearchPage extends ViewPage
{
    private static final String ROWS_PARAM = "rows=";

    private static final String SPACE_FACET_DROPDOWN_ID = "space_facet-dropdown";

    private static final String SEARCH_INPUT_ID = "search-page-bar-input";

    private static final By SEARCH_UI = By.cssSelector("div.search-ui");

    private static final By SEARCH_RESULTS = By.cssSelector("div.search-results > div.search-result");

    /**
     * The class that bootstrap collapse sets on an element while it is expanding or collapsing.
     */
    private static final String COLLAPSING_CLASS = "collapsing";

    /**
     * The class that bootstrap collapse sets on an expanded element.
     */
    private static final String EXPANDED_CLASS = "in";

    /**
     * The facet value links, leaving out the links of the selected location breadcrumb that the location facet
     * displays above its values.
     */
    private static final By FACET_VALUE_LINKS =
        By.xpath(".//a[contains(@class, 'itemName')][not(ancestor::*[contains(@class, 'selectedLocation')])]");

    @FindBy(id = SEARCH_INPUT_ID)
    private WebElement searchInput;

    @FindBy(xpath = "//div[@class = 'search-ui']//button[@type = 'submit']")
    private WebElement searchButton;

    @FindBy(xpath = "//div[@class = 'search-ui']//button[@aria-controls = 'space_facet-dropdown']")
    private WebElement spaceFacetDropdownButton;

    @FindBy(id = SPACE_FACET_DROPDOWN_ID)
    private WebElement spaceFacetDropdownContent;

    /**
     * Opens the Solr search page.
     *
     * @return the Solr search page
     */
    public static SolrSearchPage gotoPage()
    {
        getUtil().gotoPage("Main", "SolrSearch", "view");
        return new SolrSearchPage();
    }

    /**
     * Waits for the Solr search page to be loaded, after an action that opens it, such as submitting the quick search
     * form from another page.
     *
     * @return the loaded Solr search page
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 17.10.16
     */
    public static SolrSearchPage waitForPage()
    {
        getUtil().getDriver().waitUntilElementIsVisible(By.id(SEARCH_INPUT_ID));
        return new SolrSearchPage();
    }

    /**
     * Searches for the given terms.
     *
     * @param terms the terms to search for
     * @return the (reloaded) Solr search page
     */
    public SolrSearchPage search(String terms)
    {
        // Wait for the search UI of the current results to be replaced, so that the results read next are those of
        // the given terms.
        WebElement searchUI = getDriver().findElement(SEARCH_UI);
        this.searchInput.clear();
        this.searchInput.sendKeys(terms);
        this.searchButton.click();
        getDriver().waitUntilCondition(ExpectedConditions.stalenessOf(searchUI));
        getDriver().waitUntilElementIsVisible(SEARCH_UI);
        return new SolrSearchPage();
    }

    /**
     * Toggles the space facet.
     *
     * @since 17.10.3
     * @since 18.1.0RC1
     * @deprecated use {@link #getFacetValues(String)} or {@link #toggleFacetValue(String, String)} with the
     *     {@code Location} facet, which expand the facet when needed
     */
    @Deprecated(since = "17.10.16,18.10.1,19.0.0RC1")
    public void toggleSpaceFacet()
    {
        this.spaceFacetDropdownButton.click();

        // The facet uses bootstrap collapse to expand/collapse.
        // Wait for the animation to complete by waiting for the "collapsing" class to be removed.
        getDriver().waitUntilCondition(driver -> !hasClass(this.spaceFacetDropdownContent, COLLAPSING_CLASS));
    }

    /**
     * @return the content of the space facet
     *
     * @since 17.10.3
     * @since 18.1.0RC1
     * @deprecated use {@link #getFacetValues(String)} with the {@code Location} facet
     */
    @Deprecated(since = "17.10.16,18.10.1,19.0.0RC1")
    public String getSpaceFacetContent()
    {
        return this.spaceFacetDropdownContent.getText();
    }

    /**
     * Gets the values of a facet, in the order they are listed, with the number of search results matching each. The
     * facet is expanded first if it is collapsed. For the {@code Location} facet the values are the locations one
     * level below the selected location (the top level locations when none is selected); the selected location
     * itself is not part of them.
     *
     * @param facetName the name of the facet as displayed, for example {@code Location}, {@code Creator} or
     *     {@code Last modification date}
     * @return the label of each facet value (for example a page title, a user name or {@code Today}) mapped to its
     *     number of matching results; empty when the facet has no values
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 17.10.16
     */
    public Map<String, Integer> getFacetValues(String facetName)
    {
        Map<String, Integer> facetValues = new LinkedHashMap<>();
        for (WebElement valueLink : getFacetValueLinks(facetName)) {
            WebElement count = valueLink.findElement(By.xpath("following-sibling::div[@class = 'itemCount']"));
            facetValues.put(valueLink.getText().trim(), Integer.parseInt(count.getText().trim()));
        }
        return facetValues;
    }

    /**
     * Gets the values that are currently selected in a facet. The facet is expanded first if it is collapsed.
     *
     * @param facetName the name of the facet as displayed, for example {@code Creator}
     * @return the labels of the selected values of the facet, in the order they are listed; empty when none is
     *     selected. The {@code Location} facet never lists its selected location as a selected value: it shows the
     *     locations below it instead.
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 17.10.16
     */
    public List<String> getSelectedFacetValues(String facetName)
    {
        return getFacetValueLinks(facetName).stream()
            // The check box added before each facet value reflects whether the value is selected.
            .filter(valueLink -> valueLink.findElement(By.xpath("preceding-sibling::input[@type = 'checkbox']"))
                .isSelected())
            .map(valueLink -> valueLink.getText().trim())
            .toList();
    }

    /**
     * Selects a facet value, or unselects it if it is already selected, and waits for the search results to be
     * updated, which happens without reloading the page. The facet is expanded first if it is collapsed. Selecting a
     * {@code Location} value drills down into that location: the facet then lists the locations below it.
     *
     * @param facetName the name of the facet as displayed, for example {@code Location}
     * @param valueLabel the label of the value as displayed, for example a page title for the {@code Location} facet,
     *     a user name for the {@code Creator} facet or {@code Today} for a date facet
     * @return this page, with the updated search results and facets
     * @throws IllegalArgumentException if the facet doesn't list a value with the given label
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 17.10.16
     */
    public SolrSearchPage toggleFacetValue(String facetName, String valueLabel)
    {
        WebElement valueLink = getFacetValueLinks(facetName).stream()
            .filter(link -> valueLabel.equals(link.getText().trim()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "No value [%s] in the facet [%s]".formatted(valueLabel, facetName)));
        clickAndWaitForSearchUpdate(valueLink);
        return this;
    }

    /**
     * Clicks the "Reset all" facets action, which unselects the values of all the facets, and waits for the search
     * results to be updated.
     *
     * @return this page, with the updated search results and facets
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 17.10.16
     */
    public SolrSearchPage resetFacets()
    {
        clickAndWaitForSearchUpdate(getDriver().findElement(By.cssSelector("a.search-facets-action-reset")));
        return this;
    }

    private List<WebElement> getFacetValueLinks(String facetName)
    {
        WebElement facetBody = expandFacet(facetName);
        return getDriver().findElementsWithoutWaiting(facetBody, FACET_VALUE_LINKS);
    }

    private WebElement expandFacet(String facetName)
    {
        WebElement facet = getDriver().findElement(By.xpath("//div[contains(@class, 'search-facet') and @data-name]"
            + "[div[@class = 'search-facet-header']/label[normalize-space(.) = '" + facetName + "']]"));
        WebElement facetBody = facet.findElement(By.className("search-facet-body"));
        if (!hasClass(facetBody, EXPANDED_CLASS)) {
            facet.findElement(By.className("facet-toggle")).click();
            // The facet uses bootstrap collapse: wait for the expand animation to complete.
            getDriver().waitUntilCondition(
                driver -> hasClass(facetBody, EXPANDED_CLASS) && !hasClass(facetBody, COLLAPSING_CLASS));
        }
        return facetBody;
    }

    private static boolean hasClass(WebElement element, String className)
    {
        return Arrays.asList(StringUtils.split(element.getAttribute("class"))).contains(className);
    }

    private void clickAndWaitForSearchUpdate(WebElement element)
    {
        // The search UI is replaced by the one returned by an AJAX request, without reloading the page.
        WebElement searchUI = getDriver().findElement(SEARCH_UI);
        element.click();
        getDriver().waitUntilCondition(ExpectedConditions.stalenessOf(searchUI));
        getDriver().waitUntilElementIsVisible(SEARCH_UI);
    }

    /**
     * @return the search results that are displayed on the current page
     */
    public List<SolrSearchResult> getSearchResults()
    {
        // The results are part of the loaded page, so there is nothing to wait for, and when there are none, waiting
        // for them would only waste the whole timeout.
        return getDriver().findElementsWithoutWaiting(SEARCH_RESULTS).stream()
            .map(SolrSearchResult::new)
            .toList();
    }

    /**
     * Sets the number of results to display per page by directly modifying the URL.
     *
     * @param resultsPerPage the number of results to display per page
     * @param wait if true, waits for the page to reload after setting the results per page
     * @return the reloaded page, or the current page if wait is false
     * @since 17.7.0RC1
     * @since 17.4.4
     * @since 16.10.11
     */
    public SolrSearchPage setResultsPerPage(int resultsPerPage, boolean wait)
    {
        String currentUrl = getDriver().getCurrentUrl();
        // Setting the number of results per page isn't supported in the UI, so we modify the URL directly.
        // The results per page parameter is called "rows" in Solr.
        String url;
        if (Strings.CS.contains(currentUrl, ROWS_PARAM)) {
            url = RegExUtils.replaceAll(currentUrl, "rows=\\d+", ROWS_PARAM + resultsPerPage);
        } else {
            url = currentUrl + (StringUtils.contains(currentUrl, '?') ? "&" : "?") + ROWS_PARAM + resultsPerPage;
        }

        getUtil().gotoPage(url);

        // Construct a new page to wait for the page to load.
        if (wait) {
            return new SolrSearchPage();
        } else {
            // Return the current page without waiting.
            return this;
        }
    }
}
