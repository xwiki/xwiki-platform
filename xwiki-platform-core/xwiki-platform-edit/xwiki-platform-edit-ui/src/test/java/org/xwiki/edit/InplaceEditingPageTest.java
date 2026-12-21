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
package org.xwiki.edit;

import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.edit.script.DocumentEditScriptService;
import org.xwiki.edit.script.EditScriptService;
import org.xwiki.edit.script.SyntaxContentEditScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.syntax.SyntaxContent;
import org.xwiki.script.service.ScriptService;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.wysiwyg.script.WysiwygEditorScriptService;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.script.sheet.SheetScriptService;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Test the conditions under which the {@code XWiki.InplaceEditing} UI extension loads the in-place editing.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
class InplaceEditingPageTest extends PageTest
{
    private static final DocumentReference INPLACE_EDITING =
        new DocumentReference("xwiki", "XWiki", "InplaceEditing");

    private static final LocalDocumentReference UIX_CLASS = new LocalDocumentReference("XWiki", "UIExtensionClass");

    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("xwiki", "Space", "Page");

    private static final String WYSIWYG_EDITOR_PARAMETER = "SyntaxContent.wysiwyg.editor";

    private static final String BLOCKNOTE = "blocknote";

    private static final String WYSIWYG_EDIT_MODE = "\"editMode\":\"wysiwyg\"";

    private SheetScriptService sheetScriptService;

    private WysiwygEditorScriptService wysiwygScriptService;

    private SyntaxContentEditScriptService syntaxContentEditScriptService;

    @BeforeEach
    void setUp() throws Exception
    {
        EditScriptService editScriptService = mock(EditScriptService.class);
        this.componentManager.registerComponent(ScriptService.class, "edit", editScriptService);
        DocumentEditScriptService documentEditScriptService = mock(DocumentEditScriptService.class);
        when(editScriptService.get("document")).thenReturn(documentEditScriptService);
        when(documentEditScriptService.inPlaceEditingEnabled()).thenReturn(true);
        this.syntaxContentEditScriptService = mock(SyntaxContentEditScriptService.class);
        when(editScriptService.get("syntaxContent")).thenReturn(this.syntaxContentEditScriptService);
        setDefaultWysiwygEditor("ckeditor");

        this.sheetScriptService = mock(SheetScriptService.class);
        this.componentManager.registerComponent(ScriptService.class, "sheet", this.sheetScriptService);

        this.wysiwygScriptService = mock(WysiwygEditorScriptService.class);
        this.componentManager.registerComponent(ScriptService.class, "wysiwyg", this.wysiwygScriptService);
        when(this.wysiwygScriptService.isSyntaxSupported(anyString())).thenReturn(true);

        // The skin files used by the in-place editing are not available in this test.
        doReturn("/skin/file").when(this.xwiki).getSkinFile(anyString(), anyBoolean(), any());
        doReturn("/skin/file").when(this.xwiki).getSkinFile(anyString(), any());

        this.context.setAction("view");
    }

    @Test
    void loadedWhenUserPrefersWysiwygEditMode() throws Exception
    {
        setEditorPreference("wysiwyg");

        String config = getInplaceEditingConfig();
        assertNotNull(config);
        assertTrue(config.contains(WYSIWYG_EDIT_MODE), config);
    }

    @Test
    void notLoadedWhenUserPrefersWikiEditMode() throws Exception
    {
        setEditorPreference("wiki");

        assertNull(getInplaceEditingConfig());
    }

    @Test
    void loadedWhenUserPrefersWikiEditModeButWysiwygEditorIsInQueryString() throws Exception
    {
        setEditorPreference("wiki");
        this.request.put(WYSIWYG_EDITOR_PARAMETER, BLOCKNOTE);
        // The default WYSIWYG editor is taken from the query string.
        setDefaultWysiwygEditor(BLOCKNOTE);

        String config = getInplaceEditingConfig();
        assertNotNull(config);
        // The in-place editing supports only the WYSIWYG edit mode.
        assertTrue(config.contains(WYSIWYG_EDIT_MODE), config);
        assertTrue(config.contains("\"wysiwygEditor\":\"blocknote\""), config);
    }

    @Test
    void notLoadedWhenWysiwygEditorIsInQueryStringButDoesNotSupportPageSyntax() throws Exception
    {
        setEditorPreference("wiki");
        this.request.put(WYSIWYG_EDITOR_PARAMETER, BLOCKNOTE);
        when(this.wysiwygScriptService.isSyntaxSupported(anyString())).thenReturn(false);

        assertNull(getInplaceEditingConfig());
    }

    @Test
    void notLoadedWhenWysiwygEditorIsInQueryStringOnPageWithSheet() throws Exception
    {
        setEditorPreference("wiki");
        this.request.put(WYSIWYG_EDITOR_PARAMETER, BLOCKNOTE);
        when(this.sheetScriptService.getSheets(any(), anyString()))
            .thenReturn(List.of(new DocumentReference("xwiki", "Space", "PageSheet")));

        assertNull(getInplaceEditingConfig());
    }

    private void setEditorPreference(String editMode)
    {
        doReturn(editMode).when(this.xwiki).getEditorPreference(any());
    }

    private void setDefaultWysiwygEditor(String editorId)
    {
        @SuppressWarnings("unchecked")
        Editor<SyntaxContent> editor = mock(Editor.class, RETURNS_DEEP_STUBS);
        when(editor.getDescriptor().getId()).thenReturn(editorId);
        when(this.syntaxContentEditScriptService.getDefaultWysiwygEditor()).thenReturn(editor);
    }

    /**
     * Renders the content of the in-place editing UI extension on an existing page that the current user can edit.
     *
     * @return the in-place editing configuration, if the in-place editing is loaded, {@code null} otherwise
     */
    private String getInplaceEditingConfig() throws Exception
    {
        String uixContent = loadPage(INPLACE_EDITING).getXObject(UIX_CLASS).getLargeStringValue("content");
        XWikiDocument document = this.xwiki.getDocument(DOCUMENT_REFERENCE, this.context);
        // The hasEdit variable is normally set by xwikivars.vm.
        document.setSyntax(Syntax.XWIKI_2_1);
        document.setContent("{{velocity}}#set ($hasEdit = true){{/velocity}}" + uixContent);
        this.xwiki.saveDocument(document, this.context);
        this.context.setDoc(document);

        Document result = renderHTMLPage(document);
        Element configElement = result.selectFirst("[data-inplace-editing-config]");
        return configElement == null ? null : configElement.attr("data-inplace-editing-config");
    }
}
