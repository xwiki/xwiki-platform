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
package org.xwiki.help;

import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.internal.code.layout.PlainLayoutHandler;
import org.xwiki.rendering.internal.macro.code.CodeMacro;
import org.xwiki.rendering.internal.macro.code.source.DefaultCodeMacroSourceFactory;
import org.xwiki.rendering.internal.macro.code.source.ScriptCodeMacroSourceFactory;
import org.xwiki.rendering.internal.macro.script.source.ScriptMacroContentWikiSourceFactory;
import org.xwiki.rendering.internal.macro.source.MacroContentSourceReferenceConverter;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wikimacro.internal.WikiMacroFactoryComponentClass;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.xwiki.test.page.WikiMacroSetup.loadWikiMacro;

/**
 * Page test of the Example macro, defined in {@code Help.Code.ExampleMacro}.
 *
 * @version $Id$
 */
@XWikiSyntax21ComponentList
@HTML50ComponentList
@WikiMacroFactoryComponentClass
@ComponentList({
    CodeMacro.class,
    DefaultCodeMacroSourceFactory.class,
    ScriptCodeMacroSourceFactory.class,
    ScriptMacroContentWikiSourceFactory.class,
    MacroContentSourceReferenceConverter.class,
    PlainLayoutHandler.class
})
class ExampleMacroPageTest extends PageTest
{
    private static final DocumentReference MACRO_REFERENCE =
        new DocumentReference("xwiki", List.of("Help", "Code"), "ExampleMacro");

    private static final DocumentReference PAGE_REFERENCE = new DocumentReference("xwiki", "Space", "Page");

    @BeforeEach
    void setUp() throws Exception
    {
        loadWikiMacro(this, this.componentManager, MACRO_REFERENCE);
    }

    /**
     * Verify, at the rendering level, the Example and Source panes of the Example macro, whose insertion with the
     * editor and tab switch are tested by ExampleMacroIT.
     * <ol>
     * <li>Save a page whose content is the Example macro with some bold text.</li>
     * <li>Render the page and check that the Example pane is shown first, with the rendered content.</li>
     * <li>Check that the Source tab switches to the Source pane, which shows the raw content, escaped, in a code
     * box.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Insert%20Example%20Macro">Manual test: Insert
     *      Example Macro</a>
     */
    @Test
    void exampleAndSource() throws Exception
    {
        String content = "Some **example** code";
        Document document = renderPage("{{example}}\n" + content + "\n{{/example}}");

        // The Example pane is the one shown first, with the rendered content.
        Element examplePane = getPane(document, "Example");
        assertTrue(examplePane.hasClass("active"));
        assertEquals(content.replace("**", ""), examplePane.text());
        assertEquals("example", examplePane.selectFirst("strong").text());

        // The Source tab targets the Source pane, which shows the raw content, escaped, in a code box (the switch
        // itself is done by ExampleMacroIT).
        Element sourcePane = getPane(document, "Source");
        assertFalse(sourcePane.hasClass("active"));
        Element code = sourcePane.selectFirst(".box .code");
        assertNotNull(code);
        assertEquals(content, code.text());
        assertTrue(code.select("strong").isEmpty());
    }

    /**
     * Content starting with the end of a Code macro must not break the Source pane (regression of XWIKI-20510).
     */
    @Test
    void contentStartingWithEndingCodeMacro() throws Exception
    {
        Document document = renderPage("{{example}}{{/code}}{{/example}}");

        assertEquals("{{/code}}", getPane(document, "Source").selectFirst(".box .code").text());
    }

    private Document renderPage(String content) throws Exception
    {
        XWikiDocument page = this.xwiki.getDocument(PAGE_REFERENCE, this.context);
        page.setSyntax(Syntax.XWIKI_2_1);
        page.setContent(content);
        this.xwiki.saveDocument(page, this.context);
        return renderHTMLPage(page);
    }

    /**
     * @return the pane the tab with the given label switches to, after checking the tab is wired to it
     */
    private Element getPane(Document document, String tabLabel)
    {
        Elements tabs = document.select(".macroexample > ul.nav-tabs a[role=tab]");
        assertEquals(2, tabs.size());
        Element tab = tabs.stream().filter(link -> tabLabel.equals(link.text())).findFirst().orElseThrow();
        assertEquals("tab", tab.attr("data-toggle"));
        String paneId = tab.attr("href").substring(1);
        assertEquals(paneId, tab.attr("aria-controls"));
        Element pane = document.getElementById(paneId);
        assertNotNull(pane, "No pane for the " + tabLabel + " tab");
        assertEquals("tabpanel", pane.attr("role"));
        assertTrue(pane.parent().hasClass("tab-content"));
        // The tab is selected when its pane is shown.
        assertEquals(pane.hasClass("active"), tab.parent().hasClass("active"));
        return pane;
    }
}
