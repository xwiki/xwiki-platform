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

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.test.docker.junit5.SubWikiTestUtils;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.DocumentSyntaxPicker;
import org.xwiki.test.ui.po.DocumentSyntaxPicker.SyntaxConversionConfirmationModal;
import org.xwiki.test.ui.po.DocumentSyntaxPropertyPane;
import org.xwiki.test.ui.po.InformationPane;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WikiEditPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Functional tests for the document information tab at the bottom of the page.
 *
 * @version $Id$
 * @since 12.6.3
 * @since 12.9RC1
 */
@UITest
public class InformationIT
{
    private static final String SUBWIKI = "informationsubwiki";

    /**
     * Change the document syntax from the Information tab while viewing the document.
     */
    @Test
    @Order(1)
    void changeDocumentSyntax(TestUtils setup, TestReference testReference) throws Exception
    {
        // Enable the plain syntax.
        setup.addObject("Rendering", "RenderingConfig", "Rendering.RenderingConfigClass", "disabledSyntaxes",
            "xdom+xml/current,xhtml/1.0,xwiki/2.0,xhtml/5,html/5.0");
        setup.deletePage(testReference);

        try {
            ViewPage viewPage = setup.createPage(testReference, "one **two** three", "");
            assertEquals("one two three", viewPage.getContent());
            assertTrue(viewPage.contentContainsElement(By.xpath(".//strong[. = 'two']")));

            InformationPane informationPane = viewPage.openInformationDocExtraPane();
            assertEquals("XWiki 2.1", informationPane.getSyntax());

            DocumentSyntaxPropertyPane syntaxPane = informationPane.editSyntax();
            DocumentSyntaxPicker syntaxPicker = syntaxPane.getSyntaxPicker();

            assertEquals(Arrays.asList("plain/1.0", "xwiki/2.1"), syntaxPicker.getAvailableSyntaxes());
            assertEquals("xwiki/2.1", syntaxPicker.getSelectedSyntax());

            SyntaxConversionConfirmationModal confirmationModal = syntaxPicker.selectSyntaxById("plain/1.0");
            confirmationModal.confirmSyntaxConversion();

            // Verify that the document content was refreshed using the new syntax.
            assertEquals("one two three", viewPage.getContent());
            assertFalse(viewPage.contentContainsElement(By.xpath(".//strong[. = 'two']")));

            // Cancel the syntax change and verify that the content is refreshed.
            syntaxPane.clickCancel();
            assertEquals("XWiki 2.1", syntaxPane.getDisplayValue());
            assertEquals("one two three", viewPage.getContent());
            assertTrue(viewPage.contentContainsElement(By.xpath(".//strong[. = 'two']")));

            // Change the syntax again, this time without doing the conversion.
            syntaxPicker = syntaxPane.clickEdit().getSyntaxPicker();
            confirmationModal = syntaxPicker.selectSyntaxById("plain/1.0");
            confirmationModal.rejectSyntaxConversion();

            // Verify that the document content was refreshed using the new syntax.
            assertEquals("one **two** three", viewPage.getContent());

            syntaxPane.clickSave();
            assertEquals("Plain 1.0", syntaxPane.getDisplayValue());

            // Verify that the syntax change has been persisted.
            viewPage = setup.gotoPage(testReference);
            assertEquals("one **two** three", viewPage.getContent());

            informationPane = viewPage.openInformationDocExtraPane();
            assertEquals("Plain 1.0", informationPane.getSyntax());
        } finally {
            // Disable back the plain syntax.
            setup.deleteObject("Rendering", "RenderingConfig", "Rendering.RenderingConfigClass", 0);
        }
    }

    /**
     * Copy the reference of a page from the Information tab and use it in a macro, from the same wiki (local
     * reference) and from a subwiki (reference for all wikis), as a simple user and as an administrator.
     * <ol>
     * <li>Create a subwiki.</li>
     * <li>Log in as a simple user.</li>
     * <li>Go to a page and open the Information tab: it shows the local reference of the page.</li>
     * <li>Copy the reference to the clipboard: the "Reference copied to clipboard" message is displayed.</li>
     * <li>Edit another page with the Wiki editor, write an Include macro, paste the copied reference as its
     * {@code reference} parameter, then save and view: the macro displays the referenced page.</li>
     * <li>Go back to the referenced page, display the reference for all wikis and copy it.</li>
     * <li>Edit a page of the subwiki in the same way: the macro displays the page of the main wiki.</li>
     * <li>Log in as an administrator and repeat the scenario with other pages.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Web%20Tests/Copy%20page%20reference">Manual test: Copy page
     *      reference</a>
     */
    @Test
    @Order(2)
    void copyPageReference(TestUtils setup, TestReference testReference, SubWikiTestUtils subWikiSetup)
        throws Exception
    {
        setup.loginAsSuperAdmin();
        // The subwiki is created once, through the test framework, for both users.
        subWikiSetup.createWiki(SUBWIKI);

        // The manual test is run as a simple user and as an administrator.
        setup.loginAs(StandardUser.SIMPLE);
        assertPageReferenceCopied(setup, testReference, "User");

        setup.loginAs(StandardUser.ADMIN);
        assertPageReferenceCopied(setup, testReference, "Admin");
    }

    private void assertPageReferenceCopied(TestUtils setup, TestReference testReference, String userType)
        throws Exception
    {
        // Each user gets its own pages, so that the pages edited by the previous user don't matter.
        DocumentReference referencedPage =
            new DocumentReference(userType + "Referenced", testReference.getLastSpaceReference());
        DocumentReference localPage = new DocumentReference(userType + "Local", testReference.getLastSpaceReference());
        DocumentReference subWikiPage =
            new DocumentReference(localPage.getLocalDocumentReference(), new WikiReference(SUBWIKI));
        String referencedContent = "Content of the page referenced by " + userType;
        setup.rest().savePage(referencedPage, referencedContent, "");
        setup.rest().delete(localPage);
        setup.rest().delete(subWikiPage);

        InformationPane informationPane = setup.gotoPage(referencedPage).openInformationDocExtraPane();
        assertEquals(setup.serializeLocalReference(referencedPage), informationPane.getPageReference());

        informationPane.copyPageReference();

        assertEquals(referencedContent, pasteReferenceInIncludeMacro(localPage).getContent());

        informationPane = setup.gotoPage(referencedPage).openInformationDocExtraPane();
        informationPane.togglePageReferenceScope();
        assertEquals(setup.serializeReference(referencedPage), informationPane.getPageReference());
        informationPane.copyPageReference();

        try {
            assertEquals(referencedContent, pasteReferenceInIncludeMacro(subWikiPage).getContent());
        } finally {
            // Going to a page of the subwiki makes it the current wiki of the test setup: switch back to the main wiki
            // for the rest of the test and the next tests.
            setup.setCurrentWiki(referencedPage.getWikiReference().getName());
        }
    }

    private ViewPage pasteReferenceInIncludeMacro(DocumentReference pageReference)
    {
        WikiEditPage wikiEditPage = WikiEditPage.gotoPage(pageReference);
        wikiEditPage.setContent("{{include reference=\"");
        wikiEditPage.sendKeys(Keys.chord(Keys.CONTROL, "v"));
        wikiEditPage.sendKeys("\"/}}");
        return wikiEditPage.clickSaveAndView();
    }
}
