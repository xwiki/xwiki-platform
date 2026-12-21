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
import org.openqa.selenium.Keys;
import org.xwiki.blocknote.test.po.BlockNoteEditor;
import org.xwiki.blocknote.test.po.BlockNoteInplaceEditPage;
import org.xwiki.blocknote.test.po.BlockNoteRichTextArea;
import org.xwiki.blocknote.test.po.BlockNoteStandaloneEditPage;
import org.xwiki.blocknote.test.po.BlockNoteToolBar;
import org.xwiki.blocknote.test.po.SlashMenu;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.HistoryPane;
import org.xwiki.test.ui.po.editor.WikiEditPage;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;
import org.xwiki.wysiwyg.test.po.MacroDialogSelectModal;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verify macro related features of the BlockNote editor integration.
 *
 * @version $Id$
 * @since 18.3.0RC1
 */
class MacroIT extends AbstractBlockNoteIT
{
    @Test
    @Order(1)
    void editMacro(TestUtils setup, TestReference testReference)
    {
        // Start fresh.
        setup.deletePage(testReference);
        setup.createPage(testReference, """
            first {{success cSSclaSS="one" tiTle="inline"}}red {{info foo="bar"}}green{{/info}} blue{{/success}} line

            {{info TItle="My title"}}
            My content.

            {{error}}
            Some error

            {{warning title="Final warning"}}
            and a warning.
            {{/warning}}
            {{/error}}
            {{/info}}

            end""");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();

        BlockNoteEditor editor = page.getContentEditor();
        BlockNoteRichTextArea textArea = editor.getRichTextArea();

        // Verify the macro output is rendered.
        String initialText = textArea.getText();
        assertThat(initialText, containsString("green"));
        assertThat(initialText, containsString("and a warning."));

        // Edit the inline macro.
        MacroDialogEditModal macroEditModal = textArea.doubleClickMacro(0);
        assertEquals("Success Message", macroEditModal.getMacroName());
        assertEquals("inline", macroEditModal.getMacroParameter("title"));
        assertEquals("one", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("red {{info foo=\"bar\"}}green{{/info}} blue", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("title", "Inline title").setMacroParameter("cssClass", "two")
            .setMacroContent("Red {{error}}Green{{/error}} Blue").clickSubmit();

        // The edited content is rendered again, to show the output of the updated macro call.
        textArea.waitUntilTextContains("Green");

        // Edit the block macro.
        macroEditModal = textArea.doubleClickMacro(1);
        assertEquals("Info Message", macroEditModal.getMacroName());
        assertEquals("My title", macroEditModal.getMacroParameter("title"));
        assertEquals("""
            My content.

            {{error}}
            Some error

            {{warning title="Final warning"}}
            and a warning.
            {{/warning}}
            {{/error}}""", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("title", "New title").setMacroParameter("cssClass", "test")
            .setMacroContent("New content.").clickSubmit();

        textArea.waitUntilTextContains("New content.");
        assertThat(textArea.getText(), not(containsString("My content.")));

        // Edit again the inline macro.
        macroEditModal = textArea.doubleClickMacro(0);
        assertEquals("Success Message", macroEditModal.getMacroName());
        assertEquals("Inline title", macroEditModal.getMacroParameter("title"));
        assertEquals("two", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("Red {{error}}Green{{/error}} Blue", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("title", "My Inline Title").setMacroParameter("cssClass", "three")
            .clickSubmit();
        // Wait for the updated macro call to be rendered before editing another macro call.
        textArea.waitUntilMacrosAreRendered();

        // Edit again the block macro.
        macroEditModal = textArea.doubleClickMacro(1);
        assertEquals("Info Message", macroEditModal.getMacroName());
        assertEquals("New title", macroEditModal.getMacroParameter("title"));
        assertEquals("test", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("New content.", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("cssClass", "newTest")
            .setMacroContent("//Some// {{success}}information{{/success}}.").clickSubmit();

        page.save();
        WikiEditPage wikiEditor = page.editWiki();
        assertEquals("""
            first {{success cssClass="three" title="My Inline Title"}}Red {{error}}Green{{/error}} Blue{{/success}} line

            {{info cssClass="newTest" title="New title"}}
            //Some// {{success}}information{{/success}}.
            {{/info}}

            end""", wikiEditor.getContent());

        // Edit the page again to verify that we can also change the macro, not just its parameters.
        wikiEditor.clickCancel();
        page.editInplace();

        editor = page.getContentEditor();
        textArea = editor.getRichTextArea();

        // Change the inline macro from success to error.
        macroEditModal = textArea.doubleClickMacro(0);
        assertEquals("Success Message", macroEditModal.getMacroName());
        assertEquals("My Inline Title", macroEditModal.getMacroParameter("title"));
        assertEquals("three", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("Red {{error}}Green{{/error}} Blue", macroEditModal.getMacroContent());

        MacroDialogSelectModal macroSelectModal = macroEditModal.clickChangeMacro();
        macroSelectModal.filterByText("error", 1).getFirstMacro().orElseThrow().click();
        macroEditModal = macroSelectModal.clickSelect();
        assertEquals("Error Message", macroEditModal.getMacroName());
        assertEquals("My Inline Title", macroEditModal.getMacroParameter("title"));
        // Values of parameters that are not editable in-place seem to be lost when changing the macro. This is not
        // specific to BlockNote.
        assertEquals("", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("Red {{error}}Green{{/error}} Blue", macroEditModal.getMacroContent());
        macroEditModal.setMacroParameter("cssClass", "four").setMacroContent("**Failed**!").clickSubmit();
        // Wait for the updated macro call to be rendered before editing another macro call.
        textArea.waitUntilMacrosAreRendered();

        // Change the block macro from info to warning.
        macroEditModal = textArea.doubleClickMacro(1);
        assertEquals("Info Message", macroEditModal.getMacroName());
        assertEquals("New title", macroEditModal.getMacroParameter("title"));
        assertEquals("newTest", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("//Some// {{success}}information{{/success}}.", macroEditModal.getMacroContent());

        macroSelectModal = macroEditModal.clickChangeMacro();
        macroSelectModal.filterByText("warning", 1).getFirstMacro().orElseThrow().click();
        macroEditModal = macroSelectModal.clickSelect();
        assertEquals("Warning Message", macroEditModal.getMacroName());
        assertEquals("New title", macroEditModal.getMacroParameter("title"));
        // Values of parameters that are not editable in-place seem to be lost when changing the macro. This is not
        // specific to BlockNote.
        assertEquals("", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("//Some// {{success}}information{{/success}}.", macroEditModal.getMacroContent());
        macroEditModal.setMacroParameter("cssClass", "new-test").setMacroContent("""
            //Some//

            {{box}}warning{{/box}}!""").clickSubmit();
        // Wait for the updated macro call to be rendered before editing another macro call.
        textArea.waitUntilMacrosAreRendered();

        // Edit again the inline macro.
        macroEditModal = textArea.doubleClickMacro(0);
        assertEquals("Error Message", macroEditModal.getMacroName());
        assertEquals("My Inline Title", macroEditModal.getMacroParameter("title"));
        assertEquals("four", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("**Failed**!", macroEditModal.getMacroContent());
        macroEditModal.clickCancel();

        // Edit again the block macro.
        macroEditModal = textArea.doubleClickMacro(1);
        assertEquals("Warning Message", macroEditModal.getMacroName());
        assertEquals("New title", macroEditModal.getMacroParameter("title"));
        assertEquals("new-test", macroEditModal.getMacroParameter("cssClass"));
        assertEquals("""
            //Some//

            {{box}}warning{{/box}}!""", macroEditModal.getMacroContent());
        macroEditModal.clickCancel();

        page.save();
        wikiEditor = page.editWiki();
        assertEquals("""
            first {{error cssClass="four" title="My Inline Title"}}**Failed**!{{/error}} line

            {{warning cssClass="new-test" title="New title"}}
            //Some//

            {{box}}warning{{/box}}!
            {{/warning}}

            end""", wikiEditor.getContent());
    }

    @Test
    @Order(2)
    void insertMacroUsingSlashMenu(TestUtils setup, TestReference testReference)
    {
        // Start fresh.
        setup.deletePage(testReference);
        setup.createPage(testReference, "", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteEditor editor = page.getContentEditor();
        BlockNoteRichTextArea textArea = editor.getRichTextArea();

        // Insert a macro using the slash menu. The page is empty, which used to squeeze the slash menu to the height of
        // the page content in the in-place edit mode.
        textArea.click().sendKeys("/");
        SlashMenu slashMenu = new SlashMenu();
        assertTrue(slashMenu.isSelectedItemInView(), "The selected slash menu item is out of view.");
        textArea.sendKeys("macro");
        slashMenu.waitForItemSelected("Macro");
        textArea.sendKeys(Keys.ENTER);
        slashMenu.waitForItemSubmitted();

        MacroDialogSelectModal macroSelectModal = new MacroDialogSelectModal();
        macroSelectModal.filterByText("info", 1).getFirstMacro().orElseThrow().click();
        MacroDialogEditModal macroEditModal = macroSelectModal.clickSelect();
        macroEditModal.setMacroContent("foo").setMacroParameter("title", "bar").clickSubmit();

        // The edited content is rendered again, to show the output of the inserted macro call.
        textArea.waitUntilTextContains("foo");

        page.save();
        WikiEditPage wikiEditor = page.editWiki();
        assertEquals("""
            {{info title="bar"}}
            foo
            {{/info}}""", wikiEditor.getContent());
    }

    @Test
    @Order(3)
    void insertAndEditMacroUsingToolbar(TestUtils setup, TestReference testReference)
    {
        // Start fresh.
        setup.deletePage(testReference);
        setup.createPage(testReference, "", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteEditor editor = page.getContentEditor();
        BlockNoteRichTextArea textArea = editor.getRichTextArea();

        // Insert a macro using the toolbar. We need to select some text in order to get the toolbar.
        textArea.click().sendKeys("text").sendKeys(Keys.chord(Keys.SHIFT, Keys.CONTROL, Keys.LEFT));

        MacroDialogSelectModal macroSelectModal = editor.getToolBar().insertMacro();
        macroSelectModal.filterByText("success", 1).getFirstMacro().orElseThrow().click();
        MacroDialogEditModal macroEditModal = macroSelectModal.clickSelect();
        macroEditModal.setMacroContent("foo").setMacroParameter("title", "bar").clickSubmit();

        // The edited content is rendered again, to show the output of the inserted macro call.
        textArea.waitUntilTextContains("foo");

        page.save();
        WikiEditPage wikiEditor = page.editWiki();
        assertEquals("""
            {{success title="bar"}}
            foo
            {{/success}}""", wikiEditor.getContent());

        // Now edit the macro using the toolbar: select the (server-rendered) block macro with a single click and click
        // the edit button that shows up in the toolbar.
        wikiEditor.clickCancel();
        page.editInplace();

        editor = page.getContentEditor();
        textArea = editor.getRichTextArea();

        textArea.selectMacro(0);
        BlockNoteToolBar toolBar = editor.getToolBar();
        assertFalse(toolBar.hasCreateLinkButton());
        macroEditModal = toolBar.editMacro();
        assertEquals("Success Message", macroEditModal.getMacroName());
        assertEquals("bar", macroEditModal.getMacroParameter("title"));
        assertEquals("foo", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("title", "baz").clickSubmit();

        // The edited content is rendered again, to show the output of the updated macro call.
        textArea.waitUntilTextContains("baz");

        // Undo the macro call update, without changing the selection: the previous macro call is restored, rendered
        // again, and edited by the toolbar. The undo shortcut is sent alone, so that the modifier key is released
        // afterwards.
        textArea.sendKeys(Keys.chord(Keys.CONTROL, "z"));
        textArea.waitUntilTextContains("bar");
        assertThat(textArea.getText(), not(containsString("baz")));
        macroEditModal = editor.getToolBar().editMacro();
        assertEquals("bar", macroEditModal.getMacroParameter("title"));
        macroEditModal.clickCancel();

        // Redo the macro call update: the updated macro call is restored, rendered again, and edited by the toolbar.
        textArea.sendKeys(Keys.chord(Keys.CONTROL, "y"));
        textArea.waitUntilTextContains("baz");
        assertThat(textArea.getText(), not(containsString("bar")));
        macroEditModal = editor.getToolBar().editMacro();
        assertEquals("baz", macroEditModal.getMacroParameter("title"));
        macroEditModal.clickCancel();

        page.save();
        wikiEditor = page.editWiki();
        assertEquals("""
            {{success title="baz"}}
            foo
            {{/success}}""", wikiEditor.getContent());
    }

    @Test
    @Order(4)
    void editCodeMacro(TestUtils setup, TestReference testReference)
    {
        // Start fresh.
        setup.deletePage(testReference);
        setup.createPage(testReference, """
            {{code language="java" layout="linenumbers"}}
            int count = 0;
            {{/code}}""", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteEditor editor = page.getContentEditor();
        BlockNoteRichTextArea textArea = editor.getRichTextArea();

        // The code macro is edited as a code block, so its content can be modified directly.
        textArea.clickBlock(0).moveCaretTo(0).sendKeys("final ").waitUntilTextContains("final int count = 0;");

        page.save();
        WikiEditPage wikiEditor = page.editWiki();
        assertEquals("""
            {{code language="java" layout="linenumbers"}}
            final int count = 0;
            {{/code}}""", wikiEditor.getContent());
    }

    @Test
    @Order(5)
    void saveWithFormFieldInMacroOutput(TestUtils setup, TestReference testReference)
    {
        // The page is created and edited by a user with script right, so that the form fields are kept in the output of
        // the HTML macro.
        setup.loginAsSuperAdmin();
        try {
            // Start fresh.
            setup.deletePage(testReference);
            // The macro output is in the edited content, which is inside the edit form. Its hidden form field has the
            // same name as the version summary field, which comes after it in the form.
            setup.createPage(testReference, "before\n\n{{html}}<input type=\"hidden\" name=\"comment\" "
                + "value=\"From macro\"/><input type=\"text\" name=\"macroField\"/>{{/html}}", "");

            BlockNoteStandaloneEditPage editPage = BlockNoteStandaloneEditPage.gotoPage(testReference);
            BlockNoteRichTextArea richTextArea = editPage.getContentEditor().getRichTextArea();
            // Pressing Enter in the text field of the macro output doesn't submit the edit form.
            richTextArea.sendKeysToFormField("macroField", "y", Keys.ENTER);
            richTextArea.appendParagraph("after").waitUntilTextContains("after");

            HistoryPane historyPane = editPage.clickDone().openHistoryDocExtraPane().showMinorEdits();
            // The editor saved a new version on top of the one the page was created with.
            assertEquals(2, historyPane.getNumberOfVersions());
            assertEquals("", historyPane.getCurrentVersionComment());
        } finally {
            setup.maybeLeaveEditMode();
            loginAsJohn(setup);
        }
    }
}
