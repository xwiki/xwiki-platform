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
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.xwiki.ckeditor.test.po.AutocompleteDropdown;
import org.xwiki.ckeditor.test.po.LinkDialog;
import org.xwiki.ckeditor.test.po.LinkPickerModal;
import org.xwiki.ckeditor.test.po.LinkTreeElement;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.WikisSource;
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
    private static final String MAIN_WIKI = "xwiki";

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

        // Verify that the content matches what we did using CKEditor.
        assertSourceEquals("""
            [[subPage>>doc:subPage]]

            [[text.txt>>attach:subPage@text.txt]]

            [[Page>>doc:subPage]]

            [[File>>attach:subPage@text.txt]]

            [[Google>>http://google.ro]]""");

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

    /**
     * Verify that links entered in XWiki syntax from the Source mode are kept when switching back to WYSIWYG and,
     * once saved, point to the right pages, attachments and URLs.
     * <ol>
     * <li>Create the nested pages {@code a} and {@code a.b}, the terminal page {@code a.b.c}, an attachment on
     * {@code a} and one on {@code a.b}, and {@code Main.WebHome} if it doesn't exist.</li>
     * <li>Create the home page of a subwiki.</li>
     * <li>Edit the page of the test with CKEditor.</li>
     * <li>In Source mode, enter links in XWiki syntax: to pages (with and without label, bold label, space), to the
     * subwiki, opening in a new window, to URLs, to an email address, image links and links to attachments.</li>
     * <li>Switch back to WYSIWYG and to Source again: the links are kept.</li>
     * <li>Save and view the page, then check its text and the target of every link, in order.</li>
     * <li>Check that the link that opens in a new window keeps its {@code rel} parameter.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Use%20XWiki%20link%20syntax%20in%20CKEditor">
     *      Manual test: Use XWiki link syntax in CKEditor</a>
     */
    @ParameterizedTest
    @WikisSource(mainWiki = false)
    @Order(10)
    void useXWikiLinkSyntax(WikiReference subwiki, TestUtils setup, TestReference testReference) throws Exception
    {
        // The edited page is the page of the test (instead of the nested page "test"). The links to Main.WebHome need
        // that page too.
        DocumentReference mainPage = new DocumentReference(MAIN_WIKI, "Main", "WebHome");
        if (!setup.rest().exists(mainPage)) {
            setup.createPage(mainPage, "", "Main Home");
        }
        DocumentReference pageA = new DocumentReference(MAIN_WIKI, "a", "WebHome");
        setup.createPage(pageA, "", "Page A");
        setup.attachFile(pageA, "1.png", getClass().getResourceAsStream("/image.gif"), false);
        DocumentReference pageB = new DocumentReference(MAIN_WIKI, List.of("a", "b"), "WebHome");
        setup.createPage(pageB, "", "Page B");
        setup.attachFile(pageB, "2.png", getClass().getResourceAsStream("/otherImage.gif"), false);
        setup.createPage(new DocumentReference(MAIN_WIKI, List.of("a", "b"), "c"), "", "Page C");
        // The test framework provides the subwiki, since creating a wiki needs wiki creation rights.
        setup.createPage(new DocumentReference(subwiki.getName(), "Main", "WebHome"), "", "Subwiki Home");
        // Creating the page above navigated to the subwiki, which TestUtils now considers as the current wiki, while
        // the edited page is in the main wiki.
        setup.setCurrentWiki(MAIN_WIKI);

        WYSIWYGEditPage editPage = edit(setup, testReference, false);

        String content = String.join("\n",
            "Link to a page in the current Space [[Main.WebHome]]",
            "Link with a label [[Click here>>a.b.WebHome]]",
            "Link with bold label [[**Bold label**>>Main.WebHome]]",
            "Link to a page with the space specified [[a.WebHome]]",
            "Link to a subwiki [[" + subwiki.getName() + ":Main.WebHome]]",
            "Link that opens in a new window [[New window>>Main.WebHome||rel=\"__blank\"]]",
            "Link to a URL directly in the text This is a URL: http://xwiki.org",
            "Link to a URL [[http://xwiki.org]]",
            "Link to a URL with a label [[XWiki>>http://xwiki.org]]",
            "Link to an email address [[john.doe@example.com>>mailto:john.doe@example.com]]",
            "Image Link [[image:a.b@2.png>>Main.WebHome]]",
            "Image Link with image parameters [[[[image:a@1.png||queryString=\"width=26&height=26\" height=\"26\" "
                + "width=\"26\"]]>>Main.WebHome]]",
            "Link to an attachment on the current page [[Link attachment a>>attach:a@1.png]]",
            "Link to an attachment in a different page [[Link attachment b>>attach:a.b@2.png]]",
            "Link in wysiwyg [[GOOGLE>>url:http://WWW.GOOGLE.RO]]",
            "[[label to a >>a.WebHome]]",
            "[[label to page a>>.a]]",
            "[[a.b.c]]");
        setSource(content);

        // The links are kept when switching back from WYSIWYG to Source.
        assertSourceEquals(content);

        // The targets of all the links are checked in order, since several links have the same label (for example
        // "Main").
        ViewPage viewPage = editPage.clickSaveAndView();
        assertEquals(String.join("\n",
            "Link to a page in the current Space Main",
            "Link with a label Click here",
            "Link with bold label Bold label",
            "Link to a page with the space specified a",
            "Link to a subwiki Main",
            "Link that opens in a new window New window",
            "Link to a URL directly in the text This is a URL: http://xwiki.org",
            "Link to a URL http://xwiki.org",
            "Link to a URL with a label XWiki",
            "Link to an email address john.doe@example.com",
            "Image Link",
            "Image Link with image parameters",
            "Link to an attachment on the current page Link attachment a",
            "Link to an attachment in a different page Link attachment b",
            "Link in wysiwyg GOOGLE",
            "label to a ",
            "label to page a",
            "c"), viewPage.getContent());
        String testPagePath = testReference.getSpaceReferences().stream().map(EntityReference::getName)
            .collect(Collectors.joining("/"));
        assertEquals(List.of(
            "/xwiki/bin/view/Main/",
            "/xwiki/bin/view/a/b/",
            "/xwiki/bin/view/Main/",
            "/xwiki/bin/view/a/",
            "/xwiki/wiki/" + subwiki.getName() + "/view/Main/",
            "/xwiki/bin/view/Main/",
            "http://xwiki.org",
            "http://xwiki.org",
            "http://xwiki.org",
            "mailto:john.doe@example.com",
            "/xwiki/bin/view/Main/",
            "/xwiki/bin/view/Main/",
            "/xwiki/bin/download/" + testPagePath + "/a/WebHome/1.png",
            "/xwiki/bin/download/a/b/WebHome/2.png?rev=1.1",
            "http://WWW.GOOGLE.RO",
            "/xwiki/bin/view/a/",
            // The page "a" under the edited page doesn't exist: wanted link.
            "/xwiki/bin/create/" + testPagePath + "/a/WebHome?parent=" + String.join(".", testPagePath.split("/"))
                + ".WebHome",
            "/xwiki/bin/view/a/b/c"), viewPage.getContentLinkTargets());
        // The link that opens in a new window keeps its rel parameter, completed by the rendering.
        assertEquals("__blank noopener noreferrer", viewPage.getContentLinkAttribute("New window", "rel"));
    }
}
