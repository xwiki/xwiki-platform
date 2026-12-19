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
package org.xwiki.annotation.test.ui;

import java.awt.Insets;
import java.io.IOException;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.annotation.test.po.AnnotatableViewPage;
import org.xwiki.annotation.test.po.AnnotationsPane;
import org.xwiki.annotation.test.po.AnnotationsWindow;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.MultiUserTestUtils;
import org.xwiki.test.docker.junit5.ScreenshotComparator;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.CommentElement;
import org.xwiki.test.ui.po.CommentForm;
import org.xwiki.test.ui.po.CommentsTab;
import org.xwiki.test.ui.po.CopyOrRenameOrDeleteStatusPage;
import org.xwiki.test.ui.po.HistoryPane;
import org.xwiki.test.ui.po.ViewPage;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @version $Id$
 * @since 11.3RC1
 */
@UITest
class AnnotationsIT
{
    private static final String CONTENT = "It's an easy-to-edit website that will help you work better together. "
        + "This Wiki is made of pages sorted by spaces. You're currently in the Main space, looking at its home page "
        + "(WebHome).";

    private static final String ANNOTATED_TEXT_1 = "work better together";

    private static final String ANNOTATION_TEXT_1 = "XWiki motto";

    private static final String ANNOTATION_TEXT_1_UPDATED = "XWiki motto (updated)";

    private static final String ANNOTATED_TEXT_2 = "WebHome";

    private static final String ANNOTATION_TEXT_2 = "Every Space has it's own webhome";

    private static final String ANNOTATED_TEXT_3 = "Main space";

    private static final String ANNOTATION_TEXT_3 = "Each XWiki instance has a Main space";

    private static final String ANNOTATED_TEXT_4 = "easy-to-edit website";

    private static final String ANNOTATION_TEXT_4 = "Yes, we have our WYSIWYG";

    private static final String REPLY_TEXT = "Indeed, that's the motto";

    private static final String USER_NAME = "UserAnnotation";

    private static final String USER_PASS = "pass";

    private static final String SUPERADMIN = "XWiki.superadmin";

    /**
     * Shows the space between the annotation settings and the page content. The space above the settings is left out
     * because it shows the date of the last modification of the page.
     */
    private static final Insets PANE_MARGIN = new Insets(0, 0, 30, 0);

    @BeforeEach
    void setUp(TestUtils setup, TestReference testReference)
    {
        setup.loginAsSuperAdmin();

        setup.deletePage(testReference);

        setup.createUserAndLogin(USER_NAME, USER_PASS);
    }

    /**
     * This test creates a XWiki 1.0 syntax page and tries to add annotations to it and checks if the warning messages
     * are shown.
     */
    @Test
    @Order(1)
    void annotationsShouldNotBeShownInXWiki10Syntax(TestUtils setup, TestReference testReference)
    {
        AnnotatableViewPage annotatableViewPage = new AnnotatableViewPage(
            setup.createPage(testReference, "Some content", "AnnotationsTest in XWiki 1.0 Syntax", "xwiki/1.0"));

        annotatableViewPage.showAnnotationsPane();
        // Annotations are disabled in 1.0 Pages. This element should not be here
        assertTrue(annotatableViewPage.checkIfAnnotationsAreDisabled());
        annotatableViewPage.simulateCTRL_M();
        annotatableViewPage.waitforAnnotationWarningNotification();
    }

    @Test
    @Order(2)
    void addEditReplyToAndDeleteAnnotations(TestUtils setup, TestReference testReference)
    {
        AnnotatableViewPage annotatableViewPage =
            new AnnotatableViewPage(setup.createPage(testReference, CONTENT, null));
        CommentsTab commentsTab = annotatableViewPage.getWrappedViewPage().openCommentsDocExtraPane();

        // The close button of the creation dialog dismisses it, like its cancel button does.
        AnnotationsWindow annotationsWindow = annotatableViewPage.beginAddAnnotation(ANNOTATED_TEXT_1);
        annotationsWindow.clickCloseAnnotation();
        annotationsWindow.waitUntilClosed();

        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_1, ANNOTATION_TEXT_1);
        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_2, ANNOTATION_TEXT_2);
        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_3, ANNOTATION_TEXT_3);
        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_4, ANNOTATION_TEXT_4);

        int commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_1));
        assertTrue(commentsTab.hasEditButtonForCommentByID(commentId));
        assertTrue(commentsTab.hasDeleteButtonForCommentByID(commentId));
        assertEquals(ANNOTATION_TEXT_1, annotatableViewPage.getAnnotationContentByText(ANNOTATED_TEXT_1));
        commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_2));
        assertTrue(commentsTab.hasEditButtonForCommentByID(commentId));
        assertTrue(commentsTab.hasDeleteButtonForCommentByID(commentId));
        assertEquals(ANNOTATION_TEXT_2, annotatableViewPage.getAnnotationContentByText(ANNOTATED_TEXT_2));
        commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_3));
        assertTrue(commentsTab.hasEditButtonForCommentByID(commentId));
        assertTrue(commentsTab.hasDeleteButtonForCommentByID(commentId));
        assertEquals(ANNOTATION_TEXT_3, annotatableViewPage.getAnnotationContentByText(ANNOTATED_TEXT_3));
        commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_4));
        assertTrue(commentsTab.hasEditButtonForCommentByID(commentId));
        assertTrue(commentsTab.hasDeleteButtonForCommentByID(commentId));
        assertEquals(ANNOTATION_TEXT_4, annotatableViewPage.getAnnotationContentByText(ANNOTATED_TEXT_4));

        // Editing an annotation must also be saved as a minor version (like comments), not as a major version.
        commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_1));
        commentsTab.editCommentByID(commentId, ANNOTATION_TEXT_1_UPDATED);
        assertEquals(ANNOTATION_TEXT_1_UPDATED, commentsTab.getCommentContentByID(commentId));

        // It seems that there are some issues refreshing content while this tab is not open. This might be a bug in the
        // Annotations Application
        annotatableViewPage.showAnnotationsPane();

        // Reply to an annotation from its bubble: the reply is saved as a reply to the annotation comment.
        int commentId1 = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_1));
        CommentForm replyForm = annotatableViewPage.replyToAnnotationByText(ANNOTATED_TEXT_1);
        replyForm.addToContentField(REPLY_TEXT);
        replyForm.clickSubmit();
        assertEquals(commentId1, getReply(commentsTab, REPLY_TEXT).getReplyTo());

        // On a fresh page the annotation thread is collapsed: the "View thread" button of the annotation bubble expands
        // it in the Comments tab.
        annotatableViewPage = new AnnotatableViewPage(setup.gotoPage(testReference));
        commentsTab = annotatableViewPage.getWrappedViewPage().openCommentsDocExtraPane();
        annotatableViewPage.showAnnotationsPane();
        annotatableViewPage.clickShowAnnotations(true);
        assertEquals("View thread (1)", annotatableViewPage.viewAnnotationThreadByText(ANNOTATED_TEXT_1));
        // Only the displayed text is returned, so this also checks that the reply is visible.
        assertEquals(REPLY_TEXT, getReply(commentsTab, REPLY_TEXT).getContent());

        // Deleting an annotation from the Comments tab removes both the comment and the annotation.
        commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_4));
        commentsTab.deleteCommentByID(commentId);
        assertThat(commentsTab.getComments().stream().map(CommentElement::getContent).toList(),
            not(hasItem(ANNOTATION_TEXT_4)));
        annotatableViewPage = new AnnotatableViewPage(setup.gotoPage(testReference));
        annotatableViewPage.showAnnotationsPane();
        annotatableViewPage.clickShowAnnotations(true);
        assertEquals(3, annotatableViewPage.getAnnotationCount());

        // Deleting the other annotations from their bubble removes their highlight.
        annotatableViewPage.deleteAnnotationByText(ANNOTATED_TEXT_1);
        annotatableViewPage.deleteAnnotationByText(ANNOTATED_TEXT_2);
        annotatableViewPage.deleteAnnotationByText(ANNOTATED_TEXT_3);
        annotatableViewPage.waitUntilAnnotationCount(0);

        // None of the annotation operations above (add, edit, reply, delete) must create a major version: they must
        // all be saved as minor edits, consistently with comments. Since the history hides minor edits by default, the
        // only major version left must be "1.x", proving no operation created a major version.
        HistoryPane historyPane = annotatableViewPage.getWrappedViewPage().openHistoryDocExtraPane();
        assertEquals("1.11", historyPane.getCurrentVersion());
    }

    private CommentElement getReply(CommentsTab commentsTab, String content)
    {
        return commentsTab.getComments().stream().filter(c -> c.isReply() && content.equals(c.getContent()))
            .findFirst().orElseThrow();
    }

    /**
     * Verifies that a simple user can add an annotation on a nested page and on a terminal page, and delete it from its
     * bubble. For each of the two pages:
     * <ol>
     * <li>Log in as a simple user, create the page and open its Comments tab.</li>
     * <li>Select some text, press CTRL+M, write the annotation text and click "Add annotation".</li>
     * <li>Check that the annotated text is highlighted and that the annotation appears in the Comments tab.</li>
     * <li>Click on the highlighted text, press the "X" button of the annotation bubble and confirm the deletion.</li>
     * <li>Check that the highlighting disappears and, after reloading the page, that the annotation isn't in the
     * Comments tab anymore.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Annotations%20Tests/Add%20And%20Delete%20Annotations">Manual
     *     test: Add And Delete Annotations</a>
     */
    @Test
    @Order(3)
    void addAndDeleteAnnotationOnNestedAndTerminalPages(TestUtils setup, TestReference testReference)
    {
        // The test reference is the WebHome of a nested page; the terminal page is created as its child.
        DocumentReference terminalReference =
            new DocumentReference("TerminalPage", testReference.getLastSpaceReference());
        setup.deletePage(terminalReference);

        addAndDeleteAnnotation(setup, testReference);
        addAndDeleteAnnotation(setup, terminalReference);
    }

    private void addAndDeleteAnnotation(TestUtils setup, DocumentReference reference)
    {
        AnnotatableViewPage annotatableViewPage = new AnnotatableViewPage(setup.createPage(reference, CONTENT, null));
        CommentsTab commentsTab = annotatableViewPage.getWrappedViewPage().openCommentsDocExtraPane();

        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_1, ANNOTATION_TEXT_1);

        // Reading the annotation content waits for its highlight to be displayed.
        assertEquals(ANNOTATION_TEXT_1, annotatableViewPage.getAnnotationContentByText(ANNOTATED_TEXT_1));
        assertEquals(1, annotatableViewPage.getAnnotationCount());
        int commentId = annotatableViewPage.getCommentId(annotatableViewPage.getAnnotationIdByText(ANNOTATED_TEXT_1));
        assertEquals(ANNOTATION_TEXT_1, commentsTab.getCommentContentByID(commentId));

        annotatableViewPage.deleteAnnotationByText(ANNOTATED_TEXT_1);

        annotatableViewPage.waitUntilAnnotationCount(0);
        commentsTab = setup.gotoPage(reference).openCommentsDocExtraPane();
        assertThat(commentsTab.getComments().stream().map(CommentElement::getContent).toList(),
            not(hasItem(ANNOTATION_TEXT_1)));
    }

    @Test
    @Order(4)
    void showAnnotationsByClickingOnAQuote(TestUtils setup, TestReference testReference)
    {
        // Adds 200 'a' after the content to make sure the content is not on-screen when the comment pane is visible.
        // The intent is to make sure that clicking on the annotation quote makes the use jump to the corresponding
        // annotation (by following the anchor).
        String paddedContent = IntStream.rangeClosed(0, 200)
            .mapToObj(i -> "a")
            .collect(Collectors.joining("\n", CONTENT, ""));
        AnnotatableViewPage annotatableViewPage =
            new AnnotatableViewPage(setup.createPage(testReference, paddedContent, null));
        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_1, ANNOTATION_TEXT_1);

        // Force a page refresh to avoid having the annotations displayed.
        setup.getDriver().navigate().refresh();

        CommentsTab commentsTab = new ViewPage().openCommentsDocExtraPane();
        commentsTab.clickOnAnnotationQuote(0);
        annotatableViewPage = new AnnotatableViewPage(new ViewPage());
        annotatableViewPage.waitForAnnotationsDisplayed();
        assertTrue(annotatableViewPage.getAnnotationTextById(0).isDisplayed());
    }

    /**
     * Ensure that annotations are still displayed after the annotated page has been moved (renamed). This is a
     * regression test for the case where annotation targets used to point to the old document reference.
     */
    @Test
    @Order(5)
    void annotationsSurvivePageMove(TestUtils setup, TestReference testReference, ScreenshotComparator screenshots)
        throws IOException
    {
        AnnotatableViewPage annotatableViewPage =
            new AnnotatableViewPage(setup.createPage(testReference, CONTENT, null));

        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_1, ANNOTATION_TEXT_1);

        // Move the page to check that the annotations are still displayed afterward.
        CopyOrRenameOrDeleteStatusPage renameStatusPage = annotatableViewPage
            .getWrappedViewPage()
            .rename()
            .setNewTitle("NewName")
            .clickRenameButton()
            .waitUntilFinished();
        assertEquals("Done.", renameStatusPage.getInfoMessage());
        renameStatusPage.gotoNewPage();

        AnnotationsPane annotationsPane = annotatableViewPage.showAnnotationsPane();
        // Check the layout of the annotation settings, which differs on small screens.
        screenshots.assertMatches("annotationsPane", annotationsPane.getContainer(), PANE_MARGIN);
        setup.setBrowserWindowWidth(700);
        try {
            screenshots.assertMatches("annotationsPaneSmallScreen", annotationsPane.getContainer(), PANE_MARGIN);
        } finally {
            setup.maximizeBrowserWindow();
        }

        annotationsPane.clickShowAnnotations();
        annotatableViewPage.waitForAnnotationsDisplayed();
        assertEquals(1, annotatableViewPage.getAnnotationCount());
    }

    @Test
    @Order(6)
    void annotationsKeepTheAuthorsOfTheAnnotatedPage(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();
        setup.rest().savePage(testReference, CONTENT, null);
        assertAnnotatedPageAuthors(setup, testReference, SUPERADMIN);

        // Add an annotation as a user who is not the author of the page.
        setup.login(USER_NAME, USER_PASS);
        AnnotatableViewPage annotatableViewPage = new AnnotatableViewPage(setup.gotoPage(testReference));
        annotatableViewPage.addAnnotation(ANNOTATED_TEXT_1, ANNOTATION_TEXT_1);
        assertAnnotatedPageAuthors(setup, testReference, "xwiki:XWiki." + USER_NAME);
    }

    private void assertAnnotatedPageAuthors(TestUtils setup, TestReference testReference,
        String originalMetadataAuthor) throws Exception
    {
        Page page = setup.rest().get(testReference);
        // The REST author is the effective metadata author, and the modifier the content author.
        assertEquals(SUPERADMIN, page.getAuthor());
        assertEquals(SUPERADMIN, page.getModifier());
        assertEquals(originalMetadataAuthor, page.getOriginalMetadataAuthor());
    }

    // TODO: This test must currently be last. We can get back to a more natural order once XWIKI-9759 is fixed
    @Test
    @Order(7)
    void addAnnotationTranslation(TestUtils setup, TestReference testReference,
        LogCaptureConfiguration logCaptureConfiguration, MultiUserTestUtils multiUserSetup) throws Exception
    {
        setup.loginAsSuperAdmin();
        setup.setWikiPreference("multilingual", "true");
        setup.setWikiPreference("languages", "en,fr");

        LocalDocumentReference referenceFR = new LocalDocumentReference(testReference, Locale.FRENCH);
        LocalDocumentReference referenceEN = new LocalDocumentReference(testReference, Locale.ENGLISH);

        setup.createPage(referenceEN, "Some content in english.", "An english page");
        setup.createPage(referenceFR, "Un peu de contenu en français.", "Une page en français");

        AnnotatableViewPage viewPage = new AnnotatableViewPage(setup.gotoPage(referenceEN));
        viewPage.addAnnotation("Some", "English word.");

        viewPage = new AnnotatableViewPage(setup.gotoPage(referenceFR));
        // We cannot wait for success since the UI is in french...
        viewPage.addAnnotation("peu", "Un mot français", false);

        viewPage = new AnnotatableViewPage(setup.gotoPage(referenceEN));
        viewPage.showAnnotationsPane();
        viewPage.clickShowAnnotations();
        assertEquals("English word.", viewPage.getAnnotationContentByText("Some"));

        viewPage = new AnnotatableViewPage(setup.gotoPage(referenceFR));
        viewPage.showAnnotationsPane();
        viewPage.clickShowAnnotations();
        assertEquals("Un mot français", viewPage.getAnnotationContentByText("peu"));

        // The annotations are displayed on the translation the page shows, even when another translation was viewed
        // in another tab since the page was loaded.
        viewPage = new AnnotatableViewPage(setup.gotoPage(referenceEN));
        String frenchTab = multiUserSetup.openNewBrowserTab(setup.getCurrentExecutor().getBrowserHost());
        setup.gotoPage(referenceFR);
        multiUserSetup.switchToBrowserTab(multiUserSetup.getFirstTabHandle());
        viewPage.showAnnotationsPane();
        viewPage.clickShowAnnotations();
        assertEquals("English word.", viewPage.getAnnotationContentByText("Some"));

        // An annotation added there is added on that translation, and leaves the language chosen in the other tab.
        viewPage.addAnnotation("content in", "Other English words.");
        assertEquals("Other English words.", viewPage.getAnnotationContentByText("content in"));
        multiUserSetup.switchToBrowserTab(frenchTab);
        assertEquals("Une page en français", setup.gotoPage(testReference).getDocumentTitle());
        multiUserSetup.closeTabs();

        logCaptureConfiguration.registerExcludes(
            // Seems to only happen with the default configuration (Jetty Standalone/HSQLDB)
            "java.util.zip.ZipException: zip file is empty",
            "Failed to read resource [iscroll/"
        );
    }
}
