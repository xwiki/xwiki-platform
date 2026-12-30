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
package org.xwiki.panels.test.po;

import java.util.List;

import org.openqa.selenium.By;
import org.openqa.selenium.StaleElementReferenceException;
import org.xwiki.test.ui.po.BaseElement;

/**
 * Represents the Recently Visited panel, which lists the pages the current user has recently viewed.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class RecentlyVisitedPanel extends BaseElement
{
    private static final By VISITED_PAGE_LINKS =
        By.cssSelector(".panel.PanelsRecentlyVisited .xwikipanelcontents a");

    /**
     * @return the titles of the pages listed in the panel, most recently visited first; an empty list when the panel
     *     is not displayed, which is the case when there is no page to list
     */
    public List<String> getVisitedPageTitles()
    {
        return getDriver().findElementsWithoutWaiting(VISITED_PAGE_LINKS).stream()
            .map(link -> link.getText().trim()).toList();
    }

    /**
     * Waits until the panel lists the page with the given title, e.g. after an action that reloads the current page.
     *
     * @param pageTitle the title of the page expected in the panel
     * @return this panel
     */
    public RecentlyVisitedPanel waitUntilPageIsListed(String pageTitle)
    {
        getDriver().waitUntilCondition(driver -> {
            try {
                return getVisitedPageTitles().contains(pageTitle);
            } catch (StaleElementReferenceException e) {
                // The page is being reloaded.
                return false;
            }
        });
        return this;
    }
}
