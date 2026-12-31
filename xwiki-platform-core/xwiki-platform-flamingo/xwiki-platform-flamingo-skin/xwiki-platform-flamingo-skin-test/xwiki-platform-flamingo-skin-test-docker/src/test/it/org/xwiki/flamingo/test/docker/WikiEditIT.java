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
package org.xwiki.flamingo.test.docker;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.flamingo.skin.test.po.EditConflictModal;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.ObjectPropertyReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.panels.test.po.DocumentInformationPanel;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.rest.model.jaxb.Property;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.CreatePagePage;
import org.xwiki.test.ui.po.DocumentSyntaxPicker;
import org.xwiki.test.ui.po.DocumentSyntaxPicker.SyntaxConversionConfirmationModal;
import org.xwiki.test.ui.po.InlinePage;
import org.xwiki.test.ui.po.LoginPage;
import org.xwiki.test.ui.po.ResubmissionPage;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.diff.Conflict;
import org.xwiki.test.ui.po.editor.ObjectEditPage;
import org.xwiki.test.ui.po.editor.ObjectEditPane;
import org.xwiki.test.ui.po.editor.PreviewEditPage;
import org.xwiki.test.ui.po.editor.WikiEditPage;

import static org.apache.commons.lang3.RandomStringUtils.secure;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the wiki edit UI.
 *
 * @version $Id$
 * @since 11.2RC1
 */
@UITest(
    // Required so that calls to TestUtils#setPropertyInXWikiCfg() can succeed.
    properties = {
        "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*:Test\\.XWikiConfigurationPageForTest"
    }
)
class WikiEditIT
{
    @BeforeAll
    void setup(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
    }

    @AfterEach
    void tearDown(TestUtils setup, LogCaptureConfiguration logCaptureConfiguration)
    {
        logCaptureConfiguration.registerExpected("Secret CSRF token verification failed");

        // Ensure remaining tabs are properly closed.
        if (setup.getDriver().getWindowHandles().size() > 1) {
            String currentTabHandle = setup.getCurrentTabHandle();

            for (String windowHandle : setup.getDriver().getWindowHandles()) {
                if (!windowHandle.equals(currentTabHandle)) {
                    setup.closeTab(windowHandle);
                }
            }
        }
    }

    /**
     * Test the ability to add edit comments and the ability to disable the edit comments feature, and verify.
     */
    @Test
    @Order(1)
    void showAndHideEditComments(TestUtils setup, TestReference reference) throws Exception
    {
        ViewPage vp = setup.gotoPage(reference);

        // Verify that the edit comment field is there and that we can type in it.
        WikiEditPage wep = vp.editWiki();
        wep.setEditComment("some comment");
        wep.clickCancel();

        // Verify that we can disable the edit comment field
        // (Test for XWIKI-2487: Hiding the edit comment field doesn't work)
        try {
            setup.setPropertyInXWikiCfg("xwiki.editcomment.hidden=1");
            vp = setup.gotoPage(reference);
            wep = vp.editWiki();
            assertFalse(wep.isEditCommentDisplayed());
        } finally {
            setup.setPropertyInXWikiCfg("xwiki.editcomment.hidden=0");
        }

        // Verify that disabling the version summary feature from Administration (Editing > Edit Mode,
        // "Enable Version Summaries" = No, i.e. the "editcomment" wiki preference) removes the field entirely.
        try {
            setup.setWikiPreference("editcomment", "0");
            vp = setup.gotoPage(reference);
            wep = vp.editWiki();
            assertFalse(wep.hasEditComment());
        } finally {
            setup.setWikiPreference("editcomment", "1");
        }
    }

    /**
     * Verify minor edit feature is working.
     */
    @Test
    @Order(2)
    void minorEdit(TestUtils setup, TestReference reference) throws Exception
    {
        setup.deletePage(reference);
        ViewPage vp = setup.gotoPage(reference);
        WikiEditPage wep = vp.editWiki();
        wep.setContent("version=1.1");

        // Save & Continue = minor edit.
        wep.clickSaveAndContinue();

        wep.setContent("version=1.2");
        wep.clickSaveAndContinue();

        wep.setContent("version=2.1");

        // Save & View = major edit
        wep.clickSaveAndView();

        // Verify that the revisions exists by navigating to it and by asserting its content
        setup.gotoPage(reference, "view", "rev=1.2");
        vp = new ViewPage();
        assertEquals("version=1.2", vp.getContent());

        setup.gotoPage(reference, "view", "rev=2.1");
        vp = new ViewPage();
        assertEquals("version=2.1", vp.getContent());

        wep = vp.editWiki();
        wep.setContent("version=2.2");
        wep.setMinorEdit(true);
        wep.clickSaveAndView();

        // Verify that the minor revision exists by navigating to it and by asserting its content
        setup.gotoPage(reference, "view", "rev=2.2");
        vp = new ViewPage();
        assertEquals("version=2.2", vp.getContent());

        try {
            // Verify that disabling the minor edit from preference hide it and prevent using it
            setup.setWikiPreference("minoredit", "0");
            wep = vp.editWiki();
            assertFalse(wep.hasMinorEdit());

            wep.setContent("version=3.1");
            wep.clickSaveAndContinue();

            setup.gotoPage(reference, "view", "rev=3.1");
            vp = new ViewPage();
            assertEquals("version=3.1", vp.getContent());
        } finally {
            setup.setWikiPreference("minoredit", "1");
        }
    }

    /**
     * Tests that users can completely remove the content from a document (make the document empty). In previous
     * versions (pre-1.5M2), removing all content in page had no effect. See XWIKI-1007.
     */
    @Test
    @Order(3)
    void emptyDocumentContentIsAllowed(TestUtils setup, TestReference reference)
    {
        setup.deletePage(reference);
        setup.createPage(reference, "this is some content", "EmptyContentAllowed");
        ViewPage vp = setup.gotoPage(reference);
        WikiEditPage wep = vp.editWiki();
        wep.setContent("");
        vp = wep.clickSaveAndView();
        assertNull(ExpectedConditions.alertIsPresent().apply(setup.getDriver()));
        assertEquals(-1, setup.getDriver().getCurrentUrl().indexOf("/edit/"));
        assertEquals("", vp.getContent());
    }

    @Test
    @Order(4)
    void emptyLineAndSpaceCharactersBeforeSectionTitleIsNotRemoved(TestUtils setup, TestReference reference)
    {
        setup.deletePage(reference);
        String content = "\n== Section ==\n\ntext";
        setup.createPage(reference, content, "Empty Line is not removed");
        ViewPage vp = setup.gotoPage(reference);
        WikiEditPage wep = vp.editWiki();
        assertEquals(content, wep.getExactContent());
    }

    @Test
    @Order(5)
    void editWikiFormattingToolbarButtons(TestUtils setup, TestReference reference)
    {
        testToolBarButton(setup, reference, "Bold", "**%s**", "Text in Bold");
        testToolBarButton(setup, reference, "Italics", "//%s//", "Text in Italics");
        testToolBarButton(setup, reference, "Underline", "__%s__", "Text in Underline");
        testToolBarButton(setup, reference, "Internal Link", "[[%s]]", "Link Example");
        testToolBarButton(setup, reference, "Horizontal ruler", "\n----\n", "");
        testToolBarButton(setup, reference, "Attached Image", "[[image:%s]]", "example.jpg");

        // Bold applied from the toolbar is rendered in bold once saved, on a nested and on a terminal page.
        DocumentReference terminalReference = new DocumentReference("Terminal", reference.getLastSpaceReference());
        for (DocumentReference pageReference : List.of(reference, terminalReference)) {
            setup.deletePage(pageReference);
            WikiEditPage wikiEditPage = WikiEditPage.gotoPage(pageReference);
            wikiEditPage.sendKeys("Some bold text");
            wikiEditPage.sendKeysWithAction(Keys.SHIFT, Keys.HOME);
            wikiEditPage.clickToolbarButton("Bold");
            assertEquals("**Some bold text**", wikiEditPage.getExactContent());
            ViewPage viewPage = wikiEditPage.clickSaveAndView();
            assertEquals(List.of("Some bold text"), viewPage.getBoldTexts());
        }
    }

    /**
     * Tests that the specified tool bar button works.
     *
     * @param buttonTitle the title of a tool bar button
     * @param format the format of the text inserted by the specified button
     * @param defaultText the default text inserted if there's no text selected in the text area
     */
    private void testToolBarButton(TestUtils setup, TestReference reference, String buttonTitle,
        String format, String defaultText)
    {
        ViewPage vp = setup.gotoPage(reference);
        WikiEditPage wikiEditPage = vp.editWiki();
        wikiEditPage.clearContent();
        wikiEditPage.sendKeys("a");
        wikiEditPage.clickToolbarButton(buttonTitle);
        // Type b and c on two different lines and move the caret after b.
        wikiEditPage.sendKeys("b", Keys.ENTER, "c", Keys.ARROW_LEFT, Keys.ARROW_LEFT);
        wikiEditPage.clickToolbarButton(buttonTitle);
        // Move the caret after c, type d and e, then select d.
        wikiEditPage.sendKeys(Keys.PAGE_DOWN, Keys.END, "de", Keys.ARROW_LEFT);
        wikiEditPage.sendKeysWithAction(Keys.SHIFT, Keys.ARROW_LEFT);
        wikiEditPage.clickToolbarButton(buttonTitle);
        wikiEditPage = new WikiEditPage();
        if (defaultText.isEmpty()) {
            assertEquals("a" + format + "b" + format + "\nc" + format + "de", wikiEditPage.getExactContent());
        } else {
            assertEquals(
                String.format("a" + format + "b" + format + "\nc" + format + "e", defaultText, defaultText, "d"),
                wikiEditPage.getExactContent());
        }
    }

    /**
     * Ensure that the Save&View displays a "Saved" message and that the form is disabled before loading the new
     * page.
     */
    @Test
    @Order(6)
    void saveAndFormManipulation(TestUtils setup, TestReference reference)
    {
        setup.deletePage(reference);
        ViewPage viewPage = setup.gotoPage(reference);
        WikiEditPage editWiki = viewPage.editWiki();

        // Change the default timeout of done event so that we can see it.
        setup.getDriver()
            .executeJavascript("XWiki.widgets.Notification.prototype.defaultOptions.done.timeout = 30");

        // For new timeouts to be taken into account, we need to reset the listeners.
        // First, we stop observing the save event, and that removes the existing listeners
        setup.getDriver()
            .executeJavascript("document.stopObserving('xwiki:actions:save')");
        // Then, we create back the AjaxSaveAndContinue instance with the right timeout, and also override
        // maybeRedirect to prevent actual page navigation so we can check the UI state after save.
        // Note: Firefox 125+ only shows the beforeunload dialog for synchronous user-gesture-triggered
        // navigation, not for async AJAX-triggered navigation, so the beforeunload dialog approach is unreliable,
        // which is why we cannot use it here (FTR we used to use it).
        setup.getDriver().executeJavascript(
            "var saveAndContinue = new XWiki.actionButtons.AjaxSaveAndContinue();"
                + "saveAndContinue.maybeRedirect = function(isContinue) { return true; };");

        editWiki.clickSaveAndView(false);

        // Check that the saving message is displayed.
        editWiki.waitForNotificationSuccessMessage("Saved");
        // The form should remain disabled since we normally should be driven to another page.
        assertFalse(editWiki.isEnabled());

        // Go back to the editor to reset the status
        viewPage = setup.gotoPage(reference);
        editWiki = viewPage.editWiki();

        editWiki.clickSaveAndContinue(true);
        // After a save&continue the form remains enabled
        assertTrue(editWiki.isEnabled());
        editWiki.clickSaveAndView();

        // Ensure the reload lead to the right page
        assertEquals(setup.getURL(reference, "view", ""), setup.getDriver().getCurrentUrl() + "WebHome");
    }

    /**
     * Replace the CSRF token sent by the edit form with an invalid value, so that the server rejects the next request.
     */
    private void tamperCSRFToken(TestUtils setup)
    {
        setup.getDriver().executeJavascript(
            "document.querySelectorAll('input[name=form_token]').forEach(input => input.value = 'invalid');");
    }

    @Test
    @Order(7)
    void allowForceSaveWhenCSRFIssue(TestUtils setup, TestReference testReference)
    {
        try {
            setup.createPage(testReference, "", testReference.getLastSpaceReference().getName());

            WikiEditPage editWiki = setup.gotoPage(testReference).editWiki();

            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);

            editWiki.setContent("Some content 42");
            editWiki.clickSaveAndContinue(false);
            assertTrue(editWiki.isCSRFWarningDisplayed());

            // check that after a cancel we can still edit
            editWiki.clickCancelCSRFWarningButton();
            editWiki.setContent("Another content 42");
            editWiki.clickSaveAndContinue(false);

            // check that the warning is still displayed after a cancel
            assertTrue(editWiki.isCSRFWarningDisplayed());
            assertTrue(editWiki.hasForceSaveCSRFButton());
            editWiki.clickForceSaveCSRFButton();
            editWiki.waitForNotificationSuccessMessage("Saved");

            // reload the editor and check the change have been saved
            editWiki = setup.gotoPage(testReference).editWiki();
            assertEquals("Another content 42", editWiki.getContent());

            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);

            editWiki.setContent("Foo bar");

            // check with save and view
            editWiki.clickSaveAndView(false);
            assertTrue(editWiki.isCSRFWarningDisplayed());
            ViewPage viewPage = editWiki.clickForceSaveAndViewCSRFButton();
            assertEquals("Foo bar", viewPage.getContent());

            // check with preview
            editWiki = setup.gotoPage(testReference).editWiki();
            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);
            editWiki.setContent("Preview test & cancel");
            editWiki.getPreviewButton().click();
            ResubmissionPage resubmissionPage = new ResubmissionPage();
            assertTrue(resubmissionPage.isOnResubmissionPage());
            assertTrue(resubmissionPage.requestCanBeResubmitted());

            // check cancelling: it leads back to the page in view mode without any change
            resubmissionPage.cancel();
            viewPage = new ViewPage();
            assertEquals(testReference.getLastSpaceReference().getName(), viewPage.getDocumentTitle());
            assertEquals("Foo bar", viewPage.getContent());

            editWiki = setup.gotoPage(testReference).editWiki();
            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);
            editWiki.setContent("Preview test & back to editor");
            editWiki.getPreviewButton().click();
            resubmissionPage = new ResubmissionPage();
            assertTrue(resubmissionPage.isOnResubmissionPage());
            assertTrue(resubmissionPage.requestCanBeResubmitted());
            // check resubmit and go back to editor
            resubmissionPage.resubmit();
            PreviewEditPage previewEditPage = new PreviewEditPage(editWiki);
            assertEquals("Preview test & back to editor", previewEditPage.getContent());
            editWiki = (WikiEditPage) previewEditPage.clickBackToEdit();
            assertEquals("Preview test & back to editor", editWiki.getContent());
            editWiki.setContent("Foo bar 2");
            // Ensure we can now save.
            viewPage = editWiki.clickSaveAndView();
            assertEquals("Foo bar 2", viewPage.getContent());

            editWiki = setup.gotoPage(testReference).editWiki();
            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);
            editWiki.setContent("Preview test & save&continue");
            editWiki.getPreviewButton().click();
            resubmissionPage = new ResubmissionPage();
            assertTrue(resubmissionPage.isOnResubmissionPage());
            assertTrue(resubmissionPage.requestCanBeResubmitted());
            // check resubmit and save and continue: it should led back to the editor with the saved changes
            resubmissionPage.resubmit();
            previewEditPage = new PreviewEditPage(editWiki);
            assertEquals("Preview test & save&continue", previewEditPage.getContent());
            setup.getDriver().addPageNotYetReloadedMarker();
            previewEditPage.clickSaveAndContinue(false);
            setup.getDriver().waitUntilPageIsReloaded();
            editWiki = new WikiEditPage();
            assertEquals("Preview test & save&continue", editWiki.getContent());
            viewPage = setup.gotoPage(testReference);
            assertEquals("Preview test & save&continue", viewPage.getContent());

            editWiki = setup.gotoPage(testReference).editWiki();
            // we invalidate the token sent by the editor
            tamperCSRFToken(setup);
            editWiki.setContent("Preview test & save&view");
            editWiki.getPreviewButton().click();
            resubmissionPage = new ResubmissionPage();
            assertTrue(resubmissionPage.isOnResubmissionPage());
            assertTrue(resubmissionPage.requestCanBeResubmitted());
            // check resubmit and save and view
            resubmissionPage.resubmit();
            previewEditPage = new PreviewEditPage(editWiki);
            assertEquals("Preview test & save&view", previewEditPage.getContent());
            viewPage = previewEditPage.clickSaveAndView();
            assertEquals("Preview test & save&view", viewPage.getContent());
        } finally {
            // Ensure to have the proper secret token for further tests.
            setup.recacheSecretToken();
        }
    }

    /**
     * A complete scenario of edit with conflicts, manipulating the merging conflict window.
     * The following scenario is performed by doing edition of the same document in two tabs:
     *   1. Edit same line, save&continue, ensure the merge conflict window appears,
     *      Save with fixing merge conflict by merging and using current changes
     *   2. Edit another line, Save & view and ensure the automatic merge is transparent for the user when there's
     *      no conflict.
     *   3. Edit first line to create another conflict on a not refreshed editor, check that the force save and merge
     *      save diffs are different, verify manipulating diffs, submit reload of the editor
     *   4. Edit different places, save&continue, ensure the automatic merge is performed and the editor is reloaded
     *      with fresh content.
     *   5. Create another conflict, Save&Continue, fix by forcing save. The page is saved again while choosing, so
     *      the conflict window appears again and the save is forced again.
     *   6. Create multiple conflicts and solve them with custom fixes.
     */
    @Test
    @Order(8)
    void editWithConflict(TestUtils setup, TestReference testReference) throws Exception
    {
        // Fixture
        String title = testReference.getLastSpaceReference().getName();
        setup.deletePage(testReference);
        ViewPage vp = setup.createPage(testReference, "", title);

        // Prepare the two tabs
        String firstTabHandle = setup.getCurrentTabHandle();
        WikiEditPage wikiEditPageTab1 = vp.editWiki();
        String secondTabHandle = setup.openLinkInTab(By.linkText(title), firstTabHandle);

        // Step 1: Edit same lines and fix conflict by merging
        setup.switchTab(secondTabHandle);
        ViewPage viewPage = new ViewPage();
        WikiEditPage wikiEditPageTab2 = viewPage.editWiki();
        wikiEditPageTab2.setContent("A first edit from a tab.");
        wikiEditPageTab2.clickSaveAndView();
        // Tab2 = A first edit from a tab.

        setup.switchTab(firstTabHandle);
        setup.getDriver().addPageNotYetReloadedMarker();
        wikiEditPageTab1.setContent("A second edit from another tab.");
        wikiEditPageTab1.clickSaveAndContinue(false);

        EditConflictModal editConflictModal = new EditConflictModal();
        assertTrue(editConflictModal.isDisplayed());
        assertEquals(EditConflictModal.ConflictChoice.MERGE, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.MERGED, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList("@@ -1,1 +1,1 @@",
            "-A <del>fir</del>s<del>t</del> edit from a tab.",
            "+A s<ins>econd</ins> edit from a<ins>nother</ins> tab."),
            editConflictModal.getDiff().getDiff("Content"));
        editConflictModal.submitCurrentChoice(true);
        setup.getDriver().waitUntilPageIsReloaded();
        // Tab1 = A second edit from another tab.

        // Check that merge with save&continue indeed save the content
        setup.gotoPage(testReference);
        viewPage = new ViewPage();
        assertEquals("A second edit from another tab.", viewPage.getContent());
        wikiEditPageTab1 = viewPage.editWiki();

        // Step 2: Edit another line and save&view, an automatic merge should occur
        setup.switchTab(secondTabHandle);
        wikiEditPageTab2 = new ViewPage().editWiki();
        assertEquals("A second edit from another tab.", wikiEditPageTab2.getExactContent());
        wikiEditPageTab2.setContent("A second edit from another tab.\nA new line.");
        wikiEditPageTab2.clickSaveAndContinue();
        // Tab2 = "A second edit from another tab.\nA new line."

        // The merge should be automatic.
        setup.switchTab(firstTabHandle);
        wikiEditPageTab1.setContent("A second edit from another tab.\nAnother line.");
        viewPage = wikiEditPageTab1.clickSaveAndView();
        assertEquals("A second edit from another tab.\nAnother line.\nA new line.", viewPage.getContent());
        // Tab1 = "A second edit from another tab.\nAnother line.\nA new line."

        // Step 3: Create another conflict, check the different diffs and discard changes (reload the editor)
        wikiEditPageTab1 = viewPage.editWiki();
        wikiEditPageTab1.setContent("A third edit from another tab.\nAnother line.\nYet another line.");
        wikiEditPageTab1.clickSaveAndContinue();
        // Tab1 = "A third edit from another tab.\nAnother line.\nYet another line."

        setup.switchTab(secondTabHandle);
        // the page will be reloaded by choice
        setup.getDriver().addPageNotYetReloadedMarker();
        wikiEditPageTab2.setContent("A fourth edit from second tab.\nAnother line.");
        wikiEditPageTab2.clickSaveAndView(false);

        editConflictModal = new EditConflictModal();
        assertTrue(editConflictModal.isDisplayed());
        assertEquals(EditConflictModal.ConflictChoice.MERGE, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.MERGED, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList("@@ -1,3 +1,2 @@",
            "-A th<del>ird</del> edit from <del>anoth</del>e<del>r</del> tab.",
            "+A <ins>four</ins>th edit from <ins>s</ins>e<ins>cond</ins> tab.",
            " Another line.",
            "-Yet another line."),
            editConflictModal.getDiff().getDiff("Content"));

        // Check that the custom choice diff is the same, but we cannot change the versions, and one conflict
        // is displayed
        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.CUSTOM);
        assertEquals(EditConflictModal.ConflictChoice.CUSTOM, editConflictModal.getCurrentChoice());
        assertFalse(editConflictModal.isPreviewDiffOptionsAvailable());
        assertEquals(Arrays.asList("@@ -1,1 +1,1 @@",
            "-A th<del>ird</del> edit from <del>anoth</del>e<del>r</del> tab.",
            "+A <ins>four</ins>th edit from <ins>s</ins>e<ins>cond</ins> tab.",
            "[Conflict Resolution]",
            "@@ -2,2 +2,1 @@",
            " Another line.",
            "-Yet another line."),
            editConflictModal.getDiff().getDiff("Content"));
        assertEquals(1, editConflictModal.getDiff().getConflicts("Content").size());

        // Check that the forceSave diff is not the same as the merge diff
        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.OVERRIDE);
        assertEquals(EditConflictModal.ConflictChoice.OVERRIDE, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.CURRENT, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList(
            "@@ -1,3 +1,2 @@",
            "-A th<del>ird</del> edit from <del>anoth</del>e<del>r</del> tab.",
            "+A <ins>four</ins>th edit from <ins>s</ins>e<ins>cond</ins> tab.",
            " Another line.",
            "-Yet another line."),
            editConflictModal.getDiff().getDiff("Content"));

        // Check the reload diff
        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.RELOAD);
        assertEquals(EditConflictModal.ConflictChoice.RELOAD, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.CURRENT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList(
            "@@ -1,2 +1,3 @@",
            "-A <del>four</del>th edit from <del>seco</del>n<del>d</del> tab.",
            "+A th<ins>ird</ins> edit from <ins>a</ins>n<ins>other</ins> tab.",
            " Another line.",
            "+Yet another line."),
            editConflictModal.getDiff().getDiff("Content"));

        // check that changing the diff independently from the choice works and doesn't change the choice made
        editConflictModal = editConflictModal.changeDiff(EditConflictModal.AvailableDiffVersions.PREVIOUS,
            EditConflictModal.AvailableDiffVersions.NEXT);
        assertEquals(EditConflictModal.ConflictChoice.RELOAD, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.PREVIOUS, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList(
            "@@ -1,2 +1,3 @@",
            "-A second edit from another tab.",
            "-A new line.",
            "+A third edit from another tab.",
            "+Another line.",
            "+Yet another line."),
            editConflictModal.getDiff().getDiff("Content"));
        // reload the editor
        editConflictModal.submitCurrentChoice(false);
        setup.getDriver().waitUntilPageIsReloaded();
        wikiEditPageTab2 = new WikiEditPage();
        assertEquals("A third edit from another tab.\nAnother line.\nYet another line.",
            wikiEditPageTab2.getContent());
        // Tab2 = "A third edit from another tab.\nAnother line.\nYet another line."

        // Step 4: Edit different places, ensure the automatic merge is performed and the editor refreshed
        setup.switchTab(firstTabHandle);
        wikiEditPageTab1.setContent("A third edit from another tab.\nAnother line."
            + "\nYet another line with other few changes.");
        wikiEditPageTab1.clickSaveAndContinue();
        // Tab1 = "A third edit from another tab.\nAnother line.\nYet another line with other few changes."

        setup.switchTab(secondTabHandle);
        // The editor will be reloaded because of the merge
        setup.getDriver().addPageNotYetReloadedMarker();
        wikiEditPageTab2.setContent("A fourth edit from another tab.\nAnother line.\nYet another line.");
        wikiEditPageTab2.clickSaveAndContinue(false);
        setup.getDriver().waitUntilPageIsReloaded();
        wikiEditPageTab2 = new WikiEditPage();
        assertEquals("A fourth edit from another tab.\nAnother line.\nYet another line with other few changes.",
            wikiEditPageTab2.getContent());
        // Tab2 = "A fourth edit from another tab.\nAnother line.\nYet another line with other few changes."

        // Step 5: Create a conflict, force save, ensure the data are saved
        wikiEditPageTab2.setContent("A fourth edit from another tab.\nAnother line."
            + "\nYet another line with other few changes.\nAnd again a new line");
        wikiEditPageTab2.clickSaveAndContinue();
        // Tab2 = "A fourth edit from another tab.\nAnother line."
        //                + "\nYet another line with other few changes.\nAnd again a new line"
        setup.switchTab(firstTabHandle);
        wikiEditPageTab1.setContent("A fifth edit from another tab.\nAnother line."
            + "\nYet another line with other few changes.");
        wikiEditPageTab1.clickSaveAndContinue(false);

        editConflictModal = new EditConflictModal();
        assertTrue(editConflictModal.isDisplayed());
        assertEquals(EditConflictModal.ConflictChoice.MERGE, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.MERGED, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList("@@ -1,4 +1,4 @@",
            "-A f<del>our</del>th edit from another tab.",
            "+A f<ins>if</ins>th edit from another tab.",
            " Another line.",
            " Yet another line with other few changes.",
            " And again a new line"), editConflictModal.getDiff().getDiff("Content"));

        // Choose force save
        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.OVERRIDE);
        assertEquals(EditConflictModal.ConflictChoice.OVERRIDE, editConflictModal.getCurrentChoice());
        assertEquals(EditConflictModal.AvailableDiffVersions.NEXT, editConflictModal.getOriginalDiffVersion());
        assertEquals(EditConflictModal.AvailableDiffVersions.CURRENT, editConflictModal.getRevisedDiffVersion());
        assertEquals(Arrays.asList("@@ -1,4 +1,3 @@",
            "-A f<del>our</del>th edit from another tab.",
            "+A f<ins>if</ins>th edit from another tab.",
            " Another line.",
            " Yet another line with other few changes.",
            "-And again a new line"),
            editConflictModal.getDiff().getDiff("Content"));

        // The page is saved again while the user decides: the decision doesn't cover these changes, so the user has
        // to decide again.
        setup.rest().savePage(testReference, "A sixth edit from somewhere else.\nAnother line."
            + "\nYet another line with other few changes.\nAnd again a new line", title);
        editConflictModal.submitCurrentChoice(false);
        editConflictModal = new EditConflictModal();
        assertTrue(editConflictModal.isDisplayed());
        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.OVERRIDE);
        editConflictModal.submitCurrentChoice(true);
        // The content should remain the same in the editor
        assertEquals("A fifth edit from another tab.\nAnother line."
            + "\nYet another line with other few changes.", wikiEditPageTab1.getExactContent());
        // It should have been saved.
        viewPage = setup.gotoPage(testReference);
        // mitigate the flicker: this should be removed when XWIKI-16406 is fixed.
        setup.getDriver().navigate().refresh();
        viewPage = new ViewPage();
        assertEquals("A fifth edit from another tab.\nAnother line."
            + "\nYet another line with other few changes.", viewPage.getContent());
        // Tab1 = "A fifth edit from another tab.\nAnother line."
        //                + "\nYet another line with other few changes."

        // Step6: Create 2 conflicts, fix with custom decisions: the first one with a custom value,
        // the second one by taking the next value.
        wikiEditPageTab1 = viewPage.editWiki();
        wikiEditPageTab1.setContent(
              "First line."
            + "\nSecond line."
            + "\nThird line."
            + "\nFourth line."
            + "\nFifth line."
            + "\nSeventh line.");
        wikiEditPageTab1.clickSaveAndContinue();

        setup.switchTab(secondTabHandle);
        wikiEditPageTab2 = setup.gotoPage(testReference).editWiki();
        wikiEditPageTab2.setContent(
              "First line."
            + "\nLine N°2"
            + "\nThird line."
            + "\nFifth line."
            + "\nSixth line."
            + "\nSeventh line.");
        wikiEditPageTab2.clickSaveAndView();

        setup.switchTab(firstTabHandle);
        wikiEditPageTab1 = new WikiEditPage();
        // The editor will be reloaded because of the merge
        setup.getDriver().addPageNotYetReloadedMarker();

        wikiEditPageTab1.setContent(
              "First line."
            + "\n<script>alert('Second line.')</script>"
            + "\nLine N°4"
            + "\nFifth line."
            + "\n6th line."
            + "\nSeventh line."
        );
        wikiEditPageTab1.clickSaveAndContinue(false);

        editConflictModal = new EditConflictModal();
        assertTrue(editConflictModal.isDisplayed());
        assertEquals(EditConflictModal.ConflictChoice.MERGE, editConflictModal.getCurrentChoice());
        assertEquals(Arrays.asList("@@ -1,6 +1,6 @@",
            " First line.",
            "-<del>L</del>i<del>n</del>e <del>N°2</del>",
            "-<del>Th</del>i<del>rd li</del>ne<del>.</del>",
            "+<ins>&lt;scr</ins>i<ins>pt&gt;al</ins>e<ins>rt('Second</ins> <ins>line.')&lt;/script&gt;</ins>",
            "+<ins>L</ins>ine<ins> N°4</ins>",
            " Fifth line.",
            "-<del>Six</del>th line.",
            "+<ins>6</ins>th line.",
            " Seventh line."
            ),
            editConflictModal.getDiff().getDiff("Content"));

        editConflictModal = editConflictModal.makeChoice(EditConflictModal.ConflictChoice.CUSTOM);
        assertEquals(Arrays.asList("@@ -1,1 +1,1 @@",
            " First line.",
            "@@ -2,2 +2,2 @@",
            "-<del>L</del>i<del>n</del>e <del>N°2</del>",
            "-<del>Th</del>i<del>rd li</del>ne<del>.</del>",
            "+<ins>&lt;scr</ins>i<ins>pt&gt;al</ins>e<ins>rt('Second</ins> <ins>line.')&lt;/script&gt;</ins>",
            "+<ins>L</ins>ine<ins> N°4</ins>",
            "[Conflict Resolution]",
            "@@ -4,1 +4,1 @@",
            " Fifth line.",
            "@@ -5,1 +5,1 @@",
            "-<del>Six</del>th line.",
            "+<ins>6</ins>th line.",
            "[Conflict Resolution]",
            "@@ -6,1 +6,1 @@",
            " Seventh line."
            ),
            editConflictModal.getDiff().getDiff("Content"));
        List<Conflict> conflicts = editConflictModal.getDiff().getConflicts("Content");
        assertEquals(2, conflicts.size());

        Conflict conflict = conflicts.get(0);

        assertEquals(Conflict.DecisionType.CURRENT, conflict.getCurrentDecision());
        assertFalse(conflict.isDecisionChangeEmpty());
        assertEquals("<script>alert('Second line.')</script>\nLine N°4", conflict.getDecisionChange());
        conflict.setDecision(Conflict.DecisionType.PREVIOUS);
        assertFalse(conflict.isDecisionChangeEmpty());
        assertEquals("Second line.\nThird line.", conflict.getDecisionChange());
        conflict.setDecision(Conflict.DecisionType.NEXT);
        assertFalse(conflict.isDecisionChangeEmpty());
        assertEquals("Line N°2\nThird line.", conflict.getDecisionChange());
        conflict.setCustomValue("Another completely different change for the second line."
            + "\nAnother line with small changes."
            + "\nAnother edit from the second tab.");

        conflict = conflicts.get(1);
        assertEquals(Conflict.DecisionType.CURRENT, conflict.getCurrentDecision());
        assertFalse(conflict.isDecisionChangeEmpty());
        assertEquals("6th line.", conflict.getDecisionChange());
        conflict.setDecision(Conflict.DecisionType.NEXT);
        assertFalse(conflict.isDecisionChangeEmpty());
        assertEquals("Sixth line.", conflict.getDecisionChange());
        conflict.setDecision(Conflict.DecisionType.PREVIOUS);
        assertTrue(conflict.isDecisionChangeEmpty());

        // Current choices:
        // Custom value with 3 lines, for first conflict
        // And previous version, for second conflict.
        editConflictModal.submitCurrentChoice(true);
        setup.getDriver().waitUntilPageIsReloaded();

        wikiEditPageTab1 = new WikiEditPage();
        assertEquals("First line."
            + "\nAnother completely different change for the second line."
            + "\nAnother line with small changes."
            + "\nAnother edit from the second tab."
            + "\nFifth line."
            + "\nSeventh line.", wikiEditPageTab1.getExactContent());

        viewPage = setup.gotoPage(testReference);
        assertEquals("First line."
            + "\nAnother completely different change for the second line."
            + "\nAnother line with small changes."
            + "\nAnother edit from the second tab."
            + "\nFifth line."
            + "\nSeventh line.", viewPage.getContent());

        // We don't want to put that in a finally, because in case of problem on second tab, we might lose the context,
        // and create a selenium error by trying to get a screenshot on a closed tab.
        // We rely on the afterAll method which should properly close the tab for this.
        setup.closeTab(secondTabHandle);
    }

    /**
     * Ensure that document can be created with very long titles with more than 768 characters.
     */
    @Test
    @Order(9)
    void createDocumentLongTitle(TestUtils setup, TestReference reference)
    {
        String spaceName1 = "Company Presentation Events";
        String spaceName2 = "Presentation from 10 december 2015 at the Fourth edition of the International Conference for "
            + "the Environmental Responsibility (ICER 2015)";
        String documentName =
            "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development "
                + "Intervention from the President of the Interdisciplinary Commission for Responsible Development";

        SpaceReference spaceReference = new SpaceReference(reference.getWikiReference().getName(),
            Arrays.asList(spaceName1, spaceName2));
        DocumentReference documentReference = new DocumentReference(documentName, spaceReference);
        setup.gotoPage(documentReference, "create", "template=");
        CreatePagePage createPagePage = new CreatePagePage();
        createPagePage.waitForErrorMessage();
        assertTrue(createPagePage.getErrorMessage()
            .contains("The full path of the page you want to create is too long"));
    }

    /*
     * Test that a user who leave the editor by clicking on a link and come back won't have a conflict modal.
     */
    @Test
    @Order(10)
    void editLeaveAndBack(TestUtils setup, TestReference testReference) throws InterruptedException
    {
        setup.deletePage(testReference);
        WikiEditPage wikiEditPage = setup.gotoPage(testReference).editWiki();
        wikiEditPage.setContent("First edit");
        wikiEditPage.clickSaveAndContinue();

        // Simple way, just by going to the view page after a save and going back to edit
        setup.gotoPage(testReference);
        setup.getDriver().navigate().back();
        wikiEditPage = new WikiEditPage();
        wikiEditPage.setContent("Second edit");
        ViewPage viewPage = wikiEditPage.clickSaveAndView();
        assertEquals("Second edit", viewPage.getContent());

        // Complex way: Save&Continue first, then forget an edit and move on.
        // Come back to check the unsaved changes are still there and can be saved.
        wikiEditPage = viewPage.editWiki();
        wikiEditPage.setContent("third edit");
        wikiEditPage.clickSaveAndContinue();
        // We set the content without saving.
        wikiEditPage.setContent("fourth edit");

        viewPage = setup.gotoPage(testReference);

        // view page -> wiki editor
        setup.getDriver().navigate().back();

        wikiEditPage = new WikiEditPage();
        assertEquals("fourth edit", wikiEditPage.getExactContent());
        viewPage = wikiEditPage.clickSaveAndView();
        assertEquals("fourth edit", viewPage.getContent());
    }

    @Test
    @Order(11)
    void editTitle768Characters(TestUtils setup, TestReference testReference)
    {
        setup.deletePage(testReference);

        // Title of 800 characters.
        String veryLongTitle = "Hodor. Hodor hodor, hodor. Hodor hodor hodor hodor hodor. Hodor. Hodor! "
            + "Hodor hodor, hodor; hodor hodor hodor. Hodor. Hodor hodor; hodor hodor - hodor, hodor, hodor hodor. "
            + "Hodor, hodor. Hodor. Hodor, hodor hodor hodor; hodor hodor; hodor hodor hodor! Hodor hodor HODOR! "
            + "Hodor. Hodor hodor, hodor. Hodor hodor hodor hodor hodor. Hodor. Hodor! Hodor hodor, hodor; hodor "
            + "hodor hodor. Hodor. Hodor hodor; hodor hodor - hodor, hodor, hodor hodor. Hodor, hodor. Hodor. "
            + "Hodor, hodor hodor hodor; hodor hodor; hodor hodor hodor! Hodor hodor HODOR! Hodor. Hodor hodor, hodor. "
            + "Hodor hodor hodor hodor hodor. Hodor. Hodor! Hodor hodor, hodor; hodor hodor hodor. Hodor. "
            + "Hodor hodor; hodor hodor - hodor, hodor, hodor hodor. Hodor, hodor. Hodor. Hodor, hodor hodor hodor "
            + "hodor hodor hodor hodor hodor Hodor hodor!";

        // The title input is limited to the size of the database column storing the title (768 characters), so
        // that users can't enter a title that would fail to be saved.
        String truncatedTitle = veryLongTitle.substring(0, 768);

        // Try with save and continue.
        WikiEditPage wikiEditPage = setup.gotoPage(testReference).editWiki();
        wikiEditPage.setTitle(veryLongTitle);
        assertEquals(truncatedTitle, wikiEditPage.getTitle());
        wikiEditPage.clickSaveAndContinue();

        // Try with save and view.
        String otherVeryLongTitle = "Lorem Ipsum " + veryLongTitle;
        String otherTruncatedTitle = otherVeryLongTitle.substring(0, 768);
        wikiEditPage.setTitle(otherVeryLongTitle);
        assertEquals(otherTruncatedTitle, wikiEditPage.getTitle());
        ViewPage viewPage = wikiEditPage.clickSaveAndView();
        assertEquals(otherTruncatedTitle, viewPage.getDocumentTitle());
    }

    @Test
    @Order(12)
    void switchSyntaxFromWikiEditMode(TestUtils setup, TestReference testReference) throws Exception
    {
        // Fixture: enable the XHTML syntax.
        setup.addObject("Rendering", "RenderingConfig", "Rendering.RenderingConfigClass",
            "disabledSyntaxes", "plain/1.0,xdom+xml/current,xwiki/2.0,xhtml/5,html/5.0");
        setup.deletePage(testReference);

        String pageContent = "== First heading ==\n"
            + "\n"
            + "Paragraph containing some **bold content**.\n"
            + "\n"
            // Add a macro to make sure that rendering transformations are not executed on syntax conversion.
            + "{{toc/}}";
        setup.createPage(testReference, pageContent, "Test page");

        // Add some meta data to the page in order to verify that it is updated.
        setup.addClassProperty(testReference, "description", "TextArea");
        setup.addClassProperty(testReference, "code", "TextArea");
        setup.updateClassProperty(testReference, "description_contenttype", "FullyRenderedText", "code_contenttype",
            "VelocityCode");
        String className = setup.serializeReference(testReference.getLocalDocumentReference());
        setup.addObject(testReference, className, "description", "one **two** three", "code", "a//b//c");

        // Create a page translation in order to verify that it is also updated.
        setup.setWikiPreference("multilingual", "true");
        setup.setWikiPreference("languages", "en,fr");
        DocumentReference testReferenceFR = new DocumentReference(testReference, Locale.FRENCH);
        setup.createPage(testReferenceFR, "c'est ma //page// de test", "Page de test");

        try {
            // Test that we can switch the syntax from the Wiki edit mode without loosing unsaved changes.
            DocumentReference testReferenceEN = new DocumentReference(testReference, Locale.ENGLISH);
            WikiEditPage wikiEditPage = setup.gotoPage(testReferenceEN).editWiki();
            final String newContent = pageContent + "\n\nA new paragraph with some new content.";
            wikiEditPage.setContent(newContent);

            DocumentSyntaxPicker documentSyntaxPicker = new DocumentInformationPanel().getSyntaxPicker();
            assertEquals(Arrays.asList("xhtml/1.0", "xwiki/2.1"), documentSyntaxPicker.getAvailableSyntaxes());
            assertEquals("xwiki/2.1", documentSyntaxPicker.getSelectedSyntax());

            SyntaxConversionConfirmationModal confirmationModal = documentSyntaxPicker.selectSyntaxById("xhtml/1.0");
            assertTrue(confirmationModal.getMessage()
                .contains("from the previous XWiki 2.1 syntax to the selected XHTML 1.0 syntax?"));
            confirmationModal.confirmSyntaxConversion();

            String expectedContent = "<h2 id=\"HFirstheading\" class=\"wikigeneratedid\">"
                + "<span>First heading</span>"
                + "</h2>"
                + "<p>Paragraph containing some <strong>bold content</strong>.</p>"
                + "<p>A new paragraph with some new content.</p>";
            assertEquals(expectedContent, wikiEditPage.getExactContent());
            // Ensure there's no edit conflict.
            wikiEditPage.clickSaveAndContinue();

            // Set back the syntax to XWiki 2.1 without the syntax conversion.
            assertEquals("xhtml/1.0", documentSyntaxPicker.getSelectedSyntax());
            confirmationModal = documentSyntaxPicker.selectSyntaxById("xwiki/2.1");
            assertTrue(confirmationModal.getMessage()
                .contains("from the previous XHTML 1.0 syntax to the selected XWiki 2.1 syntax?"));
            confirmationModal.rejectSyntaxConversion();

            wikiEditPage.clickSaveAndContinue();

            // Ensure that only the syntax has changed, not the content.
            wikiEditPage = setup.gotoPage(testReference).editWiki();
            documentSyntaxPicker = new DocumentInformationPanel().getSyntaxPicker();
            assertEquals("xwiki/2.1", documentSyntaxPicker.getSelectedSyntax());
            assertEquals(expectedContent, wikiEditPage.getContent());

            // Verify the document meta data.
            ObjectPropertyReference descriptionReference =
                new ObjectPropertyReference("description", new ObjectReference(className + "[0]", testReference));
            Property descriptionProperty = setup.rest().get(descriptionReference);
            // The description property holds wiki syntax so its value was converted.
            assertEquals("<p>one <strong>two</strong> three</p>", descriptionProperty.getValue());
            ObjectPropertyReference codeReference =
                new ObjectPropertyReference("code", new ObjectReference(className + "[0]", testReference));
            Property codeProperty = setup.rest().get(codeReference);
            // The code property doesn't hold wiki syntax so its value was not converted.
            assertEquals("a//b//c", codeProperty.getValue());

            // Verify the document translation.
            wikiEditPage = setup.gotoPage(testReferenceFR).editWiki();
            documentSyntaxPicker = new DocumentInformationPanel().getSyntaxPicker();
            // The translation syntax is still XHTML because the second syntax change was done without a syntax
            // conversion which means the document translations have not been updated.
            // In the future we may want to ask the user whether to update the translations or not when changing the
            // syntax. But for now we update the translations only when syntax conversion is performed.
            assertEquals("xhtml/1.0", documentSyntaxPicker.getSelectedSyntax());
            assertEquals("<p>c'est ma <em>page</em> de test</p>", wikiEditPage.getContent());
        } finally {
            // Disable back the XHTML syntax.
            setup.deleteObject("Rendering", "RenderingConfig", "Rendering.RenderingConfigClass", 0);

            // Restore the localization configuration.
            setup.setWikiPreference("multilingual", "false");
            setup.setWikiPreference("languages", "en");
        }
    }

    @Test
    @Order(13)
    void saveActionValidatesWhenXValidateIsPresent(TestUtils setup, TestReference testReference)
    {
        String content = "{{velocity}}"
            + "value: $doc.display('prop')\n\n"
            + "#foreach($e in $xcontext.validationStatus.errors)"
            + "$e "
            + "#end"
            + "{{/velocity}}";

        setup.deletePage(testReference);
        setup.createPage(testReference, content, "");
        setup.addClassProperty(testReference, "prop", "String");
        setup.updateClassProperty(testReference,
            "prop_validationRegExp", "/^[0-4][0-2]$/",
            "prop_validationMessage", "invalid value for prop");

        String className = setup.serializeReference(testReference).split(":")[1];
        setup.addObject(testReference, className, "prop", "22");
        // This should be put inside setup#addObject in the future, since addObject leads to the open of
        // the Object Editor.
        new ObjectEditPage();
        setup.gotoPage(testReference, "save", "xvalidate=1");
        ViewPage viewPage = new ViewPage();
        assertEquals("value: 22", viewPage.getContent());


        setup.updateObject(testReference, className, 0, "prop", "44");
        setup.gotoPage(testReference, "save", "xvalidate=1");
        InlinePage inlinePage = new InlinePage();
        assertTrue(inlinePage.getForm().isDisplayed());
        assertEquals("44", inlinePage.getValue("prop"));
        assertTrue(inlinePage.getForm().getText().contains("invalid value for prop"));

        String queryString = String.format("xvalidate=1&%s_0_prop=11", className);
        setup.gotoPage(testReference, "save", queryString);
        viewPage = new ViewPage();
        assertEquals("value: 11", viewPage.getContent());
    }

    @Test
    @Order(14)
    void logoutDuringEdit(TestUtils setup, TestReference testReference)
    {
        // fixture: deny right edit to the guest user on the page, since we want to get a 401 as in XWiki Standard
        setup.createPage(testReference, "", "");
        setup.addObject(testReference, "XWiki.XWikiRights",
            "levels", "edit",
            "users", "XWiki.XWikiGuest",
            "allow", "Deny");

        String test = "Test string " + System.currentTimeMillis();

        // start editing a page
        WikiEditPage editPage = setup.gotoPage(testReference).editWiki();
        editPage.setTitle(test);
        editPage.setContent(test);
        // emulate expired session: delete the cookies
        // We cannot use forceGuestUser since it also recache the secret token and reload the page
        // here we really want to remain on the same page.
        setup.getDriver().manage().deleteAllCookies();
        // try to save
        editPage.clickSaveAndView(false);
        assertTrue(editPage.loginModalDisplayed());
        String mainWindow = setup.getCurrentTabHandle();
        // this will switch the tab
         LoginPage loginPage = editPage.clickModalLoginLink();

        String newTabHandle = setup.getCurrentTabHandle();
        loginPage.loginAs(TestUtils.SUPER_ADMIN_CREDENTIALS.getUserName(),
            TestUtils.SUPER_ADMIN_CREDENTIALS.getPassword());

        // Don't forget to properly close the new tab
        setup.switchTab(mainWindow);
        setup.closeTab(newTabHandle);
        editPage = new WikiEditPage();
        editPage.closeLoginModal();
        ViewPage viewPage = editPage.clickSaveAndView();

        assertEquals(test, viewPage.getDocumentTitle());
        assertEquals(test, viewPage.getContent());
    }

    /**
     * Verify that, when the document title is made mandatory (Administration &gt; Editing &gt; Edit Mode,
     * "Make page title field mandatory" = Yes, i.e. the {@code xwiki.title.mandatory} wiki preference), the Wiki editor
     * does not let the user save the page with an empty title.
     */
    @Test
    @Order(15)
    void mandatoryTitle(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.deletePage(testReference);
        try {
            setup.setWikiPreference("xwiki.title.mandatory", "1");

            WikiEditPage editPage = WikiEditPage.gotoPage(testReference);

            // The form pre-fills the title with the page name when mandatory, so clear it to trigger validation.
            editPage.setTitle("");
            assertFalse(editPage.isDocumentTitleValid());

            // Saving with an empty title is blocked client-side (HTML5 form validation): the page is not saved and we
            // remain in edit mode.
            editPage.clickSaveAndView(false);
            assertTrue(setup.getDriver().getCurrentUrl().contains("/edit/"));
            assertFalse(editPage.isDocumentTitleValid());
            assertEquals("This field is required.",
                editPage.getDocumentTitleField().getDomProperty("validationMessage"));

            // Providing a title makes the field valid and allows saving.
            editPage.setTitle("My Title");
            assertTrue(editPage.isDocumentTitleValid());
            assertEquals("My Title", editPage.clickSaveAndView().getDocumentTitle());
        } finally {
            setup.setWikiPreference("xwiki.title.mandatory", "0");
        }
    }

    /**
     * Verify that the edit form can save a large content: servlet containers limit the size of the form data they
     * accept (200 KB by default for Jetty), so XWiki must raise that limit.
     */
    @Test
    @Order(16)
    void saveLargeContent(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.deletePage(testReference);

        String content = secure().nextAlphanumeric(300000);
        assertEquals(200, setup.submitForm(testReference, "save", Map.of("content", content)));

        Page page = setup.rest().get(testReference);
        assertEquals(content, page.getContent());
    }

    /**
     * Verify that the conflicts on the objects can be solved individually.
     */
    @Test
    @Order(17)
    void editObjectWithConflict(TestUtils setup, TestReference testReference) throws Exception
    {
        String className = "XWiki.UIExtensionClass";
        setup.rest().delete(testReference);
        setup.rest().savePage(testReference, "", "Object conflict");
        org.xwiki.rest.model.jaxb.Object object = setup.rest().object(testReference, className, 0);
        object.getProperties().add(TestUtils.RestTestUtils.property("name", "initial"));
        object.getProperties().add(TestUtils.RestTestUtils.property("parameters", "one\ntwo\nthree"));
        setup.rest().add(object);

        ObjectEditPage objectEditPage = ObjectEditPage.gotoPage(testReference);
        ObjectEditPane objectEditPane = objectEditPage.getObjectsOfClass(className).get(0);
        objectEditPane.displayObject();
        objectEditPane.setPropertyValue("name", "mine");
        objectEditPane.setPropertyValue("parameters", "one\nmine\nthree");

        // Another user modifies the same properties in the meantime.
        object = setup.rest().object(testReference, className, 0);
        object.getProperties().add(TestUtils.RestTestUtils.property("name", "theirs"));
        object.getProperties().add(TestUtils.RestTestUtils.property("parameters", "one\ntheirs\nthree"));
        setup.rest().update(object);

        objectEditPage.clickSaveAndView(false);
        EditConflictModal modal = new EditConflictModal().makeChoice(EditConflictModal.ConflictChoice.CUSTOM);

        String nameConflict = className + "[0]: name";
        assertEquals(List.of(nameConflict), modal.getVersionConflicts());
        modal.setVersionConflictDecision(nameConflict, Conflict.DecisionType.NEXT);
        List<Conflict> parametersConflicts = modal.getDiff().getConflicts("Extension Parameters");
        assertEquals(1, parametersConflicts.size());
        assertEquals("mine", parametersConflicts.get(0).getDecisionChange());
        parametersConflicts.get(0).setCustomValue("ours");
        setup.getDriver().addPageNotYetReloadedMarker();
        modal.submitCurrentChoice(true);
        setup.getDriver().waitUntilPageIsReloaded();
        assertEquals("Object conflict", new ViewPage().getDocumentTitle());

        ObjectReference objectReference = new ObjectReference(className + "[0]", testReference);
        Property name = setup.rest().get(new ObjectPropertyReference("name", objectReference));
        assertEquals("theirs", name.getValue());
        Property parameters = setup.rest().get(new ObjectPropertyReference("parameters", objectReference));
        assertEquals("one\nours\nthree", parameters.getValue());
    }
}
