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
package org.xwiki.blocknote.test.ui;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.xwiki.blocknote.test.po.BlockNoteInplaceEditPage;
import org.xwiki.blocknote.test.po.BlockNoteRichTextArea;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Verify that the colors picked in the editor are the ones displayed in view mode, and the other way around.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 */
class ColorIT extends AbstractBlockNoteIT
{
    private static final String BACKGROUND_COLOR = "background-color";

    private static final String DATA_BACKGROUND_COLOR = "data-background-color";

    private static final String BROWN = "brown";

    private static final By VIEWED_COLORED_ELEMENT = By.cssSelector("#xwikicontent [style*='background-color']");

    @Test
    @Order(1)
    void pickedColorIsDisplayedInViewMode(TestUtils setup, TestReference testReference)
    {
        setup.deletePage(testReference);
        setup.createPage(testReference, "colored", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteRichTextArea textArea = page.getContentEditor().getRichTextArea();
        textArea.hoverBlock(0).pickColor("background", BROWN);
        setup.getDriver().waitUntilCondition(
            driver -> BROWN.equals(textArea.getBlock(0).getDomAttribute(DATA_BACKGROUND_COLOR)));
        String editedColor = toRGB(setup, textArea.getBlock(0).getCssValue(BACKGROUND_COLOR));

        page.save();
        ViewPage viewPage = setup.gotoPage(testReference);
        assertEquals(editedColor,
            toRGB(setup, setup.getDriver().findElement(VIEWED_COLORED_ELEMENT).getCssValue(BACKGROUND_COLOR)));

        // The palette color is saved as the CSS color that the editor displayed, not as the CSS brown keyword.
        String source = viewPage.editWiki().getContent();
        assertThat(source, startsWith("(% style=\"background-color:"));
        assertThat(source, not(startsWith("(% style=\"background-color:brown")));

        // The saved color is selected again when editing.
        setup.gotoPage(testReference);
        page = new BlockNoteInplaceEditPage().editInplace();
        assertEquals(BROWN,
            page.getContentEditor().getRichTextArea().getBlock(0).getDomAttribute(DATA_BACKGROUND_COLOR));
    }

    @Test
    @Order(2)
    void cssColorNamedLikePaletteColorIsNotDisplayedAsPaletteColor(TestUtils setup, TestReference testReference)
    {
        setup.deletePage(testReference);
        setup.createPage(testReference, "(% style=\"background-color:brown\" %)\ncolored", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        assertNotEquals(BROWN,
            page.getContentEditor().getRichTextArea().getBlock(0).getDomAttribute(DATA_BACKGROUND_COLOR));
    }

    /**
     * The editor and view mode report their colors in different formats (e.g. oklch() and rgb()), so the browser
     * converts them to the red, green and blue channels.
     */
    private String toRGB(TestUtils setup, String color)
    {
        return (String) setup.getDriver().executeScript("const context = document.createElement('canvas')"
            + ".getContext('2d'); context.fillStyle = arguments[0]; context.fillRect(0, 0, 1, 1);"
            + "return Array.from(context.getImageData(0, 0, 1, 1).data.slice(0, 3)).join(',');", color);
    }
}
