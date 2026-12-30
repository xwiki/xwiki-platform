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
import org.xwiki.administration.test.po.SyntaxesAdministrationSectionPage;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.panels.test.po.DocumentInformationPanel;
import org.xwiki.rest.model.jaxb.Page;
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
    private static final String XHTML_10 = "xhtml/1.0";

    /**
     * Change the document syntax from the Information tab while viewing the document.
     */
    @Test
    @Order(1)
    void changeDocumentSyntax(TestUtils setup, TestReference testReference) throws Exception
    {
        // Enable the plain syntax. Use REST rather than the objectadd action: the latter redirects to the object
        // editor, which locks the configuration page for the current user (guest here) and so hides the Syntaxes
        // administration section from the other users (see changeDocumentSyntaxWithConversion).
        setup.rest().addObject(new LocalDocumentReference("Rendering", "RenderingConfig"),
            "Rendering.RenderingConfigClass", "disabledSyntaxes",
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
     * Verify that the syntax of a page can be changed from the Information tab, converting its content, and saved.
     * <ol>
     * <li>Create a page in XWiki 2.1 with a heading and some bold text.</li>
     * <li>Log in as Admin.</li>
     * <li>Enable the XHTML 1.0 syntax from Administer Wiki &gt; Editing &gt; Syntaxes.</li>
     * <li>Go to the page and open the Information tab: the syntax is XWiki 2.1.</li>
     * <li>Edit the syntax and select XHTML 1.0.</li>
     * <li>Accept the conversion of the content.</li>
     * <li>Save the syntax: the Information tab shows XHTML 1.0.</li>
     * <li>Check that the page is stored with the new syntax and its content converted to it.</li>
     * <li>Edit the page in Wiki mode: the Page Syntax of the information panel is XHTML 1.0 and the content is
     * written in it.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Other%20Tests/Change%20page%20syntax%20from%20Information%20tab">Manual test: Change page syntax from Information tab</a>
     */
    @Test
    @Order(2)
    void changeDocumentSyntaxWithConversion(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();
        setup.deletePage(testReference);
        setup.createPage(testReference, "= First heading =\n\nParagraph containing some **bold content**.", "");

        try {
            setup.loginAs(StandardUser.ADMIN);

            // The manual test installs and enables CommonMark Markdown, a contributed extension: XHTML 1.0, shipped
            // with XWiki and disabled by default, checks the same conversion.
            SyntaxesAdministrationSectionPage syntaxesAdministration = SyntaxesAdministrationSectionPage.gotoPage();
            syntaxesAdministration.enableSyntax(XHTML_10);
            assertTrue(syntaxesAdministration.isSyntaxEnabled(XHTML_10));

            InformationPane informationPane = setup.gotoPage(testReference).openInformationDocExtraPane();
            assertEquals("XWiki 2.1", informationPane.getSyntax());

            DocumentSyntaxPropertyPane syntaxPane = informationPane.editSyntax();
            SyntaxConversionConfirmationModal confirmationModal =
                syntaxPane.getSyntaxPicker().selectSyntaxById(XHTML_10);

            confirmationModal.confirmSyntaxConversion();

            syntaxPane.clickSave();
            assertEquals("XHTML 1.0", syntaxPane.getDisplayValue());

            // The page is saved with the new syntax and its content converted to it.
            String expectedContent = "<h1 id=\"HFirstheading\" class=\"wikigeneratedid\">"
                + "<span>First heading</span></h1><p>Paragraph containing some <strong>bold content</strong>.</p>";
            Page page = setup.rest().get(testReference);
            assertEquals(XHTML_10, page.getSyntax());
            assertEquals(expectedContent, page.getContent());

            WikiEditPage wikiEditPage = WikiEditPage.gotoPage(testReference);
            assertEquals(XHTML_10, new DocumentInformationPanel().getSyntaxPicker().getSelectedSyntax());
            assertEquals(expectedContent, wikiEditPage.getExactContent());
            wikiEditPage.clickCancel();
        } finally {
            // Disable the syntax again, removing the configuration saved from the administration.
            setup.loginAsSuperAdmin();
            setup.deleteObject("Rendering", "RenderingConfig", "Rendering.RenderingConfigClass", 0);
        }
    }
}
