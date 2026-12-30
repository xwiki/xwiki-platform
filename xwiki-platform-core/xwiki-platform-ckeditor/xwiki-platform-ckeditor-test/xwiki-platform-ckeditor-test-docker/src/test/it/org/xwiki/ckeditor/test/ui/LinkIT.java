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
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.xwiki.ckeditor.test.po.AutocompleteDropdown;
import org.xwiki.ckeditor.test.po.LinkDialog;
import org.xwiki.ckeditor.test.po.LinkPickerModal;
import org.xwiki.ckeditor.test.po.LinkTreeElement;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test of the CKEditor Link Plugin.
 *
 * @version $Id$
 * @since 15.0RC1
 * @since 14.10.3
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
class LinkIT extends AbstractCKEditorIT
{
    @BeforeAll
    void beforeAll(TestUtils setup) throws Exception
    {
        // Wait for Solr indexing to complete as the link search is based on Solr indexation.
        setup.loginAsSuperAdmin();
        waitForSolrIndexing(setup);

        createAndLoginStandardUser(setup);
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();
    }

    /**
     * Verifies that page, attachment, URL and mail address links can be inserted with the link dialog.
     * <ol>
     * <li>Create a page and a sub-page with an attachment, and edit the page in CKEditor.</li>
     * <li>Insert links to the sub-page and to its attachment, then the same links and a URL link from selected
     * words.</li>
     * <li>Click Link, choose "Mail Address" as resource type, type an email address and a label, and click OK.</li>
     * <li>Check the wiki syntax of the links, including the {@code mailto:} one.</li>
     * <li>Save the page and check the targets of the links, including that the mail address link targets
     * {@code mailto:} followed by the address.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Add%20a%20link%20to%20an%20Email%20address">Manual
     *     test: Add a link to an Email address</a>
     */
    @Test
    @Order(1)
    void insertLinks(TestUtils setup, TestReference testReference) throws Exception
    {
        // Create a sub-page with an attachment, to have something to link to.
        String attachmentName = "text.txt";
        setup.createPage(testReference, "", "");
        DocumentReference subPage = new DocumentReference("subPage", testReference.getLastSpaceReference());
        setup.createPage(subPage, "", "");
        setup.attachFile(subPage, attachmentName, getClass().getResourceAsStream('/' + attachmentName), false);

        WYSIWYGEditPage editPage = edit(setup, testReference, false);

        LinkDialog linkDialog = editor.getToolBar().insertOrEditLink();
        linkDialog.getResourceSuggestInput().click().waitForSuggestions().sendKeys("subPage")
            .selectByVisibleText("subPage");
        linkDialog.submit();

        editor.getRichTextArea().sendKeys(Keys.RIGHT, Keys.ENTER);

        linkDialog = editor.getToolBar().insertOrEditLink().setResourceType("attach");

        // Changing the resource type destroys and recreates the suggestion widget, so make sure the input it creates
        // is still reachable with the tab key and still bound to the field label.
        assertTrue(linkDialog.isResourceReferenceInputNextInTabOrder());
        assertTrue(linkDialog.isLabelBoundToResourceReferenceInput());

        linkDialog.getResourceSuggestInput().sendKeys("text").selectByVisibleText(attachmentName);
        linkDialog.submit();

        // Create the same links, and an external one, from selected words: the selected words become the link labels.
        this.textArea.sendKeys(Keys.RIGHT, Keys.ENTER, "Page", Keys.chord(Keys.SHIFT, Keys.HOME));
        linkDialog = editor.getToolBar().insertOrEditLink().setResourceReference("subPage");
        linkDialog.getResourceSuggestInput().selectByVisibleText("subPage");
        linkDialog.submit();

        this.textArea.sendKeys(Keys.RIGHT, Keys.ENTER, "File", Keys.chord(Keys.SHIFT, Keys.HOME));
        linkDialog = editor.getToolBar().insertOrEditLink().setResourceType("attach");
        linkDialog.getResourceSuggestInput().sendKeys("text").waitForSuggestions().selectByVisibleText(attachmentName);
        linkDialog.submit();

        this.textArea.sendKeys(Keys.RIGHT, Keys.ENTER, "Google", Keys.chord(Keys.SHIFT, Keys.HOME));
        editor.getToolBar().insertOrEditLink().setResourceType("url").setResourceReference("http://google.ro")
            .submit();

        // Add a link to an Email address.
        this.textArea.sendKeys(Keys.RIGHT, Keys.ENTER);
        linkDialog = editor.getToolBar().insertOrEditLink().setResourceType("mailto");
        linkDialog.setResourceReference("john.doe@example.com").setDisplayText("Mail John");
        linkDialog.submit();

        // Verify that the content matches what we did using CKEditor.
        assertSourceEquals("""
            [[subPage>>doc:subPage]]

            [[text.txt>>attach:subPage@text.txt]]

            [[Page>>doc:subPage]]

            [[File>>attach:subPage@text.txt]]

            [[Google>>http://google.ro]]

            [[Mail John>>mailto:john.doe@example.com]]""");

        // Verify the targets of the saved links.
        ViewPage viewPage = editPage.clickSaveAndView();
        String spacePath = "/" + testReference.getLastSpaceReference().getName() + "/";
        String pageLinkTarget = viewPage.getContentLinkTarget("Page");
        assertTrue(pageLinkTarget.contains("/view/") && pageLinkTarget.contains(spacePath + "subPage"),
            pageLinkTarget);
        String fileLinkTarget = viewPage.getContentLinkTarget("File");
        assertTrue(fileLinkTarget.contains("/download/") && fileLinkTarget.contains(spacePath + "subPage/text.txt"),
            fileLinkTarget);
        assertEquals("http://google.ro", viewPage.getContentLinkTarget("Google"));
        assertEquals("mailto:john.doe@example.com", viewPage.getContentLinkTarget("Mail John"));
    }

    @Test
    @Order(2)
    void useLinkShortcut(TestUtils setup, TestReference testReference) throws Exception
    {
        // Create the link target page with special characters in its name. It's a terminal page.
        LocalDocumentReference childPageReference =
            new LocalDocumentReference("\"Quote\" and 'Apostrophe'", testReference.getLastSpaceReference());
        setup.createPage(childPageReference, "", "");
        // Create a nested page, and attach a file to each of the two pages.
        DocumentReference nestedPageReference =
            new DocumentReference("WebHome", new SpaceReference("Wombat", testReference.getLastSpaceReference()));
        setup.createPage(nestedPageReference, "", "Wombat");
        setup.attachFile(nestedPageReference, "yakima.txt", getClass().getResourceAsStream("/text.txt"), false);
        setup.attachFile(childPageReference, "jicama.txt", getClass().getResourceAsStream("/text.txt"), false);
        // The link suggestions are based on Solr.
        waitForSolrIndexing(setup);

        edit(setup, testReference);

        textArea.sendKeys("[quo");
        AutocompleteDropdown linkDropDown = new AutocompleteDropdown();
        linkDropDown.waitForItemSelected("[quo", childPageReference.getName());
        textArea.sendKeys(Keys.ENTER);
        linkDropDown.waitForItemSubmitted();

        assertSourceEquals(String.format("[[%1$s>>%1$s]] ", childPageReference.getName()));

        // Link to the nested page.
        textArea.sendKeys(Keys.END, Keys.ENTER, "[wo");
        linkDropDown.waitForItemSelected("[wo", "Wombat");
        textArea.sendKeys(Keys.ENTER);
        linkDropDown.waitForItemSubmitted();

        // Link to the attachments of the nested page and of the terminal page.
        textArea.sendKeys(Keys.END, Keys.ENTER, "[ya");
        linkDropDown.waitForItemSelected("[ya", "yakima.txt");
        textArea.sendKeys(Keys.ENTER);
        linkDropDown.waitForItemSubmitted();

        textArea.sendKeys(Keys.END, Keys.ENTER, "[ji");
        linkDropDown.waitForItemSelected("[ji", "jicama.txt");
        textArea.sendKeys(Keys.ENTER);
        linkDropDown.waitForItemSubmitted();

        assertSourceEquals(String.format("""
            [[%1$s>>%1$s]]\040

            [[Wombat>>%2$s]]\040

            [[yakima.txt>>attach:%2$s@yakima.txt]]\040

            [[jicama.txt>>attach:%1$s@jicama.txt]]\040""", childPageReference.getName(),
            setup.serializeLocalReference(nestedPageReference)));
    }

    @Test
    @Order(3)
    void createLinkForNotExistingPage(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "", "");
        edit(setup, testReference, false);
        editor.getToolBar()
            .insertOrEditLink()
            .setResourceReference("Foo.Bar.Buz.Test")
            .createLinkOfNewPage(true)
            .submit();
        editor.getRichTextArea().sendKeys(Keys.RIGHT, Keys.ENTER);
        editor.getToolBar()
            .insertOrEditLink()
            .setResourceReference("Fa.Fi.Foo")
            .createLinkOfNewPage(false)
            .submit();
        editor.getRichTextArea().sendKeys(Keys.RIGHT, Keys.ENTER);
        LinkDialog linkDialog = editor.getToolBar().insertOrEditLink();
        LinkPickerModal linkPickerModal = linkDialog.openLinkPickerModal();
        LinkTreeElement tree = linkPickerModal.getTree();
        tree.waitForIt();
        // The tree opens asynchronously to the currently edited page, so wait for the new page creation node (a child
        // of that page's node) to be loaded before interacting with it.
        tree.waitForNewPageCreation(testReference);
        tree.createNode(testReference, "SubPage");
        SpaceReference testReferenceLastSpace = new SpaceReference("SubPage", testReference.getLastSpaceReference());
        DocumentReference subPage = new DocumentReference("WebHome", testReferenceLastSpace);
        tree.createNode(subPage, "Another");
        testReferenceLastSpace = new SpaceReference("Another", testReferenceLastSpace);
        tree.getNode(new DocumentReference("WebHome", testReferenceLastSpace)).select();
        linkPickerModal.select();
        linkDialog.submit();
        // Verify that the content matches what we did using CKEditor.
        assertSourceEquals("""
            [[Test>>doc:Foo.Bar.Buz.Test]]

            [[Fa.Fi.Foo>>doc:.Fa\\.Fi\\.Foo.WebHome]]

            [[Another>>doc:.SubPage.Another.WebHome]]""");
    }

    @Test
    @Order(4)
    void createLinkToExistingPageUsingItsFullReference(TestUtils setup, TestReference testReference) throws Exception
    {
        // The name of the target page has multiple words so that the search performed by the link suggester matches it
        // exactly, which means the suggester doesn't propose to create a page with the given reference.
        SpaceReference targetSpaceReference = new SpaceReference("My Test Page", testReference.getLastSpaceReference());
        DocumentReference targetReference = new DocumentReference("WebHome", targetSpaceReference);
        setup.createPage(targetReference, "", "My Test Page");
        setup.createPage(testReference, "", "");
        // The link suggester relies on Solr, so wait for the target page to be indexed.
        waitForSolrIndexing(setup);

        edit(setup, testReference, false);
        LinkDialog linkDialog = editor.getToolBar().insertOrEditLink();
        linkDialog.setResourceReference(setup.serializeLocalReference(targetReference));
        linkDialog.getResourceSuggestInput().selectByVisibleText("My Test Page");
        linkDialog.submit();

        // Verify that the content matches what we did using CKEditor.
        assertSourceEquals("[[My Test Page>>doc:.My Test Page.WebHome]]");
    }

    @Test
    @Order(5)
    void createLinkToNewPageFromSelectedText(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "", "");
        edit(setup, testReference, false);

        // The dot is important: the selected text must be used as a page name and not as a page reference, although
        // the test user is an advanced user, that also gets the "Create with exact reference..." suggestion.
        this.textArea.sendKeys("Version 1.2", Keys.chord(Keys.SHIFT, Keys.HOME));
        assertEquals("Version 1.2", this.textArea.getSelectedText());

        LinkDialog linkDialog = this.editor.getToolBar().insertOrEditLink();
        // The page that would be created from the selected text is preselected, so that validating the dialog without
        // touching the link target doesn't create a link with an empty target.
        linkDialog.waitForSelectedResource("doc:.Version 1\\.2.WebHome");
        // Preselecting the link target must not overwrite the link label.
        assertEquals("Version 1.2", linkDialog.getDisplayText());
        linkDialog.submit();

        assertSourceEquals("[[Version 1.2>>doc:.Version 1\\.2.WebHome]]");
    }

    @Test
    @Order(6)
    void updateLinkTargetingCurrentPage(TestUtils setup, TestReference testReference)
    {
        // A link with an empty target points to the current page. Such a link can be written in wiki syntax, so it
        // must remain editable from the link dialog, without having to select a link target.
        setup.createPage(testReference, "[[label>>]]", "");
        edit(setup, testReference, false);

        // Put the caret inside the link, in order to edit it.
        this.textArea.click(By.cssSelector("a"));
        LinkDialog linkDialog = this.editor.getToolBar().insertOrEditLink();
        // The current page is preselected for a link with an empty target.
        linkDialog.waitForSelectedResource("doc:");
        linkDialog.submit();

        // The link target is normalized, but it stays empty.
        assertSourceEquals("[[label>>doc:]]");
    }

    @Test
    @Order(7)
    void rejectLinkWithoutTarget(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "", "");
        edit(setup, testReference, false);

        // There's no text selected in the rich text area, so there's no link label to compute the link target from.
        // The dialog must not be validated with an empty link target that was not explicitly selected, otherwise the
        // user ends up with a link to the current page without noticing.
        LinkDialog linkDialog = this.editor.getToolBar().insertOrEditLink();
        assertEquals("Please select a value for the link location.", linkDialog.submitExpectingValidationFailure());

        // Closing the dialog asks for confirmation because the link label was filled in automatically while the
        // dialog was being validated.
        setup.getDriver().makeConfirmDialogSilent(true);
        linkDialog.cancel();

        assertSourceEquals("");
    }

    @Test
    @Order(8)
    void createLinkWithoutTargetButWithParameters(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "", "");
        edit(setup, testReference, false);

        // There's no text selected, so the link target is left empty, which means the current page. This is accepted
        // because the link has an anchor.
        LinkDialog linkDialog = this.editor.getToolBar().insertOrEditLink();
        linkDialog.setDisplayText("Anchor link").expandOptions().setAnchor("Section");
        linkDialog.submit();

        this.editor.getRichTextArea().sendKeys(Keys.RIGHT, Keys.ENTER);

        // Same with a query string instead of an anchor. Note that the link options keep their value from the
        // previous link, because the link dialog is reused, so the anchor has to be cleared explicitly.
        linkDialog = this.editor.getToolBar().insertOrEditLink();
        linkDialog.setDisplayText("Query string link").expandOptions().setAnchor("").setQueryString("a=b");
        linkDialog.submit();

        assertSourceEquals("""
            [[Anchor link>>||anchor="Section"]]

            [[Query string link>>||queryString="a=b"]]""");
    }

    @Test
    @Order(9)
    void createLinkAfterChangingResourceType(TestUtils setup, TestReference testReference)
    {
        setup.createPage(testReference, "", "");
        edit(setup, testReference, false);

        // Select a resource type without selecting a resource. The link dialog is reused, so it keeps the selected
        // resource type the next time it is opened.
        LinkDialog linkDialog = this.editor.getToolBar().insertOrEditLink();
        linkDialog.setResourceType("url");
        linkDialog.cancel();

        this.textArea.sendKeys("Foo", Keys.chord(Keys.SHIFT, Keys.HOME));
        assertEquals("Foo", this.textArea.getSelectedText());

        // Creating a new link targets the page that would be created from the selected text, so the resource type
        // goes back to the first type supported by the link dialog, which is the document resource type.
        linkDialog = this.editor.getToolBar().insertOrEditLink();
        linkDialog.waitForSelectedResource("doc:.Foo.WebHome");
        linkDialog.submit();

        assertSourceEquals("[[Foo>>doc:.Foo.WebHome]]");
    }
}
