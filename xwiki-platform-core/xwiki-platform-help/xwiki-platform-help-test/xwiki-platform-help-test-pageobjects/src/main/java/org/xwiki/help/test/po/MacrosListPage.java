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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.xwiki.test.ui.po.ViewPage;

/**
 * Represents the {@code XWiki.XWikiSyntaxMacrosList} page, which lists all the macros available in the wiki.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class MacrosListPage extends ViewPage
{
    private static final int ID_COLUMN = 0;

    private static final int NAME_COLUMN = 1;

    private static final int VISIBILITY_COLUMN = 4;

    private static final By CELL = By.tagName("td");

    @FindBy(css = "#xwikicontent table")
    private WebElement macrosTable;

    /**
     * Opens the macros list page.
     *
     * @return the page object for the macros list page
     */
    public static MacrosListPage gotoPage()
    {
        getUtil().gotoPage("XWiki", "XWikiSyntaxMacrosList");
        return new MacrosListPage();
    }

    /**
     * @return the names of the listed macros, indexed by macro id, in the order they are displayed
     */
    public Map<String, String> getMacroNames()
    {
        return getColumnValues(NAME_COLUMN);
    }

    /**
     * @return the visibility of the listed macros, indexed by macro id, in the order they are displayed
     */
    public Map<String, String> getMacroVisibilities()
    {
        return getColumnValues(VISIBILITY_COLUMN);
    }

    /**
     * @param macroId the id of a listed macro
     * @return the URL the macro id links to, which is the page defining the macro for wiki macros, or {@code null}
     *     when the macro id is not a link (which is the case for the macros not defined in a wiki page) or when the
     *     macro is not listed
     */
    public String getMacroIdLink(String macroId)
    {
        for (WebElement row : getMacroRows()) {
            WebElement idCell = row.findElements(CELL).get(ID_COLUMN);
            if (idCell.getText().trim().equals(macroId)) {
                List<WebElement> links = idCell.findElements(By.tagName("a"));
                return links.isEmpty() ? null : links.get(0).getAttribute("href");
            }
        }
        return null;
    }

    private Map<String, String> getColumnValues(int column)
    {
        Map<String, String> values = new LinkedHashMap<>();
        for (WebElement row : getMacroRows()) {
            List<WebElement> cells = row.findElements(CELL);
            values.put(cells.get(ID_COLUMN).getText().trim(), cells.get(column).getText().trim());
        }
        return values;
    }

    private List<WebElement> getMacroRows()
    {
        // The header row has only th cells.
        return this.macrosTable.findElements(By.xpath(".//tr[td]"));
    }
}
