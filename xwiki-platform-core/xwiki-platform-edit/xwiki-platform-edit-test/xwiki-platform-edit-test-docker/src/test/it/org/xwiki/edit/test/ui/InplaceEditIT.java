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
package org.xwiki.edit.test.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Alert;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.ckeditor.test.po.CKEditor;
import org.xwiki.ckeditor.test.po.RichTextAreaElement;
import org.xwiki.edit.test.po.InplaceEditablePage;
import org.xwiki.flamingo.skin.test.po.AttachmentsPane;
import org.xwiki.flamingo.skin.test.po.AttachmentsViewPage;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.InformationPane;
import org.xwiki.test.ui.po.RequiredRightsModal;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.ForceEditLockModal;
import org.xwiki.test.ui.po.editor.WikiEditPage;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests in-place page editing.
 * 
 * @version $Id$
 * @since 12.10.6
 * @since 13.2RC1
 */
@UITest(
    extraJARs = {
        // The macro service uses the extension index script service to get the list of uninstalled macros (from
        // extensions) which expects an implementation of the extension index. The extension index script service is a
        // core extension so we need to make the extension index also core.
        "org.xwiki.platform:xwiki-platform-extension-index"
    },
    resolveExtraJARs = true
)
class InplaceEditIT
{
    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        // Alice is an advanced user in order to see the restricted mode warning displayed when viewing an old revision
        // without rendering errors.
        setup.createUserAndLogin("alice", "pa$$word", "editor", "Wysiwyg", "usertype", "Advanced");
    }

    @BeforeEach
    void beforeEach(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "before\n\n== Section ==\n\nafter", "test title");
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();
    }

    @Test
    @Order(1)
    void editInplace(TestUtils setup, TestReference testReference)
    {
        InplaceEditablePage viewPage = new InplaceEditablePage();
        assertTrue(viewPage.getPageURL().endsWith("/editInplace/"), viewPage.getPageURL());

        //
        // Test action buttons (Cancel, Save, Save & View).
        //

        // Cancel
        viewPage.editInplace();
        assertEquals("test title", viewPage.getDocumentTitle());
        assertTrue(viewPage.getPageURL().endsWith("/editInplace/#edit"), viewPage.getPageURL());

        viewPage.setDocumentTitle("updated title");
        viewPage.cancel();
        assertEquals("test title", viewPage.getDocumentTitle());
        // The "Edit" text comes from the section edit link.
        assertEquals("before\nSection\nEdit\nafter", viewPage.getContent());
        assertTrue(viewPage.getPageURL().endsWith("/editInplace/#"), viewPage.getPageURL());

        // Save + Cancel
        viewPage.editInplace();
        assertEquals("test title", viewPage.getDocumentTitle());
        assertTrue(viewPage.getPageURL().endsWith("/editInplace/#edit"), viewPage.getPageURL());

        viewPage.setDocumentTitle("updated title");
        viewPage.save();
        viewPage.setDocumentTitle("new title");
        viewPage.cancel();
        assertEquals("updated title", viewPage.getDocumentTitle());

        // Save & View
        viewPage.editInplace();
        assertEquals("updated title", viewPage.getDocumentTitle());

        viewPage.setDocumentTitle("new title");
        viewPage.saveAndView();
        assertEquals("new title", viewPage.getDocumentTitle());

        // Save + Save & View
        viewPage.editInplace();
        assertEquals("new title", viewPage.getDocumentTitle());

        viewPage.setDocumentTitle("another title");
        viewPage.save();
        viewPage.setDocumentTitle("last title");
        viewPage.saveAndView();
        assertEquals("last title", viewPage.getDocumentTitle());

        //
        // Test section editing
        //

        viewPage.editSectionInplace(1);
        assertEquals("last title", viewPage.getDocumentTitle());

        viewPage.setDocumentTitle("Last Title");
        viewPage.save().cancel();
        assertEquals("Last Title", viewPage.getDocumentTitle());

        //
        // Test in-place editor reload.
        //

        viewPage.editInplace();
        viewPage.setDocumentTitle("some title");
        setup.getDriver().navigate().refresh();
        viewPage = new InplaceEditablePage().waitForInplaceEditor();
        // Changes are currently lost on page reload.
        assertEquals("Last Title", viewPage.getDocumentTitle());

        viewPage.setDocumentTitle("final title");
        viewPage.saveAndView();
        assertEquals("final title", viewPage.getDocumentTitle());
    }

    @Test
    @Order(2)
    void saveFromSourceMode(TestUtils setup, TestReference testReference)
    {
        // Enter in-place edit mode.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();

        // Insert a macro that is editable in-line.
        richTextArea.insertMacro("/inf", "Info Message");

        // Switch to Source mode and save without making any change.
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("", ckeditor.getSourceTextArea().getText());
        viewPage.saveAndView();

        // Edit again and check the source.
        viewPage.editInplace();
        ckeditor = new CKEditor("content");
        // Focus the rich text area to get the floating toolbar.
        ckeditor.getRichTextArea().click();
        ckeditor.getToolBar().toggleSourceMode();
        WebElement sourceTextArea = ckeditor.getSourceTextArea();
        assertEquals("{{info}}\nType your information message here.\n{{/info}}",
            sourceTextArea.getDomProperty("value"));

        // Modify the soure and save twice, without any change in between.
        sourceTextArea.clear();
        sourceTextArea.sendKeys("{{success}}test{{/success}}");
        viewPage.save().saveAndView();

        // Edit again and check the source.
        viewPage.editInplace();
        ckeditor = new CKEditor("content");
        ckeditor.getRichTextArea().click();
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("{{success}}\ntest\n{{/success}}", ckeditor.getSourceTextArea().getDomProperty("value"));
        viewPage.cancel();
    }

    @Test
    @Order(3)
    void editInPlaceWithMandatoryTitle(TestUtils setup, TestReference testReference) throws Exception
    {
        // First of all, test that we can save with an empty title.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        viewPage.setDocumentTitle("");
        assertEquals(testReference.getLastSpaceReference().getName(), viewPage.getDocumentTitlePlaceholder());
        assertFalse(viewPage.isDocumentTitleInvalid());
        assertEquals("", viewPage.getDocumentTitleValidationMessage());
        viewPage.saveAndView();

        // Now let's make document title mandatory.
        setup.loginAsSuperAdmin();
        setup.setWikiPreference("xwiki.title.mandatory", "1");

        setup.loginAndGotoPage("alice", "pa$$word", setup.getURL(testReference));
        viewPage = new InplaceEditablePage().editInplace();

        // The title should be empty thus invalid.
        assertTrue(viewPage.isDocumentTitleInvalid());
        // We don't use a placeholder when document title is mandatory because it creates confusion.
        assertNull(viewPage.getDocumentTitlePlaceholder());

        // Typing something should make the title input valid.
        viewPage.setDocumentTitle("Title");
        assertFalse(viewPage.isDocumentTitleInvalid());

        // Now let's try to save with an empty title.
        viewPage.setDocumentTitle("").save(false);
        assertTrue(viewPage.isDocumentTitleInvalid());
        assertEquals("This field is required.", viewPage.getDocumentTitleValidationMessage());

        // Let's fix the title now.
        viewPage.setDocumentTitle("test title").saveAndView();
        assertEquals("test title", viewPage.getDocumentTitle());
    }

    @Test
    @Order(4)
    void editInPlaceWithMandatoryVersionSummary(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();
        // Reset for previous test.
        setup.setWikiPreference("xwiki.title.mandatory", "0");
        // Make version summaries mandatory.
        setup.setWikiPreference("editcomment_mandatory", "1");

        setup.loginAndGotoPage("alice", "pa$$word", setup.getURL(testReference));
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();

        // Try to save & view without a version summary.
        viewPage.saveAndView(false);
        Alert alert = setup.getDriver().switchTo().alert();
        assertEquals("Enter a brief description of your changes", alert.getText());
        // Accept without typing any text.
        alert.accept();

        // The empty change summary is not valid so the prompt (alert) is redisplayed, but not right away. It seems the
        // browser does this in the next event loop, so we need to wait for the prompt to reappear before interacting
        // with it.
        alert = setup.getDriver().waitUntilCondition(ExpectedConditions.alertIsPresent());

        // Let's dismiss the prompt this time, effectively canceling the save.
        alert.dismiss();

        // Try save & continue without a version summary.
        viewPage.save(false);
        setup.getDriver().switchTo().alert().dismiss();

        // Set the version summary. This should avoid the prompt.
        viewPage.setVersionSummary("test").save();

        // The version summary input is reset after each save.
        viewPage.save(false);
        alert = setup.getDriver().switchTo().alert();
        alert.sendKeys("foo");
        alert.accept();
        viewPage.waitForNotificationSuccessMessage("Saved");

        // Make version summaries optional again.
        setup.loginAsSuperAdmin();
        setup.setWikiPreference("editcomment_mandatory", "0");

        setup.loginAndGotoPage("alice", "pa$$word", setup.getURL(testReference));
        new InplaceEditablePage().editInplace().saveAndView();
    }

    @Test
    @Order(5)
    void saveWithMergeReloadsEditor(TestUtils setup, TestReference testReference) throws Exception
    {
        // Enter in-place edit mode.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();

        // Save the page outside the in-place editor to increase the version and trigger a merge conflict on save.
        setup.rest().savePage(testReference, "new content", "new title");

        // Save the page inside the in-place editor.
        viewPage.save();
        assertEquals("new title", viewPage.getDocumentTitle());

        viewPage.saveAndView();
        assertEquals("new content", viewPage.getContent());
    }

    @Test
    @Order(6)
    void macroPlaceholder(TestUtils setup, TestReference testReference)
    {
        // We test using the in-place editor (and not the standalone editor) because we want the JavaScript code used by
        // dynamic macros such as the Children macro to be executed. We want to test that the macro placeholder is
        // hidden after the Children macro is lazy loaded.

        // Enter in-place edit mode.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();
        richTextArea.sendKeys("a first line", Keys.ENTER);

        // Insert the Id macro. The macro placeholder should be displayed.
        richTextArea.sendKeys(Keys.ENTER);
        // We need to set the required name parameter through the Macro Edit dialog.
        richTextArea.insertMacroWithRequiredParameters("/id", "Id").setMacroParameter("name", "test").clickSubmit();

        // Insert the Children macro. The macro placeholder is initially displayed but then hidden, because the macro
        // output is empty until the tree is lazy loaded.
        richTextArea.sendKeys(Keys.UP);
        richTextArea.insertMacro("/chi", "Children");

        // Wait until the children macro has loaded the tree content.
        richTextArea.waitUntilTextContains("No pages found");

        assertEquals("a first line\nNo pages found\nmacro:id", richTextArea.getText());
        viewPage.cancel();
    }

    @Test
    @Order(7)
    void selectionRestoreOnSwitchToSource(TestUtils setup, TestReference testReference)
    {
        // We test using the in-place editor because the Source area doesn't have the vertical scrollbar (as it happens
        // with the standalone editor) so the way the restored selection is scrolled into view is different.

        // Enter in-place edit mode.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();

        // Hide the expected error message because it can interfere with the test.
        viewPage.waitForNotificationErrorMessage("Failed to join the realtime collaboration.");

        // Insert some long text (vertically).
        for (int i = 1; i < 50; i++) {
            richTextArea.sendKeys(String.valueOf(i), Keys.ENTER);
        }
        richTextArea.sendKeys("50");
        // Go back to the start of the content, on the second line (paragraph).
        richTextArea.sendKeys(Keys.HOME, Keys.PAGE_UP, Keys.PAGE_UP, Keys.PAGE_UP, Keys.DOWN);
        // Select the text on the second line.
        richTextArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.END));

        // Switch to Source mode.
        ckeditor.getToolBar().toggleSourceMode();
        WebElement sourceTextArea = ckeditor.getSourceTextArea();

        // Verify that the selection is restored.
        assertEquals("2", sourceTextArea.getDomProperty("selectionStart"));
        assertEquals("4", sourceTextArea.getDomProperty("selectionEnd"));

        // Verify that the top left corner of the Source text area is visible (inside the viewport).
        // The toolbar is overlapping the text area so we need to add some offset.
        assertTrue(setup.getDriver().isVisible(sourceTextArea, 0, 10));

        // Select something from the middle of the edited content.
        for (int i = 0; i < 46; i++) {
            sourceTextArea.sendKeys(Keys.DOWN);
        }
        sourceTextArea.sendKeys(Keys.HOME);
        sourceTextArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.END));

        // Switch back to WYSIWYG mode.
        ckeditor.getToolBar().toggleSourceMode();
        // Verify that the selection is restored.
        assertEquals("25", richTextArea.getSelectedText());
        // Verify that the restored selection is visible.
        assertTrue(richTextArea.isVisible(0, richTextArea.getSize().height / 2));

        // Switch back to Source.
        richTextArea.sendKeys(Keys.DOWN);
        richTextArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.HOME));
        ckeditor.getToolBar().toggleSourceMode();
        sourceTextArea = ckeditor.getSourceTextArea();

        // Verify that the selection is restored.
        int selectionStart = Integer.parseInt(sourceTextArea.getDomProperty("selectionStart"));
        int selectionEnd = Integer.parseInt(sourceTextArea.getDomProperty("selectionEnd"));
        assertEquals("26", sourceTextArea.getDomProperty("value").substring(selectionStart, selectionEnd));

        // Verify that the restored selection is visible (inside the viewport).
        assertTrue(setup.getDriver().isVisible(sourceTextArea, 0, sourceTextArea.getSize().height / 2));

        sourceTextArea.sendKeys(Keys.PAGE_DOWN, Keys.PAGE_DOWN, Keys.UP, Keys.UP);
        sourceTextArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.HOME));

        // Switch back to WYSIWYG mode.
        ckeditor.getToolBar().toggleSourceMode();
        // Verify that the selection is restored.
        assertEquals("49", richTextArea.getSelectedText());
        // Verify that the restored selection is visible.
        // Note that we have to subtract 1 from the height because the floating toolbar is overlapping the text area.
        assertTrue(richTextArea.isVisible(0, richTextArea.getSize().height - 1));

        // Switch back to Source.
        richTextArea.sendKeys(Keys.DOWN);
        richTextArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.END));
        ckeditor.getToolBar().toggleSourceMode();
        sourceTextArea = ckeditor.getSourceTextArea();

        // Verify that the selection is restored.
        selectionStart = Integer.parseInt(sourceTextArea.getDomProperty("selectionStart"));
        selectionEnd = Integer.parseInt(sourceTextArea.getDomProperty("selectionEnd"));
        assertEquals("50", sourceTextArea.getDomProperty("value").substring(selectionStart, selectionEnd));

        // Verify that the restored selection is visible (inside the viewport).
        // Note that we have to subtract 7 from the height because the floating toolbar is overlapping the text area.
        assertTrue(setup.getDriver().isVisible(sourceTextArea, 0, sourceTextArea.getSize().height - 7));

        viewPage.cancel();
    }

    @Test
    @Order(8)
    void refreshOnRequiredRightsChange(TestUtils setup, TestReference testReference)
    {
        // Test that updating required rights refreshes the content.

        // Grant alice script right on this page to allow using the Velocity macro.
        setup.loginAsSuperAdmin();
        setup.setRights(testReference, null, "XWiki.alice", "script", true);
        setup.loginAndGotoPage("alice", "pa$$word", setup.getURL(testReference));

        // Enter in-place edit mode.
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();

        // Insert the Velocity macro. The macro placeholder should be displayed.
        MacroDialogEditModal macroEditModal = richTextArea.insertMacroWithRequiredParameters("/velocity", "Velocity");

        // check the behaviour of boolean parameters of macro.
        assertTrue(macroEditModal.getMacroParameterInput("wiki").isSelected());
        macroEditModal.setMacroContent("#set($discard = $NULL)");
        macroEditModal.setMacroParameterCheckbox("wiki", false);
        macroEditModal.clickSubmit();

        assertEquals("macro:velocity", richTextArea.getText());

        InformationPane informationPane = viewPage.openInformationDocExtraPane();

        RequiredRightsModal requiredRightsModal = informationPane.openRequiredRightsModal();
        requiredRightsModal.setEnforceRequiredRights(true);
        requiredRightsModal.clickSave(true);

        richTextArea.waitForContentRefresh();

        assertThat(richTextArea.getText(), startsWith("Failed to execute the [velocity] macro."));

        viewPage.save();

        assertTrue(viewPage.hasRequiredRightsWarning(true));

        requiredRightsModal = viewPage.openRequiredRightsModal();
        requiredRightsModal.setEnforcedRequiredRight("script");
        requiredRightsModal.clickSave(true);

        richTextArea.waitForContentRefresh();

        assertEquals("macro:velocity", richTextArea.getText());

        setup.getDriver().waitUntilCondition(driver -> !viewPage.hasRequiredRightsWarning(false));

        viewPage.cancel();
        WikiEditPage wikiEditPage = WikiEditPage.gotoPage(testReference);
        String content = wikiEditPage.getContent();
        assertEquals("""
            {{velocity wiki="false"}}
            #set($discard = $NULL)
            {{/velocity}}""", content);
        wikiEditPage.clickCancel();
    }

    @Test
    @Order(9)
    void editInplaceWithRequiredRightsEditWarning(TestUtils setup, TestReference testReference)
    {
        // Create a page as superadmin with a Velocity macro. Add some text before the Velocity macro to ensure that 
        // the cursor is initially not on the Velocity macro but on the plain text so we can directly change it later.
        setup.loginAsSuperAdmin();
        ViewPage viewPage = 
            setup.createPage(testReference, "Before\n\n{{velocity}}\nVelocity content\n{{/velocity}}", "");
        assertEquals("Before\nVelocity content", viewPage.getContent());

        // Login as alice and we should get a warning that editing the page may break things due to missing rights.
        setup.loginAndGotoPage("alice", "pa$$word", setup.getURL(testReference));
        InplaceEditablePage inplaceEditablePage = new InplaceEditablePage();
        inplaceEditablePage.edit();

        // Creating the page object waits until the modal is actually displayed.
        ForceEditLockModal forceEditLockModal = new ForceEditLockModal();
        assertEquals("Warning", forceEditLockModal.getTitle());
        assertThat(forceEditLockModal.getMessage(),
            containsString(
                "Editing this page may result in breakage because you are missing the following rights"));
        forceEditLockModal.clickOk();

        inplaceEditablePage.waitForInplaceEditor();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.sendKeys(Keys.END, " Edited content");
        inplaceEditablePage.saveAndView();

        // We should have an error message that the Velocity macro failed to execute.
        assertThat(inplaceEditablePage.getContent(), containsString(
            "Failed to execute the [velocity] macro."));
    }

    @Test
    @Order(10)
    void dropNonImageFile(TestUtils setup, TestReference testReference) throws Exception
    {
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        RichTextAreaElement richTextArea = new CKEditor("content").getRichTextArea();
        richTextArea.clear();
        richTextArea.sendKeys("Attachment: ");

        // Dropping a file that is not an image uploads it as an attachment and inserts a link to it.
        richTextArea.dropFile("/notes.txt");
        assertEquals("Attachment: notes.txt", richTextArea.getText());
        // Move the caret out of the inserted link to hide its balloon tool bar, which can cover the action buttons.
        richTextArea.sendKeys(Keys.HOME);
        viewPage.saveAndView();

        assertEquals("Attachment: notes.txt", viewPage.getContent());
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        assertTrue(attachmentsPane.attachmentExistsByFileName("notes.txt"));

        WikiEditPage wikiEditPage = WikiEditPage.gotoPage(testReference);
        assertEquals("Attachment: [[attach:notes.txt||target=\"_blank\"]]", wikiEditPage.getContent());
        wikiEditPage.clickCancel();
    }

    @Test
    @Order(11)
    void liveMacroRendering(TestUtils setup, TestReference testReference)
    {
        // A child page, so that the Children macro has something to display.
        setup.createPage(new DocumentReference("Child", testReference.getLastSpaceReference()), "", "Child Title");
        setup.gotoPage(testReference);

        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();
        richTextArea.sendKeys("children:");

        // Insert the macro from the Insert menu. Its output is rendered as soon as the macro is inserted.
        MacroDialogEditModal macroEditModal =
            ckeditor.getToolBar().insertOtherMacro().filterByText("Children", 1).clickSelect();
        macroEditModal.clickSubmit();
        richTextArea.waitUntilTextContains("Child Title");
        assertEquals("children:\nChild Title", richTextArea.getText());

        viewPage.cancel();
    }

    @Test
    @Order(12)
    void switchToSourcePreservesSelection(TestUtils setup, TestReference testReference)
    {
        String source = "first paragraph\n\n= The Heading Title =\n\n|=Name|=Value\n|alpha|beta gamma";
        setup.createPage(testReference, source, "");

        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();

        // Collapsed selection (caret) inside a paragraph word, at the start of the content.
        // Firefox keeps the Control key pressed until the end of the sendKeys call, so we send the shortcut alone.
        richTextArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.HOME));
        richTextArea.sendKeys(Keys.RIGHT, Keys.RIGHT, Keys.RIGHT);
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals(source, ckeditor.getSource());
        assertEquals(3, ckeditor.getSourceSelectionStart());
        assertEquals(3, ckeditor.getSourceSelectionEnd());
        ckeditor.getToolBar().toggleSourceMode();

        // A word selected in the heading, on the line below the paragraph.
        richTextArea.sendKeys(Keys.DOWN, Keys.HOME, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT,
            Keys.chord(Keys.SHIFT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT, Keys.RIGHT));
        assertEquals("Heading", richTextArea.getSelectedText());
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("Heading", ckeditor.getSourceSelectedText());
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("Heading", richTextArea.getSelectedText());

        // A word selected at the end of the last table cell, i.e. at the end of the content. We don't select the whole
        // cell value because the selection is then moved to the previous cell when switching back from Source
        // (XWIKI-23209: Switching to Source multiple times after selecting a cell value expands the selection to other
        // cells).
        // Control+End moves the caret after the table. Left moves it inside the last table cell, but browsers don't
        // agree on where: Firefox puts it before the last character of the cell value while Chrome puts it at the end
        // of the cell value. End moves it to the end of the cell value in both cases (whereas Right would move it back
        // after the table on Chrome).
        richTextArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.END));
        richTextArea.sendKeys(Keys.LEFT, Keys.END,
            Keys.chord(Keys.SHIFT, Keys.LEFT, Keys.LEFT, Keys.LEFT, Keys.LEFT, Keys.LEFT));
        assertEquals("gamma", richTextArea.getSelectedText());
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("gamma", ckeditor.getSourceSelectedText());
        ckeditor.getToolBar().toggleSourceMode();
        assertEquals("gamma", richTextArea.getSelectedText());

        viewPage.cancel();
    }

    @Test
    @Order(13)
    void editInplaceFromOldRevision(TestUtils setup, TestReference testReference)
    {
        // Start from a fresh page in order to know its revisions.
        setup.deletePage(testReference);
        setup.createPage(testReference, "old content", "old title");
        setup.createPage(testReference, "latest content", "latest title");

        setup.gotoPage(testReference, "view", "rev=1.1");
        InplaceEditablePage viewPage = new InplaceEditablePage();
        assertEquals("old title", viewPage.getDocumentTitle());
        assertTrue(viewPage.hasRestrictedModeWarning());

        // The in-place editor edits the latest version so the restricted mode warning doesn't apply anymore.
        viewPage.editInplace();
        assertEquals("latest title", viewPage.getDocumentTitle());
        assertFalse(viewPage.hasRestrictedModeWarning());

        viewPage.setDocumentTitle("updated title");
        viewPage.saveAndView();
        assertEquals("updated title", viewPage.getDocumentTitle());
        assertFalse(viewPage.hasRestrictedModeWarning());
    }

    @Test
    @Order(14)
    void editMacroWithTheModal(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, """
            before

            {{info title="Parent Info"}}
            **one**

            {{success title="Child Success"}}
            __two__
            {{/success}}

            //three//
            {{/info}}

            after""", "");

        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();

        // Change the title parameter and the macro content inline.
        // Firefox keeps the Control key pressed until the end of the sendKeys call, so we send the shortcut alone.
        richTextArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.HOME));
        richTextArea.sendKeys(Keys.DOWN, Keys.HOME, "The ", Keys.DOWN, Keys.END, ".1");

        // Edit the outer macro with the modal.
        MacroDialogEditModal macroEditModal = ckeditor.getBalloonToolBar().editMacro();
        assertEquals("The Parent Info", macroEditModal.getMacroParameter("title"));
        macroEditModal.setMacroParameter("title", "Modified Parent Info");
        macroEditModal.setMacroContent("""
            **one.1**

            {{success title="Child Success"}}
            --two--
            {{/success}}

            //three//""").clickSubmit();

        // The caret is now at the start of the macro title.
        richTextArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.SHIFT, Keys.RIGHT));
        richTextArea.sendKeys("Final");
        richTextArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.HOME));
        richTextArea.sendKeys(Keys.DOWN, Keys.DOWN, Keys.HOME, "zero ");

        viewPage.saveAndView();
        assertEquals("""
            before

            {{info title="Final Parent Info"}}
            **zero one.1**

            {{success title="Child Success"}}
            --two--
            {{/success}}

            //three//
            {{/info}}

            after""", WikiEditPage.gotoPage(testReference).getContent());
    }

    /**
     * Verify that the Children macro inserted while editing in place lists the child page, both in the editor and in
     * the saved page.
     * <ol>
     * <li>Create a child page, then edit its parent page in place with CKEditor.</li>
     * <li>Open Insert &gt; Other Macros, search for "Children" and select the Children macro.</li>
     * <li>Submit the macro dialog: the macro output, listing the child page, is rendered in the editor.</li>
     * <li>Click Save &amp; View.</li>
     * <li>Reload the page and check that the macro lists the child page.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Insert%20Children%20Macro">Manual test: Insert
     *     Children Macro</a>
     */
    @Test
    @Order(15)
    void insertChildrenMacro(TestUtils setup, TestReference testReference)
    {
        setup.createPage(new DocumentReference("Child", testReference.getLastSpaceReference()), "", "Child Title");
        setup.gotoPage(testReference);
        InplaceEditablePage viewPage = new InplaceEditablePage().editInplace();
        CKEditor ckeditor = new CKEditor("content");
        RichTextAreaElement richTextArea = ckeditor.getRichTextArea();
        richTextArea.clear();
        richTextArea.sendKeys("children:");

        MacroDialogEditModal macroEditModal =
            ckeditor.getToolBar().insertOtherMacro().filterByText("Children", 1).clickSelect();
        // The macro output is rendered as soon as the macro is inserted.
        macroEditModal.clickSubmit();
        richTextArea.waitUntilTextContains("Child Title");

        viewPage.saveAndView();

        // Reload the page to check the saved content. The children tree is loaded asynchronously, so we wait for the
        // child page title to be displayed.
        setup.gotoPage(testReference);
        ViewPage savedPage = new ViewPage();
        savedPage.waitUntilContent("Child Title");
        // The children tree ends with white space, that is not part of what the user sees.
        assertEquals("children:\nChild Title", savedPage.getContent().strip());
    }
}
