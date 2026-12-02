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
package org.xwiki.wysiwyg;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.extension.index.ExtensionIndex;
import org.xwiki.extension.index.IndexedExtensionQuery;
import org.xwiki.extension.repository.result.CollectionIterableResult;
import org.xwiki.extension.script.ExtensionIndexScriptService;
import org.xwiki.extension.script.ExtensionManagerScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.rendering.macro.descriptor.MacroDescriptor;
import org.xwiki.rendering.script.RenderingScriptService;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.script.service.ScriptService;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.wysiwyg.script.WysiwygEditorScriptService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.web.XWikiRequest;
import com.xpn.xwiki.web.XWikiResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Page test for the macro list of {@code XWiki.WYSIWYG.MacroService}.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
class MacroServicePageTest extends PageTest
{
    private static final String WIKI = "xwiki";

    private static final DocumentReference EDITED_DOCUMENT = new DocumentReference(WIKI, "Space", "Page");

    private static final MacroId INFO_MACRO_ID = new MacroId("info");

    private static final MacroId VELOCITY_MACRO_ID = new MacroId("velocity");

    private WysiwygEditorScriptService wysiwygScriptService;

    private XWikiDocument macroService;

    private final StringWriter responseBody = new StringWriter();

    @BeforeEach
    void setUp() throws Exception
    {
        this.macroService = loadPage(new DocumentReference(WIKI, List.of("XWiki", "WYSIWYG"), "MacroService"));

        this.wysiwygScriptService = this.componentManager.registerMockComponent(ScriptService.class, "wysiwyg",
            WysiwygEditorScriptService.class, false);
        RenderingScriptService renderingScriptService = this.componentManager.registerMockComponent(
            ScriptService.class, "rendering", RenderingScriptService.class, false);
        when(renderingScriptService.resolveSyntax(Syntax.XWIKI_2_1.toIdString())).thenReturn(Syntax.XWIKI_2_1);
        List<MacroDescriptor> macroDescriptors = new ArrayList<>();
        for (MacroId macroId : List.of(INFO_MACRO_ID, VELOCITY_MACRO_ID)) {
            MacroDescriptor macroDescriptor = mock();
            when(macroDescriptor.getId()).thenReturn(macroId);
            when(macroDescriptor.getName()).thenReturn(macroId.getId());
            when(renderingScriptService.getMacroCategories(macroId)).thenReturn(Set.of());
            macroDescriptors.add(macroDescriptor);
        }
        when(renderingScriptService.getMacroDescriptors(Syntax.XWIKI_2_1)).thenReturn(macroDescriptors);
        when(renderingScriptService.getHiddenMacroCategories()).thenReturn(Set.of());

        // No extension provides other macros.
        ExtensionIndex extensionIndex = mock();
        when(extensionIndex.search(any())).thenReturn(new CollectionIterableResult<>(0, 0, List.of()));
        ExtensionIndexScriptService extensionIndexScriptService = mock();
        when(extensionIndexScriptService.newQuery(anyString())).thenReturn(new IndexedExtensionQuery(""));
        when(extensionIndexScriptService.getRepository()).thenReturn(extensionIndex);
        ExtensionManagerScriptService extensionScriptService = this.componentManager.registerMockComponent(
            ScriptService.class, "extension", ExtensionManagerScriptService.class, false);
        when(extensionScriptService.get(ExtensionIndexScriptService.ID)).thenReturn(extensionIndexScriptService);

        XWikiRequest request = mock();
        when(request.get("data")).thenReturn("list");
        when(request.get("syntaxId")).thenReturn(Syntax.XWIKI_2_1.toIdString());
        this.context.setRequest(request);

        XWikiResponse response = mock();
        when(response.getWriter()).thenReturn(new PrintWriter(this.responseBody));
        this.context.setResponse(response);
    }

    @Test
    void getMacroListHidesTheMacrosTheUserCannotInsert() throws Exception
    {
        when(this.wysiwygScriptService.canInsertMacro(INFO_MACRO_ID, EDITED_DOCUMENT)).thenReturn(true);
        when(this.wysiwygScriptService.canInsertMacro(VELOCITY_MACRO_ID, EDITED_DOCUMENT)).thenReturn(false);

        // The macro service is used as a sheet of the edited document.
        this.context.setDoc(new XWikiDocument(EDITED_DOCUMENT));
        this.macroService.getRenderedContent(this.context);

        JsonNode macroList = new ObjectMapper().readTree(this.responseBody.toString()).get("list");
        assertEquals(1, macroList.size(), this.responseBody.toString());
        assertEquals(INFO_MACRO_ID.getId(), macroList.get(0).get("id").get("id").asText());
    }
}
