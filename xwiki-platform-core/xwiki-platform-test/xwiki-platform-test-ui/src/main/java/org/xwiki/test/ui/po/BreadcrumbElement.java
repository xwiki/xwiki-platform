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
package org.xwiki.test.ui.po;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;

/**
 * Represents the page breadcrumb.
 *
 * @version $Id$
 * @since 7.2M3
 */
public class BreadcrumbElement extends BaseElement
{
    private WebElement container;

    public BreadcrumbElement(WebElement container)
    {
        this.container = container;
    }

    /**
     * @return the element that holds the breadcrumb items, e.g. to take a screenshot of the breadcrumb
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public WebElement getContainer()
    {
        return this.container;
    }

    public List<String> getPath()
    {
        // Look for direct children because each path element may toggle a breadcrumb tree which has nested list items.
        List<WebElement> pathElements =
            getDriver().findElementsWithoutWaiting(this.container, By.cssSelector(":scope > li"));
        List<String> path = new ArrayList<>();
        for (WebElement pathElement : pathElements) {
            List<WebElement> links = getDriver().findElementsWithoutWaiting(pathElement, By.cssSelector(":scope > a"));
            // If the path element has a link then we include only its label (because the path element may contains also
            // text that is "visible" only to screen readers, e.g. from the button that toggles the breadcrumb tree).
            // Even if "sr-only" text is not displayed it is still included in the output of getText() because it's not
            // really hidden (check its CSS).
            if (links.isEmpty()) {
                path.add(pathElement.getText());
            } else {
                path.add(links.get(0).getText());
            }
        }
        return path;
    }

    public String getPathAsString()
    {
        return StringUtils.join(getPath(), '/');
    }

    public void clickPathElement(String linkText)
    {
        this.container.findElement(By.linkText(linkText)).click();
    }

    public boolean hasPathElement(String text, boolean isCurrent, boolean withLink)
    {
        List<WebElement> result;
        if (isCurrent) {
            result = getDriver().findElementsWithoutWaiting(this.container,
                By.xpath("li[contains(@class, 'active')]/a[. = '" + text + "']"));
        } else {
            if (withLink) {
                result = getDriver().findElementsWithoutWaiting(this.container, By.xpath("//a[. = '" + text + "']"));
            } else {
                // if the user has not the right to see the parent, there is no link to the parent, only a <li> with the
                // name of the document
                result = getDriver().findElementsWithoutWaiting(this.container, By.xpath("//li[. = '" + text + "']"));
            }
        }
        return !result.isEmpty();
    }

    public void expand()
    {
        // Remember the id of the container so that we can retrieve it when it will be removed and re-inserted.
        final String containerId = this.container.getAttribute("id");

        clickPathElement("…");

        // Expanding the breadcrumb remove the current container and replace it by an updated one (with the full
        // hierarchy inside). So we wait until the container is re-inserted without any "ellipsis" item.
        getDriver().waitUntilElementDisappears(By.cssSelector("#" + containerId + " .ellipsis"));

        // Update the internal reference
        this.container = getDriver().findElement(By.id(containerId));
    }

    public boolean canBeExpanded()
    {
        return hasPathElement("…", false, true);
    }
}
