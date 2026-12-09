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

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Keys;
import org.xwiki.ckeditor.test.po.AutocompleteDropdown;
import org.xwiki.ckeditor.test.po.CKEditorDialog;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.SuggestInputElement;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * All functional tests for Quick Actions.
 *
 * @version $Id$
 * @since 15.5.1
 * @since 15.6RC1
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
class QuickActionsIT extends AbstractCKEditorIT
{
    /**
     * Test string that will be inserted to check formatting.
     */
    private static final String TEST_TEXT = "Hello, world!";

    private WYSIWYGEditPage editPage;

    @BeforeAll
    void beforeAll(TestUtils setup) throws Exception
    {
        // Wait for Solr indexing to complete as the link search is based on Solr indexation.
        setup.loginAsSuperAdmin();
        setup.setWikiPreference("iconTheme",  "IconThemes.Silk");
        waitForSolrIndexing(setup);

        // The mentions quick action is implemented with a global JSX provided by the mentions macro page, which has to
        // be saved with programming rights, otherwise the global JSX is not registered. Programming rights are
        // forbidden by default, when running tests. Using:
        //
        //   xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*:XWiki\\.Mentions\\.MentionsMacro
        //
        // doesn't help because the programming rights checker also checks if the security document on the XWiki context
        // has programming rights. The global skin extensions are registered on the first request after the XWiki is
        // (re)started. When tests are run with an existing XWiki instance (that was started before running the tests)
        // we don't know which page was first requested (and used as security document for registering global skin
        // extensions). So we can't configure the exclude pattern for it. The workaround is to save the document that
        // provides the global skin extension using an user that has programming rights.
        //
        // Note that this problem is not visible if the test is run right after the mentions macro XAR is installed
        // (i.e. when the XWiki instance is created by the test). It is visible only if you reuse the XWiki instance to
        // run the test a second time.
        setup.gotoPage(List.of("XWiki", "Mentions"), "MentionsMacro", "save", "");

        // A macro in several categories, shown in the group of the first category and with a badge for each other one.
        // It doesn't support inline mode, so it also has a badge saying it's inserted as its own paragraph.
        setup.deletePage("QuickActionsIT", "CategoriesMacro");
        setup.createPage("QuickActionsIT", "CategoriesMacro", "", "Categories Macro");
        setup.addObject("QuickActionsIT", "CategoriesMacro", "XWiki.WikiMacroClass",
            "id", "categories",
            "name", "Categories",
            "defaultCategories", List.of("Content", "Development", "Formatting", "Layout", "Navigation"),
            "contentType", "No content",
            "supportsInlineMode", "0",
            "visibility", "Current Wiki",
            "code", "categories");

        // Its counterpart that supports inline mode, so it has no such badge.
        setup.deletePage("QuickActionsIT", "InlineMacro");
        setup.createPage("QuickActionsIT", "InlineMacro", "", "Inline Macro");
        setup.addObject("QuickActionsIT", "InlineMacro", "XWiki.WikiMacroClass",
            "id", "inlinemacro",
            "name", "Inline Macro",
            "defaultCategories", List.of("Content"),
            "contentType", "No content",
            "supportsInlineMode", "1",
            "visibility", "Current Wiki",
            "code", "inline");

        createAndLoginStandardUser(setup);
    }

    @BeforeEach
    void beforeEach(TestUtils setup, TestReference testReference)
    {
        this.editPage = edit(setup, testReference);
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();
    }

    @Test
    @Order(1)
    void heading1AndParagraph()
    {
        // Switch to another style
        textArea.executeQuickAction("/hea", "Heading 1");

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("= " + TEST_TEXT + " =");

        // The rich text area is recreated when switching back to WYSIWYG mode.
        textArea = editor.getRichTextArea();

        // Switch back to paragraph
        textArea.sendKeys(" ");
        textArea.executeQuickAction("/parag", "Paragraph");

        assertSourceEquals(TEST_TEXT);
    }

    @Test
    @Order(2)
    void heading2()
    {
        textArea.sendKeys("/hea");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/hea", "Heading 1");
        textArea.sendKeys(Keys.DOWN);
        qa.waitForItemSelected("/hea", "Heading 2");
        textArea.sendKeys(Keys.ENTER);
        qa.waitForItemSubmitted();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("== " + TEST_TEXT + " ==");
    }

    @Test
    @Order(3)
    void heading3()
    {
        textArea.sendKeys("/hea");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/hea", "Heading 1");
        textArea.sendKeys(Keys.DOWN, Keys.DOWN);
        qa.waitForItemSelected("/hea", "Heading 3");
        textArea.sendKeys(Keys.ENTER);
        qa.waitForItemSubmitted();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("=== " + TEST_TEXT + " ===");
    }

    @Test
    @Order(4)
    void heading4()
    {
        textArea.sendKeys("/hea");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/hea", "Heading 1");
        textArea.sendKeys(Keys.DOWN, Keys.DOWN, Keys.DOWN);
        qa.waitForItemSelected("/hea", "Heading 4");
        textArea.sendKeys(Keys.ENTER);
        qa.waitForItemSubmitted();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("==== " + TEST_TEXT + " ====");
    }
    
    @Test
    @Order(5)
    void heading5()
    {
        textArea.sendKeys("/hea");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/hea", "Heading 1");
        textArea.sendKeys(Keys.DOWN, Keys.DOWN, Keys.DOWN, Keys.DOWN);
        qa.waitForItemSelected("/hea", "Heading 5");
        textArea.sendKeys(Keys.ENTER);
        qa.waitForItemSubmitted();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("===== " + TEST_TEXT + " =====");
    }

    @Test
    @Order(6)
    void heading6()
    {
        textArea.sendKeys("/hea");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/hea", "Heading 1");
        textArea.sendKeys(Keys.DOWN, Keys.DOWN, Keys.DOWN, Keys.DOWN, Keys.DOWN);
        qa.waitForItemSelected("/hea", "Heading 6");
        textArea.sendKeys(Keys.ENTER);
        qa.waitForItemSubmitted();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("====== " + TEST_TEXT + " ======");
    }
    
    @Test
    @Order(7)
    void bulletedList()
    {
        textArea.executeQuickAction("/bu", "Bulleted List");

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("* " + TEST_TEXT);
    }

    @Test
    @Order(8)
    void numberedList()
    {
        textArea.executeQuickAction("/nu", "Numbered List");

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("1. " + TEST_TEXT);
    }

    @Test
    @Order(9)
    void table()
    {
        textArea.executeQuickAction("/tab", "Table");

        // Click OK on the table insertion dialog
        new CKEditorDialog().submit();

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals("|=" + TEST_TEXT + "|= \n| | \n| | \n\n ");
    }

    @Test
    @Order(10)
    void blockQuote()
    {
        textArea.executeQuickAction("/quo", "Quote");

        // Write some text
        textArea.sendKeys(TEST_TEXT);

        assertSourceEquals(">" + TEST_TEXT);
    }

    @Test
    @Order(11)
    void infoBox()
    {
        textArea.sendKeys("/categories");
        AutocompleteDropdown qa = new AutocompleteDropdown().waitForItemSelected("/categories", "Categories");
        assertEquals(List.of("Development", "Formatting", "Layout", "Navigation"), qa.getSelectedItem().getBadges());
        textArea.sendKeys(Keys.BACK_SPACE.toString().repeat("/categories".length()));

        assertQuickActionSelected("/info message", "Info Message");
        textArea.insertMacro("/inf", "Info Message");

        // The message is empty, with a placeholder, and the caret is in it.
        textArea.waitForNestedEditablePlaceholders("Type your information message here.");
        textArea.sendKeys("draft");
        textArea.waitForNestedEditablePlaceholders();

        // The placeholder is back once the message is emptied again.
        textArea.sendKeys(Keys.chord(Keys.SHIFT, Keys.HOME), Keys.BACK_SPACE);
        textArea.waitForNestedEditablePlaceholders("Type your information message here.");
        textArea.sendKeys("my info message");
        textArea.waitForNestedEditablePlaceholders();

        assertSourceEquals("{{info}}\nmy info message\n{{/info}}");
    }

    @Test
    @Order(12)
    void successBox()
    {
        assertQuickActionSelected("/success message", "Success Message");
        textArea.insertMacro("/suc", "Success Message");

        // The message is empty, with a placeholder, and the caret is in it.
        textArea.waitForNestedEditablePlaceholders("Type your success message here.");
        textArea.sendKeys("my success message");
        textArea.waitForNestedEditablePlaceholders();

        assertSourceEquals("{{success}}\nmy success message\n{{/success}}");
    }

    @Test
    @Order(13)
    void warningBox()
    {
        assertQuickActionSelected("/warning message", "Warning Message");
        textArea.insertMacro("/war", "Warning Message");

        // The message is empty, with a placeholder, and the caret is in it.
        textArea.waitForNestedEditablePlaceholders("Type your warning message here.");
        textArea.sendKeys("my warning message");
        textArea.waitForNestedEditablePlaceholders();

        assertSourceEquals("{{warning}}\nmy warning message\n{{/warning}}");
    }

    @Test
    @Order(14)
    void errorBox()
    {
        assertQuickActionSelected("/error message", "Error Message");
        textArea.insertMacro("/err", "Error Message");

        // The message is empty, with a placeholder, and the caret is in it.
        textArea.waitForNestedEditablePlaceholders("Type your error message here.");
        textArea.sendKeys("my error message");
        textArea.waitForNestedEditablePlaceholders();

        assertSourceEquals("{{error}}\nmy error message\n{{/error}}");
    }

    @Test
    @Order(15)
    void divider()
    {
        textArea.executeQuickAction("/div", "Divider");

        assertSourceEquals("----\n\n ");
    }

    @Test
    @Order(16)
    void link()
    {
        textArea.executeQuickAction("/lin", "Link");

        AutocompleteDropdown link = new AutocompleteDropdown().waitForItemSelected("[", "Upload Attachment");
        textArea.sendKeys("ali");
        link.waitForItemSelected("[ali", "alice");
        textArea.sendKeys(Keys.ENTER);
        link.waitForItemSubmitted();

        assertSourceEquals("[[alice>>XWiki.alice]] ");
    }

    @Test
    @Order(17)
    void image()
    {
        textArea.executeQuickAction("/im", "Image");
        
        // Wait for the image insertion dropdown to show
        new AutocompleteDropdown();
    }

    @Test
    @Order(18)
    void mention()
    {
        textArea.executeQuickAction("/men", "Mention");

        AutocompleteDropdown mention = new AutocompleteDropdown();
        textArea.sendKeys("al");
        mention.waitForItemSelected("@al", "alice");
        textArea.sendKeys(Keys.ENTER);
        mention.waitForItemSubmitted();
        // The mention is inserted as a macro, which means the rich text area is made read-only while the entire content
        // is re-rendered (refreshed).
        textArea.waitUntilContentEditable();

        assertSourceContains("{{mention reference=\"XWiki.alice\"");
    }

    @Test
    @Order(19)
    void emoji()
    {
        textArea.sendKeys("/emo");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/emo", "Emoji");
        textArea.sendKeys(Keys.ENTER);

        AutocompleteDropdown emoji = new AutocompleteDropdown().waitForItemSelected(":sm", "🛩");
        textArea.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE, "cat");
        emoji.waitForItemSelected(":cat", "🐈");
        textArea.sendKeys(Keys.ENTER);

        assertSourceEquals("🐈");
    }

    @Test
    @Order(20)
    void include(TestUtils testUtils) throws Exception
    {
        testUtils.rest().savePage(new DocumentReference("xwiki", "QuickActionsIT", "TestInclude"), "Test include",
            "Test include");
        assertQuickActionSelected("/include", "Include");
        MacroDialogEditModal macroDialogEditModal = textArea.insertMacroWithRequiredParameters("/inc", "Include");
        SuggestInputElement reference =
            new SuggestInputElement(macroDialogEditModal.getMacroParameterInput("reference"));
        reference.sendKeys("TestInclude")
            .selectByIndex(0);
        macroDialogEditModal.clickSubmit();

        assertSourceEquals("{{include reference=\"QuickActionsIT.TestInclude\"/}}");
    }

    @Test
    @Order(21)
    void code()
    {
        // Empty form
        assertQuickActionSelected("/code", "Code");
        textArea.insertMacroWithRequiredParameters("/cod", "Code").clickSubmit();

        assertSourceEquals("{{code}}{{/code}}");
    }

    @Test
    @Order(22)
    void toc()
    {
        assertQuickActionSelected("/table of contents", "Table of contents");
        textArea.insertMacro("/toc", "Table of contents");

        assertSourceEquals("{{toc/}}\n\n ");
    }

    @Test
    @Order(23)
    void find()
    {
        textArea.executeQuickAction("/fin", "Find and Replace");

        // Click close on the Find and Replace dialog
        new CKEditorDialog().cancel();
    }
    
    @Test
    @Order(24)
    void emojiClickTriggersDropDown(TestUtils setup)
    {
        textArea.sendKeys("/emo");
        AutocompleteDropdown qa = new AutocompleteDropdown();
        qa.waitForItemSelected("/emo", "Emoji");

        // Click on the emoji Quick Action (instead of pressing Enter).
        qa.getSelectedItem().click();
        // The previous click leaves the mouse near the caret (where we type) and thus when the Emoji dropdown is shown
        // the mouse may hover one of the suggested Emojis, changing the default selection. We need to move the mouse
        // away so that we can verify the default selection.
        setup.getDriver().createActions().moveToElement(this.editPage.getSaveAndViewButton()).perform();

        AutocompleteDropdown emoji = new AutocompleteDropdown();
        textArea.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE, "cat");
        emoji.waitForItemSelected(":cat", "🐈");
        textArea.sendKeys(Keys.ENTER);

        assertSourceEquals("🐈");
    }

    @Test
    @Order(25)
    void icon()
    {
        textArea.executeQuickAction("/icon", "Icon");

        // Search and insert the wiki icon.
        textArea.sendKeys("wiki");
        AutocompleteDropdown icon = new AutocompleteDropdown().waitForItemSelected("icon::wiki", "wiki");
        textArea.sendKeys(Keys.ENTER);
        icon.waitForItemSubmitted();

        // We wait for the editor to update because the icon quick action is using a macro.
        textArea = editor.getRichTextArea();

        assertSourceEquals("{{displayIcon name=\"wiki\"/}} ");
    }

    @Test
    @Order(26)
    void infoBoxInline()
    {
        // Type some text in a paragraph.
        textArea.sendKeys("before after");
        // Place the caret between the typed words.
        textArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.LEFT, Keys.LEFT, Keys.RIGHT));
        // there's a missing space so the quickactions shouldn't be displayed.
        textArea.sendKeys("/inf");
        assertFalse(AutocompleteDropdown.isDisplayed());
        // Remove the 4 characters we just typed
        textArea.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE,  Keys.BACK_SPACE, Keys.BACK_SPACE);
        textArea.sendKeys(" ");
        assertQuickActionSelected("/info message", "Info Message");
        textArea.insertMacro("/inf", "Info Message");

        // Note that we didn't modify the default info message because inline macros are not editable in-place.
        assertSourceEquals("before {{info}}Type your information message here.{{/info}} after");
    }

    @Test
    @Order(27)
    void velocityInline(TestUtils setup, TestReference testReference)
    {
        // The Velocity macro is not offered to a user without script right.
        this.editor.getToolBar().insertOtherMacro().filterByText("Velocity", 0);

        // Grant script right on the edited page, without deleting it afterwards, to be able to insert the Velocity
        // macro. The rights are saved on the page, so it has to exist.
        setup.loginAsSuperAdmin();
        setup.createPage(testReference, "");
        setup.setRights(testReference, null, "XWiki.alice", "script", true);
        loginStandardUser(setup);
        edit(setup, testReference, false);

        // Type some text in a paragraph.
        textArea.sendKeys("one two");
        // Place the caret between the typed words.
        textArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.LEFT, Keys.LEFT, Keys.RIGHT));
        textArea.sendKeys(" ");
        // Close the macro dialog.
        MacroDialogEditModal macroEditModal = textArea.insertMacroWithRequiredParameters("/velo", "Velocity");
        macroEditModal.setMacroContent("test");
        macroEditModal.clickSubmit();

        assertSourceEquals("one {{velocity}}test{{/velocity}} two");
    }

    /**
     * Types the given query, checks that it selects the quick action with the given label, then removes the query.
     *
     * @param query the quick action query, starting with {@code /}
     * @param label the label of the quick action that the query is expected to select
     */
    private void assertQuickActionSelected(String query, String label)
    {
        textArea.sendKeys(query);
        new AutocompleteDropdown().waitForItemSelected(query, label);
        textArea.sendKeys(Keys.BACK_SPACE.toString().repeat(query.length()));
    }

    @Test
    @Order(28)
    void blockOnlyMacros()
    {
        List<String> paragraphBadge = List.of("Inserted as its own paragraph");

        // A macro whose quick action is generated from the list of macros, that doesn't support inline mode. Its
        // category badges stay below its label. Once it's listed, the list of macros is loaded.
        textArea.sendKeys("/categories");
        AutocompleteDropdown qa = new AutocompleteDropdown().waitForItemSelected("/categories", "Categories");
        assertEquals(paragraphBadge, qa.getSelectedItem().getTitleRowBadges());
        assertEquals(List.of("Development", "Formatting", "Layout", "Navigation"), qa.getSelectedItem().getBadges());

        // A macro whose quick action is generated from the list of macros, that supports inline mode.
        textArea.sendKeys(Keys.BACK_SPACE.toString().repeat("categories".length()), "inline macro");
        qa.waitForItemSelected("/inline macro", "Inline Macro");
        assertEquals(List.of(), qa.getSelectedItem().getTitleRowBadges());

        // A macro with a dedicated quick action, that doesn't support inline mode.
        textArea.sendKeys(Keys.BACK_SPACE.toString().repeat("inline macro".length()), "toc");
        qa.waitForItemSelected("/toc", "Table of contents");
        assertEquals(paragraphBadge, qa.getSelectedItem().getTitleRowBadges());

        // A macro with a dedicated quick action, that supports inline mode.
        textArea.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE, Keys.BACK_SPACE, "inf");
        qa.waitForItemSelected("/inf", "Info Message");
        assertEquals(List.of(), qa.getSelectedItem().getTitleRowBadges());

        // Actions that don't insert a macro have no such badge.
        textArea.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE, Keys.BACK_SPACE, "hea");
        qa.waitForItemSelected("/hea", "Heading 1");
        assertEquals(List.of(), qa.getSelectedItem().getTitleRowBadges());

        textArea.sendKeys(Keys.ESCAPE);
    }
}
