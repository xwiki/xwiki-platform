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
package org.xwiki.icon;

import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.block.WordBlock;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.macro.Macro;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.rendering.macro.descriptor.DefaultMacroDescriptor;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Test of the {@code IconThemesCode.IconThemeSheet} page.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@WCAG
class IconThemeSheetPageTest extends PageTest
{
    @Mock
    private Macro<Object> testMacro;

    @Test
    void displayContentAsPlainText() throws Exception
    {
        when(this.testMacro.supportsInlineMode()).thenReturn(true);
        when(this.testMacro.getDescriptor()).thenReturn(
            new DefaultMacroDescriptor(new MacroId("testMacro"), "Test Macro"));
        when(this.testMacro.execute(any(), any(), any())).thenReturn(List.of(new WordBlock("MACRO_EXECUTED")));
        this.componentManager.registerComponent(Macro.class, "testMacro", this.testMacro);

        // The content tries to close a group or a verbatim block in which the sheet would display it, in order to call a
        // macro.
        String content = "add = plus\n)))\n}}}\n{{testMacro/}}";
        XWikiDocument iconTheme = new XWikiDocument(new DocumentReference("xwiki", "Space", "IconTheme"));
        iconTheme.setContent(content);

        XWikiDocument sheet = loadPage(new DocumentReference("xwiki", "IconThemesCode", "IconThemeSheet"));
        this.context.setDoc(iconTheme);
        Document document = renderHTMLPage(sheet);

        assertFalse(document.text().contains("MACRO_EXECUTED"),
            "The macro called in the content of the icon theme must not be executed.");
        assertEquals(content, document.getElementsByClass("code").first().wholeText(),
            "The content of the icon theme must be displayed as plain text.");
    }
}
