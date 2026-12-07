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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.By;
import org.xwiki.flamingo.skin.test.po.AttachmentsPane;
import org.xwiki.flamingo.skin.test.po.AttachmentsViewPage;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.AttachmentHistoryPage;
import org.xwiki.test.ui.po.BasePage;
import org.xwiki.test.ui.po.ComparePage;
import org.xwiki.test.ui.po.DeletePageOutcomePage;
import org.xwiki.test.ui.po.HistoryPane;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.diff.DocumentDiffSummary;
import org.xwiki.test.ui.po.diff.EntityDiff;
import org.xwiki.test.ui.po.diff.RawChanges;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests related to the attachments.
 *
 * @version $Id$
 * @since 11.3RC1
 */
@UITest(properties = {
    "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*:Test\\.Execute\\..*"
})
class AttachmentIT
{
    private static final String FIRST_ATTACHMENT = "SmallAttachment.txt";

    private static final String SECOND_ATTACHMENT = "SmallAttachment2.txt";

    private static final String IMAGE_ATTACHMENT = "image.gif";

    private static final String SMALL_SIZE_ATTACHMENT = "SmallSizeAttachment.png";

    private static final String CHOICE_EMPTY = "(empty)";

    /**
     * The default date format of the wiki ({@code yyyy/MM/dd HH:mm}).
     */
    private static final Pattern DATE_PATTERN = Pattern.compile("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}");

    @BeforeAll
    public void setup(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        // Make sure the timezone configuration the default value until XWIKI-21924 is fixed.
        setup.setPropertyInXWikiPreferences("timezone", "String", "");
        setup.createUser("User2", "pass", "");
        setup.createUserAndLogin("User1", "pass");
    }

    private File getFileToUpload(TestConfiguration testConfiguration, String filename)
    {
        return new File(testConfiguration.getBrowser().getTestResourcesPath(), "AttachmentIT/" + filename);
    }

    /**
     * Ensure that the attachment is properly deleted through the UI.
     *
     * @throws Exception in case of errors
     */
    @Test
    @Order(1)
    void uploadAttachments(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
        throws Exception
    {
        String testPageName = setup.serializeReference(testReference).split(":")[1];
        setup.rest().delete(testReference);
        setup.rest().savePage(testReference, "", "");
        Page page = setup.rest().get(testReference);
        // We make the page hidden as we identified some issues specific to hidden pages (see XWIKI-20093).
        // If it happens that some issues are specific to non-hidden pages, the test will need to be improved to
        // cover both cases (which will make the execution time of the test suite larger).
        page.setHidden(true);
        setup.rest().save(page);
        ViewPage viewPage = setup.gotoPage(testReference);
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();

        // Upload two attachments and check them
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, FIRST_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(FIRST_ATTACHMENT, "27B");
        attachmentsPane.clickHideProgress();
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, SECOND_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(SECOND_ATTACHMENT, "33B");
        attachmentsPane.clickHideProgress();
        assertEquals(2, attachmentsPane.getNumberOfAttachments());
        assertTrue(attachmentsPane.attachmentExistsByFileName(FIRST_ATTACHMENT));
        assertTrue(attachmentsPane.attachmentExistsByFileName(SECOND_ATTACHMENT));
        assertEquals("1.1", attachmentsPane.getLatestVersionOfAttachment(FIRST_ATTACHMENT));
        assertEquals("1.1", attachmentsPane.getLatestVersionOfAttachment(SECOND_ATTACHMENT));

        String attachmentURLScheme = String.format("%sdownload/%s/%%s?rev=1.1", setup.getBaseBinURL(),
            testPageName.replace('.', '/'));
        assertEquals(String.format(attachmentURLScheme, FIRST_ATTACHMENT),
            attachmentsPane.getAttachmentLink(FIRST_ATTACHMENT).getAttribute("href"));
        assertEquals(String.format(attachmentURLScheme, SECOND_ATTACHMENT),
            attachmentsPane.getAttachmentLink(SECOND_ATTACHMENT).getAttribute("href"));

        attachmentsPane.getAttachmentLink(FIRST_ATTACHMENT).click();
        assertEquals("This is a small attachment.", setup.getDriver().findElement(By.tagName("html")).getText());
        setup.getDriver().navigate().back();

        viewPage.waitForDocExtraPaneActive("Attachments");
        attachmentsPane.waitForAttachmentsLiveData();

        attachmentsPane.getAttachmentLink(SECOND_ATTACHMENT).click();
        assertEquals("This is another small attachment.", setup.getDriver().findElement(By.tagName("html")).getText());
        setup.getDriver().navigate().back();
        viewPage.waitForDocExtraPaneActive("Attachments");

        // Upload another version of the first attachment
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, "v2/" + FIRST_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(FIRST_ATTACHMENT);
        attachmentsPane.clickHideProgress();
        assertTrue(attachmentsPane.attachmentExistsByFileName(FIRST_ATTACHMENT));
        assertEquals("1.2", attachmentsPane.getLatestVersionOfAttachment(FIRST_ATTACHMENT));
        String attachmentURL = String.format("%sdownload/%s/%s?rev=1.2", setup.getBaseBinURL(),
            testPageName.replace('.', '/'), FIRST_ATTACHMENT);
        assertEquals(attachmentURL, attachmentsPane.getAttachmentLink(FIRST_ATTACHMENT).getAttribute("href"));
        attachmentsPane.getAttachmentLink(FIRST_ATTACHMENT).click();
        assertEquals("This is a small attachment v2.", setup.getDriver().findElement(By.tagName("html")).getText());
        setup.getDriver().navigate().back();
        viewPage.waitForDocExtraPaneActive("Attachments");
        attachmentsPane.waitForAttachmentsLiveData();

        // The history of the attachment lists both versions, oldest first.
        AttachmentHistoryPage historyPage = attachmentsPane.goToAttachmentHistory(FIRST_ATTACHMENT);
        assertEquals("1.1", historyPage.getVersion(1));
        assertEquals("1.2", historyPage.getVersion(2));
        assertEquals(27, historyPage.getSize(1));
        assertEquals(30, historyPage.getSize(2));
        assertEquals("User1", historyPage.getAuthor(1));
        assertEquals("User1", historyPage.getAuthor(2));
        assertThat(historyPage.getDate(1), matchesPattern(DATE_PATTERN));
        assertThat(historyPage.getDate(2), matchesPattern(DATE_PATTERN));
        setup.gotoPage(testReference);
        attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();

        attachmentsPane.deleteAttachmentByFileByName(FIRST_ATTACHMENT);
        assertEquals(1, attachmentsPane.getNumberOfAttachments());
        assertTrue(attachmentsPane.attachmentExistsByFileName(SECOND_ATTACHMENT));

        // Go back to the page so we can check that the right attachment has really been deleted
        setup.gotoPage(testReference);
        attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        assertEquals(1, attachmentsPane.getNumberOfAttachments());
        assertEquals(String.format(attachmentURLScheme, SECOND_ATTACHMENT),
            attachmentsPane.getAttachmentLink(SECOND_ATTACHMENT).getAttribute("href"));

        // Delete the remaining attachment from the attachments viewer, opened through the "More actions" menu.
        AttachmentsViewPage attachmentsViewPage = new AttachmentsViewPage();
        attachmentsPane = attachmentsViewPage.openAttachmentsViewerFromMoreActions();
        assertThat(attachmentsViewPage.getPageURL(), containsString("viewer=attachments"));
        attachmentsPane.deleteAttachmentByFileByName(SECOND_ATTACHMENT);
        setup.gotoPage(testReference);
        assertEquals(0, new AttachmentsViewPage().openAttachmentsDocExtraPane().getNumberOfAttachments());

        // Same on a terminal page.
        DocumentReference terminalReference =
            new DocumentReference("Terminal", testReference.getLastSpaceReference());
        setup.rest().delete(terminalReference);
        setup.rest().savePage(terminalReference, "", "");
        setup.attachFile(terminalReference, FIRST_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + FIRST_ATTACHMENT), true);
        setup.gotoPage(terminalReference);
        attachmentsViewPage = new AttachmentsViewPage();
        attachmentsPane = attachmentsViewPage.openAttachmentsViewerFromMoreActions();
        assertThat(attachmentsViewPage.getPageURL(), containsString("viewer=attachments"));
        attachmentsPane.deleteAttachmentByFileByName(FIRST_ATTACHMENT);
        setup.gotoPage(terminalReference);
        assertEquals(0, new AttachmentsViewPage().openAttachmentsDocExtraPane().getNumberOfAttachments());
    }

    @Test
    @Order(2)
    void attachAndViewGifImage(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
    {
        // Prepare the page to display the GIF image. We explicitly set the width to a value greater than the actual
        // image width because we want the code that resizes the image on the server side to be executed (even if the
        // image is not actually resized).
        setup.createPage(testReference, String.format("[[image:image.gif||width=%s]]", 142), "");

        // Attach the GIF image.
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, IMAGE_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(IMAGE_ATTACHMENT);
        assertTrue(attachmentsPane.attachmentExistsByFileName(IMAGE_ATTACHMENT));
    }

    @Test
    @Order(3)
    void diffWithDeletedAttachments(TestUtils setup, TestReference testReference,
        TestConfiguration testConfiguration) throws Exception
    {
        // v1.1
        setup.createPage(testReference, "", "");
        // v2.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v1.1/toto.txt"), true);
        // v3.1
        setup.deleteAttachement(testReference, "toto.txt");
        // Milliseconds are dropped from attachment date: if we create them too fast
        // we cannot rely on date to compare them. So make sure to wait at least 1 sec before continue the work.
        Thread.sleep(1000);
        // v4.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v2.1/toto.txt"), true);
        // v5.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v2.2/toto.txt"), false);
        // v6.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v2.3/toto.txt"), false);
        // v7.1
        setup.deleteAttachement(testReference, "toto.txt");

        ViewPage viewPage = setup.gotoPage(testReference);
        HistoryPane historyPane = viewPage.openHistoryDocExtraPane();
        ComparePage compare = historyPane.compare("1.1", "2.1");

        RawChanges rawChanges = compare.getChangesPane().getRawChanges();
        DocumentDiffSummary diffSummary = rawChanges.getDiffSummary();
        assertEquals(Collections.singletonList("toto.txt"),
            diffSummary.toggleAttachmentsDetails().getAddedAttachments());
        EntityDiff content = rawChanges.getEntityDiff("toto.txt");
        assertEquals(Arrays.asList("@@ -1,0 +1,1 @@", "+v1.1"), content.getDiff("Content"));

        viewPage = setup.gotoPage(testReference);
        historyPane = viewPage.openHistoryDocExtraPane();
        compare = historyPane.compare("2.1", "3.1");
        rawChanges = compare.getChangesPane().getRawChanges();
        diffSummary = rawChanges.getDiffSummary();
        assertEquals(Collections.singletonList("toto.txt"),
            diffSummary.toggleAttachmentsDetails().getRemovedAttachments());
        content = rawChanges.getEntityDiff("toto.txt");
        assertEquals(Arrays.asList("@@ -1,1 +1,0 @@", "-v1.1"), content.getDiff("Content"));

        viewPage = setup.gotoPage(testReference);
        historyPane = viewPage.openHistoryDocExtraPane();
        compare = historyPane.compare("5.1", "7.1");
        rawChanges = compare.getChangesPane().getRawChanges();
        diffSummary = rawChanges.getDiffSummary();
        assertEquals(Collections.singletonList("toto.txt"),
            diffSummary.toggleAttachmentsDetails().getRemovedAttachments());
        content = rawChanges.getEntityDiff("toto.txt");
        assertEquals(Arrays.asList("@@ -1,1 +1,0 @@", "-v2.2"), content.getDiff("Content"));

        viewPage = setup.gotoPage(testReference);
        historyPane = viewPage.openHistoryDocExtraPane();
        compare = historyPane.compare("2.1", "6.1");
        rawChanges = compare.getChangesPane().getRawChanges();
        diffSummary = rawChanges.getDiffSummary();
        assertEquals(Collections.singletonList("toto.txt"),
            diffSummary.toggleAttachmentsDetails().getModifiedAttachments());
        content = rawChanges.getEntityDiff("toto.txt");
        assertEquals(Arrays.asList("@@ -1,1 +1,1 @@", "-v<del>1</del>.<del>1</del>", "+v<ins>2</ins>.<ins>3</ins>"),
            content.getDiff("Content"));

    }

    /**
     * Ensure that an attachment is properly restored after a rollback of a page that has been restored from deletion.
     */
    @Test
    @Order(4)
    void rollbackAttachmentFromRestoredPage(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.deletePage(testReference);

        // v1.1
        setup.createPage(testReference, "");

        // v2.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v1.1/toto.txt"), true);
        // v3.1
        setup.attachFile(testReference, "toto.txt",
            getClass().getResourceAsStream("/AttachmentIT/testDiff/v2.1/toto.txt"), false);

        setup.deletePage(testReference);
        setup.gotoPage(testReference);

        DeletePageOutcomePage deletePageOutcomePage = new DeletePageOutcomePage();
        deletePageOutcomePage.getDeletedPagesEntries().get(0).clickRestore();

        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        assertTrue(attachmentsPane.attachmentExistsByFileName("toto.txt"));
        assertEquals("1.2", attachmentsPane.getLatestVersionOfAttachment("toto.txt"));
        attachmentsPane.getAttachmentLink("toto.txt").click();
        assertEquals("v2.1", setup.getDriver().findElement(By.tagName("html")).getText());

        ViewPage viewPage = setup.gotoPage(testReference);
        HistoryPane historyPane = viewPage.openHistoryDocExtraPane();
        historyPane.rollbackToVersion("2.1");
        attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        assertTrue(attachmentsPane.attachmentExistsByFileName("toto.txt"));
        assertEquals("1.3", attachmentsPane.getLatestVersionOfAttachment("toto.txt"));
        attachmentsPane.getAttachmentLink("toto.txt").click();
        assertEquals("v1.1", setup.getDriver().findElement(By.tagName("html")).getText());
    }

    @Test
    @Order(5)
    void filterAttachmentsLiveData(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.createPage(testReference, "", "");

        // Upload attachments with 2 different users.
        new AttachmentsViewPage().openAttachmentsDocExtraPane();
        setup.attachFile(testReference, FIRST_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + FIRST_ATTACHMENT), false);
        setup.attachFile(testReference, SECOND_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + SECOND_ATTACHMENT), false);

        setup.login("User2", "pass");
        setup.gotoPage(testReference);
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        setup.attachFile(testReference, SMALL_SIZE_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + SMALL_SIZE_ATTACHMENT), false);

        attachmentsPane.filterColumn(2, "SmallAttachment");
        assertEquals(2, attachmentsPane.getNumberOfAttachmentsDisplayed());
        attachmentsPane.filterColumn(2, " ");

        attachmentsPane.filterColumn(1, "Image");
        assertEquals(1, attachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(SMALL_SIZE_ATTACHMENT, attachmentsPane.getAttachmentNameByIndex(1));
        attachmentsPane.filterColumn(1, "Text");
        assertEquals(2, attachmentsPane.getNumberOfAttachmentsDisplayed());
        attachmentsPane.filterColumn(1, CHOICE_EMPTY);

        attachmentsPane.filterColumn(3, "Tiny");
        assertEquals(2, attachmentsPane.getNumberOfAttachmentsDisplayed());
        attachmentsPane.filterColumn(3, "Small");
        assertEquals(1, attachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(SMALL_SIZE_ATTACHMENT, attachmentsPane.getAttachmentNameByIndex(1));
        attachmentsPane.filterColumn(3, CHOICE_EMPTY);

        attachmentsPane.filterColumn(5, "User1");
        assertEquals(2, attachmentsPane.getNumberOfAttachmentsDisplayed());
        attachmentsPane.filterColumn(5, "User2");
        assertEquals(1, attachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(SMALL_SIZE_ATTACHMENT, attachmentsPane.getAttachmentNameByIndex(1));
        attachmentsPane.filterColumn(5, " ");

        String firstAttachUploadDate = attachmentsPane.getDateOfLastUpload(FIRST_ATTACHMENT);
        List<String> uploadDates =
            Arrays.asList(firstAttachUploadDate, attachmentsPane.getDateOfLastUpload(SECOND_ATTACHMENT),
                attachmentsPane.getDateOfLastUpload(SMALL_SIZE_ATTACHMENT));
        attachmentsPane.filterColumn(4, firstAttachUploadDate);
        long expected = uploadDates.stream().filter(d -> d.equals(firstAttachUploadDate)).count();
        assertEquals(expected, attachmentsPane.getNumberOfAttachmentsDisplayed());
        attachmentsPane.filterColumn(4, " ");
    }

    @Test
    @Order(6)
    void addAttachmentsMacroToPageContent(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();

        DocumentReference attachmentsDocRef =
            new DocumentReference("PageWithAttachments", testReference.getLastSpaceReference());
        setup.createPage(attachmentsDocRef, "", "");
        setup.attachFile(attachmentsDocRef, FIRST_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + FIRST_ATTACHMENT), false);
        setup.attachFile(attachmentsDocRef, SECOND_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + SECOND_ATTACHMENT), false);
        setup.attachFile(attachmentsDocRef, IMAGE_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + IMAGE_ATTACHMENT), false);

        ViewPage viewPage = setup.createPage(testReference, getAttachmentsMacroContent(attachmentsDocRef), "");

        setup.attachFile(testReference, FIRST_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + FIRST_ATTACHMENT), false);
        setup.attachFile(testReference, SECOND_ATTACHMENT,
            getClass().getResourceAsStream("/AttachmentIT/" + SECOND_ATTACHMENT), false);

        viewPage.reloadPage();
        AttachmentsPane pageAttachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        AttachmentsPane macroAttachmentsPane = new AttachmentsPane("testAttachments");

        // Check the delete action with multiple attachments liveData displayed.
        assertEquals(3, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(2, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());
        macroAttachmentsPane.deleteAttachmentByFileByName(FIRST_ATTACHMENT);
        assertEquals(2, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(2, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());

        pageAttachmentsPane.deleteAttachmentByFileByName(FIRST_ATTACHMENT);
        assertEquals(2, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(1, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());

        // Check filtering with multiple attachments liveData displayed.
        macroAttachmentsPane.filterColumn(2, IMAGE_ATTACHMENT);
        assertEquals(1, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(1, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());
        macroAttachmentsPane.filterColumn(2, " ");

        pageAttachmentsPane.filterColumn(2, SECOND_ATTACHMENT);
        assertEquals(2, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(1, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());
        pageAttachmentsPane.filterColumn(2, " ");

        macroAttachmentsPane.filterColumn(1, "Image");
        assertEquals(1, macroAttachmentsPane.getNumberOfAttachmentsDisplayed());
        assertEquals(1, pageAttachmentsPane.getNumberOfAttachmentsDisplayed());
        macroAttachmentsPane.filterColumn(1, CHOICE_EMPTY);
    }

    @Test
    @Order(7)
    void addSeveralAttachmentsAtOnce(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
    {
        setup.loginAsSuperAdmin();
        setup.createPage(testReference, "");

        // Upload 4 files at once.
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        attachmentsPane.setFilesToUpload(List.of(
            getFileToUpload(testConfiguration, FIRST_ATTACHMENT).getAbsolutePath(),
            getFileToUpload(testConfiguration, SECOND_ATTACHMENT).getAbsolutePath(),
            getFileToUpload(testConfiguration, IMAGE_ATTACHMENT).getAbsolutePath(),
            getFileToUpload(testConfiguration, SMALL_SIZE_ATTACHMENT).getAbsolutePath()
        ));
        // Wait for the last file to be uploaded.
        attachmentsPane.waitForUploadToFinish(SMALL_SIZE_ATTACHMENT);

        assertEquals(4, attachmentsPane.getNumberOfAttachments());
    }

    /**
     * Check the display of delete attachment message when it contains special characters.
     */
    @Test
    @Order(8)
    void deleteAttachmentWithSpecialChar(TestUtils setup, TestReference testReference)
    {
        setup.loginAsSuperAdmin();
        setup.createPage(testReference, "Empty content");
        String attachmentName = "<img src=x>";
        AttachmentReference attachmentReference = new AttachmentReference(attachmentName, testReference);
        setup.gotoPage(attachmentReference, "delattachment");
        BasePage basePage = new BasePage();
        assertEquals(String.format("Error\n"
                + "Failed to delete attachment %s\n"
                + "This attachment does not exist.", attachmentName),
                basePage.getXWikiMessageContent());
    }

    @Test
    @Order(9)
    void checkEscapingInAttachmentName(TestUtils setup, TestReference testReference, @TempDir Path temporaryDirectory)
        throws IOException
    {
        setup.loginAsSuperAdmin();

        // We shouldn't store files with special characters in the repository, since some filesystems don't support it.
        // Instead, we create the file during the test. We create it under a @TempDir directory so that it doesn't leak
        // outside the build "target" directory.
        Path unescapedFile = Files.createTempFile(temporaryDirectory, "<strong>", null);
        String unescapedFileName = unescapedFile.getFileName().toString();

        setup.createPage(testReference, "Empty content");
        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();

        attachmentsPane.setFileToUpload(unescapedFile.toString(), true);
        attachmentsPane.waitForUploadToFinish(unescapedFileName);
        attachmentsPane.clickHideProgress();

        assertTrue(attachmentsPane.attachmentExistsByFileName(unescapedFileName));
        attachmentsPane.deleteAttachmentByFileByName(unescapedFileName);
    }

    private String getAttachmentsMacroContent(DocumentReference docRef)
    {
        return "{{velocity}}\n"
            + "#template('attachment_macros.vm')\n"
            + "#set($attachmentsDoc = $xwiki.getDocument(\"" + docRef + "\"))\n"
            + "#showAttachmentsLiveData($attachmentsDoc 'testAttachments')\n"
            + "{{/velocity}}";
    }

    @Test
    @Order(10)
    void attachmentContentLocation(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
        throws Exception
    {
        setup.createPage(testReference, "", "");

        AttachmentsPane attachmentsPane = new AttachmentsViewPage().openAttachmentsDocExtraPane();
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, FIRST_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(FIRST_ATTACHMENT);
        assertTrue(attachmentsPane.attachmentExistsByFileName(FIRST_ATTACHMENT));

        // Make sure the content of the attachment is actually referencing the last version in the history storage
        assertEquals("fv1.1.txt",
            StringUtils.substringAfterLast(setup.executeWikiPlain(
                """
                    {{groovy}}
                      println(xwiki.getDocument('%s').document.getAttachment('%s')
                        .getAttachmentContent(xcontext.context).storageBlob.getPath())
                    {{/groovy}}
                    """
                    .formatted(setup.serializeReference(testReference), FIRST_ATTACHMENT),
                Syntax.XWIKI_2_1), '/'));
    }

    /**
     * Verifies that two files can be uploaded, one after the other, from the attachments viewer opened through "More
     * actions", as a simple user and as an administrator, on both a nested (WebHome) page and a terminal page.
     * <ol>
     * <li>Create an empty WebHome page and an empty terminal page for each user.</li>
     * <li>Log in as a simple user and, on each of its pages, do the following steps.</li>
     * <li>Go to the page and click More actions &gt; Attachments: the attachments viewer opens.</li>
     * <li>Browse for a file and wait for its upload to finish, then click "Hide Upload Status".</li>
     * <li>Upload a second file the same way.</li>
     * <li>Check that both files are attached and appear in the list.</li>
     * <li>Log in as an administrator and repeat these steps on the administrator's pages.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Web%20Tests/Attach%20Two%20Files%20from%20Menu">Manual
     *     test: Attach Two Files from Menu</a>
     */
    @Test
    @Order(11)
    void uploadTwoAttachmentsFromMoreActions(TestUtils setup, TestReference testReference,
        TestConfiguration testConfiguration) throws Exception
    {
        setup.loginAsSuperAdmin();
        // Each user gets its own WebHome and terminal pages, so that each run starts without attachments.
        List<DocumentReference> simpleUserPages = createEmptyPages(setup, testReference, "SimpleUser");
        List<DocumentReference> adminPages = createEmptyPages(setup, testReference, "Admin");

        setup.loginAs(StandardUser.SIMPLE);
        for (DocumentReference reference : simpleUserPages) {
            uploadTwoAttachmentsFromViewer(setup, reference, testConfiguration);
        }

        setup.loginAs(StandardUser.ADMIN);
        for (DocumentReference reference : adminPages) {
            uploadTwoAttachmentsFromViewer(setup, reference, testConfiguration);
        }
    }

    private List<DocumentReference> createEmptyPages(TestUtils setup, TestReference testReference, String spaceName)
        throws Exception
    {
        SpaceReference spaceReference = new SpaceReference(spaceName, testReference.getLastSpaceReference());
        List<DocumentReference> references = List.of(new DocumentReference("WebHome", spaceReference),
            new DocumentReference("Terminal", spaceReference));
        for (DocumentReference reference : references) {
            setup.rest().delete(reference);
            setup.rest().savePage(reference, "", "");
        }
        return references;
    }

    private void uploadTwoAttachmentsFromViewer(TestUtils setup, DocumentReference reference,
        TestConfiguration testConfiguration)
    {
        setup.gotoPage(reference);
        AttachmentsViewPage attachmentsViewPage = new AttachmentsViewPage();
        AttachmentsPane attachmentsPane = attachmentsViewPage.openAttachmentsViewerFromMoreActions();
        assertThat(attachmentsViewPage.getPageURL(), containsString("viewer=attachments"));

        // Cancelling the native file dialog is not automated: WebDriver cannot drive that dialog, and cancelling it on
        // an empty file input fires no event that the uploader listens to.
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, FIRST_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(FIRST_ATTACHMENT, "27B");
        attachmentsPane.clickHideProgress();
        attachmentsPane.setFileToUpload(getFileToUpload(testConfiguration, SECOND_ATTACHMENT).getAbsolutePath());
        attachmentsPane.waitForUploadToFinish(SECOND_ATTACHMENT, "33B");

        assertTrue(attachmentsPane.attachmentExistsByFileName(FIRST_ATTACHMENT));
        assertTrue(attachmentsPane.attachmentExistsByFileName(SECOND_ATTACHMENT));
        assertEquals(2, attachmentsPane.getNumberOfAttachmentsDisplayed());
    }
}
