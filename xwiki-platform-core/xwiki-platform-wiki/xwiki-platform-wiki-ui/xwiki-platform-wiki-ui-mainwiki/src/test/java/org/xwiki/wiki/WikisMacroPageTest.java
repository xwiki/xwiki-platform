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
package org.xwiki.wiki;

import java.util.List;

import javax.script.ScriptContext;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.script.ModelScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wikimacro.internal.WikiMacroFactoryComponentClass;
import org.xwiki.script.ScriptContextManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.wiki.descriptor.WikiDescriptor;
import org.xwiki.wiki.script.WikiManagerScriptServiceComponentList;

import com.xpn.xwiki.doc.XWikiDocument;

import static javax.script.ScriptContext.GLOBAL_SCOPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.xwiki.test.page.WikiMacroSetup.loadWikiMacro;

/**
 * Page test of the {@code wikis} wiki macro ({@code WikiManager.WikisMacro}).
 *
 * @version $Id$
 */
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@XWikiSyntax21ComponentList
@HTML50ComponentList
@WikiMacroFactoryComponentClass
@WikiManagerScriptServiceComponentList
@ComponentList({
    ModelScriptService.class
})
class WikisMacroPageTest extends PageTest
{
    private static final DocumentReference PAGE_REFERENCE = new DocumentReference("xwiki", "Space", "Page");

    private ScriptContext scriptContext;

    @BeforeEach
    void setUp() throws Exception
    {
        loadWikiMacro(this, this.componentManager, new DocumentReference("xwiki", "WikiManager", "WikisMacro"));

        WikiDescriptor mainWiki = new WikiDescriptor("xwiki", "localhost");
        mainWiki.setPrettyName("Main Wiki");
        WikiDescriptor subWiki = new WikiDescriptor("subwiki", "subwiki");
        subWiki.setPrettyName("Sub Wiki");
        WikiDescriptor privateWiki = new WikiDescriptor("privatewiki", "privatewiki");
        privateWiki.setPrettyName("Private Wiki");
        when(this.oldcore.getWikiDescriptorManager().getAll()).thenReturn(List.of(mainWiki, subWiki, privateWiki));

        // The current user can view the main wiki and the subwiki, but not the private wiki.
        when(this.oldcore.getMockRightService().hasAccessLevel(eq("view"), any(), eq("xwiki:Main.WebHome"), any()))
            .thenReturn(true);
        when(this.oldcore.getMockRightService().hasAccessLevel(eq("view"), any(), eq("subwiki:Main.WebHome"),
            any())).thenReturn(true);

        // The URL factory used by page tests ignores the wiki, so simulate the URL of the subwiki home page.
        doReturn("/xwiki/wiki/subwiki/view/Main/").when(this.oldcore.getSpyXWiki())
            .getURL(new DocumentReference("subwiki", "Main", "WebHome"), "view", this.context);

        this.scriptContext = this.componentManager.<ScriptContextManager>getInstance(ScriptContextManager.class)
            .getCurrentScriptContext();
        // Variable normally set by xwikivars.vm: the current user is logged in.
        this.scriptContext.setAttribute("isGuest", false, GLOBAL_SCOPE);
    }

    /**
     * Verifies that the Wikis macro lists the main wiki and the other existing wikis the current user can view, for a
     * simple user (no create wiki right).
     * <ol>
     * <li>Define a main wiki, a subwiki and a private wiki, the current user being allowed to view only the first
     * two.</li>
     * <li>Log in as a simple user who has no right to create wikis.</li>
     * <li>Save a page whose content is the {@code {{wikis/}}} macro and render it.</li>
     * <li>Check that the main wiki and the subwiki are listed, each labelled with its pretty name and linking to its
     * home page, and that the private wiki is not listed.</li>
     * <li>Check that there is no wiki creation entry.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Insert%20Wikis%20Macro">Manual test: Insert Wikis
     *     Macro</a>
     */
    @Test
    void listViewableWikis() throws Exception
    {
        // Variables normally set by xwikivars.vm: a simple user has no right to create wikis.
        this.scriptContext.setAttribute("hasCreateWiki", false, GLOBAL_SCOPE);

        // Inserting the Wikis macro from Other Macros in CKEditor (covered for another macro by MacroIT) saves
        // {{wikis/}} in the page content, which is what this test renders.
        Document document = renderHTMLPage(createPageWithWikisMacro());

        // The main wiki and the subwiki are listed, each linking to its home page and labelled with its pretty
        // name; the private wiki the user cannot view is not listed.
        List<Element> wikiLinks = document.select(".spWorkspaceItem .spWorkspaceName a");
        assertEquals(List.of("Main Wiki", "Sub Wiki"), wikiLinks.stream().map(Element::text).toList());
        assertEquals(List.of("/xwiki/bin/view/Main/", "/xwiki/wiki/subwiki/view/Main/"),
            wikiLinks.stream().map(link -> link.attr("href")).toList());

        // No wiki creation entry for a user without the create wiki right.
        assertNull(document.getElementById("spWorkspaceCreateItem"));
    }

    @Test
    void showCreateWikiEntryWhenAllowed() throws Exception
    {
        // Variables normally set by xwikivars.vm: the user has the right to create wikis.
        this.scriptContext.setAttribute("hasCreateWiki", true, GLOBAL_SCOPE);

        Document document = renderHTMLPage(createPageWithWikisMacro());

        assertEquals(List.of("Main Wiki", "Sub Wiki"),
            document.select(".spWorkspaceItem .spWorkspaceName a").stream().map(Element::text).toList());
        Element createLink = document.selectFirst("#spWorkspaceCreateLabel a");
        assertNotNull(createLink);
        assertEquals("platform.wiki.create.title", createLink.text());
        assertEquals("/xwiki/bin/view/WikiManager/CreateWiki", createLink.attr("href"));
    }

    private XWikiDocument createPageWithWikisMacro() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(PAGE_REFERENCE, this.context);
        document.setSyntax(Syntax.XWIKI_2_1);
        document.setContent("{{wikis/}}");
        this.xwiki.saveDocument(document, this.context);
        this.context.setDoc(document);
        return document;
    }
}
