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
package org.xwiki.ckeditor.test.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Alert;
import org.openqa.selenium.Keys;
import org.xwiki.panels.test.po.DocumentInformationPanel;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.DocumentSyntaxPicker;
import org.xwiki.test.ui.po.DocumentSyntaxPicker.SyntaxConversionConfirmationModal;
import org.xwiki.test.ui.po.HistoryPane;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the Save plugin.
 *
 * @version $Id$
 * @since 1.13
 */
@UITest(
    properties = {
        "xwikiDbHbmCommonExtraMappings=notification-filter-preferences.hbm.xml"
    },
    extraJARs = {
        // It's currently not possible to install a JAR contributing a Hibernate mapping file as an Extension. Thus
        // we need to provide the JAR inside WEB-INF/lib. See https://jira.xwiki.org/browse/XWIKI-8271
        "org.xwiki.platform:xwiki-platform-notifications-filters-default",

        // The macro service uses the extension index script service to get the list of uninstalled macros (from
        // extensions) which expects an implementation of the extension index. The extension index script service is a
        // core extension so we need to make the extension index also core.
        "org.xwiki.platform:xwiki-platform-extension-index",
        // Solr search is used to get suggestions for the link quick action.
        "org.xwiki.platform:xwiki-platform-search-solr-query"
    },
    resolveExtraJARs = true
)
class SaveIT extends AbstractCKEditorIT
{
    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        // Run the tests as a normal user. We make the user advanced only to enable the Edit drop down menu.
        setup.createUserAndLogin("alice", "pa$$word", "editor", "Wysiwyg", "usertype", "Advanced");
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();
    }

    @Test
    @Order(1)
    void save(TestUtils setup, TestReference testReference)
    {
        WYSIWYGEditPage editPage = edit(setup, testReference);

        // Save from the full screen mode: the form action buttons are moved inside the maximized editor.
        assertFalse(editor.getToolBar().isInFullScreenMode());
        editor.getToolBar().toggleFullScreenMode();
        assertTrue(editor.getToolBar().isInFullScreenMode());

        textArea.clear();
        textArea.sendKeys("xyz");
        ViewPage viewPage = editPage.clickSaveAndView();
        assertTrue(setup.isInViewMode());
        assertEquals("xyz", viewPage.getContent());

        viewPage.editWYSIWYG();
        assertEquals("<p>xyz</p>", editor.waitToLoad().getRichTextArea().getContent());
        // The full screen mode is not restored when editing the page again.
        assertFalse(editor.getToolBar().isInFullScreenMode());
    }

    @Test
    @Order(2)
    void saveAfterSyntaxChange(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "[[label>>#target]]", "", "xwiki/2.0");
        // Wait for the WYSIWYG edit page to load.
        WYSIWYGEditPage editPage = edit(setup, testReference, false);

        // Type some text to verify that it isn't lost when we change the syntax.
        // First move the cursor to the start before entering the text to ensure it is outside the link, being
        // outside the link is the initial state in Chrome but not in Firefox.
        textArea.sendKeys(Keys.HOME, "test ");

        DocumentSyntaxPicker documentSyntaxPicker = new DocumentInformationPanel().getSyntaxPicker();
        assertEquals("xwiki/2.0", documentSyntaxPicker.getSelectedSyntax());

        SyntaxConversionConfirmationModal confirmationModal = documentSyntaxPicker.selectSyntaxById("xwiki/2.1");
        assertTrue(confirmationModal.getMessage()
            .contains("from the previous XWiki 2.0 syntax to the selected XWiki 2.1 syntax?"));
        confirmationModal.confirmSyntaxConversion();

        assertEquals("test [[label>>||anchor=\"target\"]]", editPage.clickSaveAndView().editWiki().getContent());
        assertEquals("xwiki/2.1", new DocumentInformationPanel().getSyntaxPicker().getSelectedSyntax());
    }

    /**
     * Verifies that saving (and continuing) from the Source mode of the standalone WYSIWYG editor, without full screen,
     * saves the page and keeps the editor in Source mode.
     * <ol>
     * <li>Create a page and edit it in CKEditor.</li>
     * <li>Switch to Source mode and change the source.</li>
     * <li>Click "Save" and wait for the "Saved" notification.</li>
     * <li>Check that the page is saved with the new source.</li>
     * <li>Check that the page remains in edit mode, with the Source text area showing the edited source.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Save%20and%20Continue">Manual test: Save
     *     Action</a>
     */
    @Test
    @Order(3)
    void saveFromSourceMode(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.createPage(testReference, "Initial content", "");
        WYSIWYGEditPage editPage = edit(setup, testReference, false);

        editor.getToolBar().toggleSourceMode();
        assertTrue(editor.getToolBar().isInSourceMode());
        assertEquals("Initial content", editor.getSource());
        editor.setSource("Saved from **Source** mode");

        // Waits for the "Saved" notification.
        editPage.clickSaveAndContinue();

        assertEquals("Saved from **Source** mode", setup.rest().<Page>get(testReference).getContent());

        // The floating tool bar is hidden once the editor loses the focus, so we check the Source mode from the Source
        // text area, which is used only in Source mode.
        assertEquals("wysiwyg", setup.getEditMode());
        assertEquals("Saved from **Source** mode", editor.getSource());
    }

    /**
     * Verifies that saving (and continuing) from the Source mode of the standalone WYSIWYG editor, in full screen,
     * saves the page and keeps the editor maximized and in Source mode.
     * <ol>
     * <li>Create a page and edit it in CKEditor.</li>
     * <li>Click on the "Source" button to switch to Source mode.</li>
     * <li>Click on the "Maximize" button and check that the editor becomes full screen.</li>
     * <li>Change the source, click "Save" and wait for the "Saved" notification.</li>
     * <li>Check that the page is saved with the new source.</li>
     * <li>Check that the editor remains in edit mode, still maximized and in Source mode, showing the edited
     * source.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Save%20and%20Continue%20Fullscreen">Manual test:
     *     Save Fullscreen</a>
     */
    @Test
    @Order(4)
    void saveFromSourceModeInFullScreen(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.createPage(testReference, "Initial content", "");
        WYSIWYGEditPage editPage = edit(setup, testReference, false);

        editor.getToolBar().toggleSourceMode();
        assertTrue(editor.getToolBar().isInSourceMode());
        assertEquals("Initial content", editor.getSource());

        assertFalse(editor.getToolBar().isInFullScreenMode());
        editor.getToolBar().toggleFullScreenMode();
        assertTrue(editor.getToolBar().isInFullScreenMode());

        // The form action buttons are moved inside the maximized editor. Saving waits for the "Saved" notification.
        editor.setSource("Saved in **full screen**");
        editPage.clickSaveAndContinue();

        assertEquals("Saved in **full screen**", setup.rest().<Page>get(testReference).getContent());

        assertEquals("wysiwyg", setup.getEditMode());
        assertTrue(editor.getToolBar().isInFullScreenMode());
        assertTrue(editor.getToolBar().isInSourceMode());
        assertEquals("Saved in **full screen**", editor.getSource());
    }

    @Test
    @Order(5)
    void saveWithFormFieldInMacroOutput(TestUtils setup, TestReference testReference) throws Exception
    {
        // The page is created and edited by a user with script right, so that the form fields are kept in the output
        // of the HTML macro.
        setup.loginAsSuperAdmin();
        // The user is asked for a version summary when saving.
        setup.setWikiPreference("editcomment_mandatory", "1");
        try {
            // The macro output is in the edited content, which is inside the edit form. Its hidden form field has the
            // same name as the version summary field, which comes after it in the form.
            setup.createPage(testReference, "before\n\n{{html}}<input type=\"hidden\" name=\"comment\" "
                + "value=\"From macro\"/><input type=\"text\" name=\"macroField\"/>{{/html}}");
            WYSIWYGEditPage editPage = edit(setup, testReference, false);
            this.textArea.sendKeys("x");
            // Pressing Enter in the text field of the macro output doesn't submit the edit form.
            this.textArea.sendKeysToFormField("macroField", "y", Keys.ENTER);

            editPage.clickSaveAndContinue(false);
            Alert alert = editPage.waitForVersionSummaryAlert();
            alert.sendKeys("Typed summary");
            alert.accept();
            editPage.waitForNotificationSuccessMessage("Saved");

            HistoryPane historyPane = editPage.clickCancel().openHistoryDocExtraPane();
            assertEquals("Typed summary", historyPane.getCurrentVersionComment());
        } finally {
            setup.maybeLeaveEditMode();
            // The other tests save without being asked for a version summary.
            setup.setWikiPreference("editcomment_mandatory", "0");
        }
    }
}
