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
package org.xwiki.help.test.po;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.xwiki.test.ui.po.BaseElement;

/**
 * Represents the output of the Example macro in view mode: an Example tab showing the rendered content and a Source
 * tab showing the source of that content.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class ExampleMacroElement extends BaseElement
{
    private static final String EXAMPLE_TAB = "Example";

    private static final String SOURCE_TAB = "Source";

    private final WebElement container;

    /**
     * Looks for the first Example macro output in the page content.
     */
    public ExampleMacroElement()
    {
        this.container = getDriver().findElementWithoutWaiting(By.cssSelector("#xwikicontent .macroexample"));
    }

    /**
     * @return the label of the selected tab
     */
    public String getSelectedTab()
    {
        return this.container.findElement(By.cssSelector(".nav-tabs li.active a")).getText();
    }

    /**
     * @return the text displayed by the Example tab, i.e. the rendered content
     */
    public String getExampleText()
    {
        return getPane(EXAMPLE_TAB).getText();
    }

    /**
     * @return the text displayed by the Source tab, i.e. the source of the content
     */
    public String getSourceText()
    {
        return getPane(SOURCE_TAB).getText();
    }

    /**
     * @param text a text of the Example tab
     * @return {@code true} if the given text is displayed in bold in the Example tab
     */
    public boolean isExampleTextBold(String text)
    {
        return getPane(EXAMPLE_TAB).findElements(By.tagName("strong")).stream()
            .anyMatch(strong -> text.equals(strong.getText()));
    }

    /**
     * @return {@code true} if the content of the Example tab is displayed, {@code false} if it is hidden
     */
    public boolean isExampleDisplayed()
    {
        return getPane(EXAMPLE_TAB).isDisplayed();
    }

    /**
     * @return {@code true} if the content of the Source tab is displayed, {@code false} if it is hidden
     */
    public boolean isSourceDisplayed()
    {
        return getPane(SOURCE_TAB).isDisplayed();
    }

    /**
     * Selects the Example tab and waits until its content is displayed.
     *
     * @return this page object
     */
    public ExampleMacroElement clickExampleTab()
    {
        return clickTab(EXAMPLE_TAB);
    }

    /**
     * Selects the Source tab and waits until its content is displayed.
     *
     * @return this page object
     */
    public ExampleMacroElement clickSourceTab()
    {
        return clickTab(SOURCE_TAB);
    }

    private ExampleMacroElement clickTab(String label)
    {
        getTab(label).click();
        WebElement pane = getPane(label);
        getDriver().waitUntilCondition(driver -> pane.isDisplayed());
        return this;
    }

    private WebElement getTab(String label)
    {
        return this.container.findElement(By.xpath(".//ul[contains(@class, 'nav-tabs')]//a[. = '" + label + "']"));
    }

    private WebElement getPane(String label)
    {
        String paneId = getTab(label).getDomAttribute("aria-controls");
        return this.container.findElement(By.id(paneId));
    }
}
