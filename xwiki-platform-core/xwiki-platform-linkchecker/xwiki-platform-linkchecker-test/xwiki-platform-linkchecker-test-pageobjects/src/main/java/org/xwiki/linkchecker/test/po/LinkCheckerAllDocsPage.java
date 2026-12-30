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
package org.xwiki.linkchecker.test.po;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.xwiki.index.test.po.AllDocsPage;
import org.xwiki.test.ui.po.LiveTableElement;

/**
 * Represents the actions possible on the AllDocs Page when the LinkChecker feature is enabled (it contributes a new
 * tab to the AllDocs page).
 *
 * @version $Id$
 * @since 3.5M1
 */
public class LinkCheckerAllDocsPage extends AllDocsPage
{
    /**
     * Go to the AllDocs page.
     *
     * @return the page object for the AllDocs page
     */
    public static LinkCheckerAllDocsPage gotoPage()
    {
        getUtil().gotoPage("Main", "AllDocs");
        return new LinkCheckerAllDocsPage();
    }

    /**
     * Opens the tab listing the external links checked by the LinkChecker.
     *
     * @return the live table listing the checked links, once it's ready
     */
    public LiveTableElement clickLinkCheckerTab()
    {
        WebElement linkCheckerTab = getDriver().findElement(By.xpath("//li[@id='xwikiexternalLinks']/a"));
        linkCheckerTab.click();

        LiveTableElement lt = new LiveTableElement("links");
        lt.waitUntilReady();

        return lt;
    }

    /**
     * Opens the tab listing the external links checked by the LinkChecker and returns the state of each link listed
     * for the given page. Since the LinkChecker checks the links asynchronously, the tab is reopened until it lists
     * all the expected links for that page.
     *
     * @param page the page containing the links, as displayed in the "Page" column (e.g. {@code xwiki:Space.Page})
     * @param expectedLinks the links that the tab must list for the page before the states are returned
     * @return the state (the HTTP response code, or 0 when the server couldn't be reached) of each link listed for
     *         the page, keyed by link, in the order of the displayed rows
     * @since 19.0.0RC1
     */
    public Map<String, String> getLinkStates(String page, String... expectedLinks)
    {
        Map<String, String> linkStates = new LinkedHashMap<>();
        getDriver().waitUntilCondition(driver -> {
            LiveTableElement livetable = clickLinkCheckerTab();
            List<String> links = livetable.getColumnValues("Link");
            List<String> pages = livetable.getColumnValues("Page");
            List<String> states = livetable.getColumnValues("State");
            linkStates.clear();
            for (int i = 0; i < Math.min(links.size(), Math.min(pages.size(), states.size())); i++) {
                if (page.equals(pages.get(i))) {
                    linkStates.put(links.get(i), states.get(i));
                }
            }
            return linkStates.keySet().containsAll(List.of(expectedLinks));
        });
        return linkStates;
    }
}
