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

package org.xwiki.livedata.test.po;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.Select;

/**
 * Represents the advanced panel for filtering columns.
 *
 * @version $Id$
 * @since 16.3.0RC1
 */
public class FiltersPanelElement extends AbstractLiveDataAdvancedPanelElement
{
    /**
     * Default constructor.
     * @param liveData the livedata of the panel.
     * @param container the container of the panel.
     */
    public FiltersPanelElement(LiveDataElement liveData, WebElement container)
    {
        super(liveData, container);
    }

    /**
     * Remove all filters.
     */
    public void clearAllFilters()
    {
        this.clickOnMouseOverLinks(By.className("filter-group-title"), By.className("delete-filter-group"));
        this.liveData.waitUntilReady();
    }

    /**
     * Changes the operator of a filter constraint, keeping its value, and waits for the Live Data to be refreshed.
     *
     * @param propertyName the name of the filtered property, as displayed in the panel, for example
     *     {@code Last Author}
     * @param constraintIndex the 0-based index of the constraint among the constraints of the property; the
     *     constraint set from the column filter is {@code 0}
     * @param operatorName the name of the operator, as displayed in the panel, for example {@code Starts with}
     * @throws IllegalArgumentException if the panel has no filter for the given property
     * @since 18.10.1
     * @since 18.4.10
     * @since 17.10.16
     */
    public void setOperator(String propertyName, int constraintIndex, String operatorName)
    {
        WebElement filterGroup = getDriver()
            .findElementsWithoutWaiting(this.container, By.className("livedata-filter-group")).stream()
            .filter(group -> propertyName
                .equals(getDriver().findElementWithoutWaiting(group, By.className("property-name")).getText()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No filter found for property: " + propertyName));
        WebElement operatorSelect =
            getDriver().findElementsWithoutWaiting(filterGroup, By.className("operator-select")).get(constraintIndex);
        new Select(operatorSelect).selectByVisibleText(operatorName);
        this.liveData.waitUntilReady();
    }
}
