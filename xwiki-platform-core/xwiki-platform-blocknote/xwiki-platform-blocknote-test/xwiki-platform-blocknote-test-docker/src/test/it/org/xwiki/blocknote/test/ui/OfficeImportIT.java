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
package org.xwiki.blocknote.test.ui;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Keys;
import org.xwiki.administration.test.po.AdministrationPage;
import org.xwiki.blocknote.test.po.BlockNoteInplaceEditPage;
import org.xwiki.blocknote.test.po.BlockNoteRichTextArea;
import org.xwiki.blocknote.test.po.SlashMenu;
import org.xwiki.officeimporter.test.po.OfficeServerAdministrationSectionPage;
import org.xwiki.rest.model.jaxb.Attachments;
import org.xwiki.rest.resources.attachments.AttachmentsResource;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.wysiwyg.test.po.OfficeImporterDialog;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verify the import of office files in the BlockNote editor. Not part of {@link AllIT}, because it needs LibreOffice,
 * which only a containerized servlet engine provides.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 */
@UITest(office = true, servletEngine = ServletEngine.TOMCAT,
    forbiddenEngines = {
        // LibreOffice is installed in the servlet engine container, so these tests can't run on the host.
        ServletEngine.JETTY_STANDALONE
    },
    properties = {
        // The editor suggestions query Solr from XWiki.SuggestSolrService / XWiki.SuggestSolrMacros, and the office
        // server is started from XWiki.OfficeImporterAdmin. Both require programming right, which the test wiki blocks
        // by default.
        "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern="
            + ".*:XWiki\\.(SuggestSolr(Service|Macros)|OfficeImporterAdmin)",

        // Registering a user copies its notification filter preferences, stored through a Hibernate mapping that
        // has to be added to hibernate.cfg.xml.
        "xwikiDbHbmCommonExtraMappings=notification-filter-preferences.hbm.xml"
    },
    // The same core extensions as the other BlockNote tests (see AbstractBlockNoteIT), since the editor needs them.
    extraJARs = {
        "org.xwiki.platform:xwiki-platform-websocket",
        "org.xwiki.platform:xwiki-platform-extension-index",
        "org.xwiki.platform:xwiki-platform-search-solr-query",
        "org.xwiki.platform:xwiki-platform-notifications-filters-default",
        "org.xwiki.platform:xwiki-platform-eventstream-default",
        "org.xwiki.platform:xwiki-platform-wiki-script",
        "org.xwiki.platform:xwiki-platform-wiki-user-default",
        "org.xwiki.platform:xwiki-platform-wiki-user-script"
    }
)
class OfficeImportIT
{
    private static final String IMPORTED_TEXT = "This is a test document.";

    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        setup.loginAsSuperAdmin();

        // Make BlockNote the default WYSIWYG editor.
        setup.addObject("XWiki", "XWikiPreferences", "XWiki.EditorBindingClass", "dataType",
            "org.xwiki.rendering.syntax.SyntaxContent#wysiwyg", "roleHint", "blocknote");

        // The import is offered only when the office server is connected.
        AdministrationPage.gotoPage().clickSection("Content", "Office Server");
        OfficeServerAdministrationSectionPage officeServerSection = new OfficeServerAdministrationSectionPage();
        if (!"Connected".equals(officeServerSection.getServerState())) {
            officeServerSection.startServer();
        }

        // A user without administration and script rights, who edits with the WYSIWYG editor and is advanced in
        // order to edit in-place.
        setup.createUserAndLogin("John", "pass", "editor", "Wysiwyg", "usertype", "Advanced");
    }

    @Test
    @Order(1)
    void importOfficeFile(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
        throws Exception
    {
        setup.deletePage(testReference);
        setup.createPage(testReference, "", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteRichTextArea textArea = page.getContentEditor().getRichTextArea();
        textArea.click();
        // Without inline and linked images, which the editor can't hold yet. See XWIKI-23858 and XWIKI-25452.
        importFile(textArea, getResourceFile(testConfiguration, "TestWithoutInlineImages.odt"));
        // The office file is uploaded and converted asynchronously.
        textArea.waitUntilTextContains(IMPORTED_TEXT);

        page.save();
        String wikiContent = page.editWiki().getContent();
        assertThat(wikiContent, containsString(IMPORTED_TEXT));
        // The images of the office file are imported too, as attachments of the page.
        Matcher matcher =
            Pattern.compile("image:(?<imageName>TestWithoutInlineImages_\\w+\\.(png|gif))").matcher(wikiContent);
        assertTrue(matcher.find(), wikiContent);
        Attachments attachments = setup.rest().get(AttachmentsResource.class, testReference);
        assertTrue(attachments.getAttachments().stream()
            .anyMatch(attachment -> attachment.getName().equals(matcher.group("imageName"))), wikiContent);
    }

    @Test
    @Order(2)
    void importUnsupportedContent(TestUtils setup, TestReference testReference, TestConfiguration testConfiguration)
        throws Exception
    {
        setup.deletePage(testReference);
        setup.createPage(testReference, "Before.", "");

        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();
        BlockNoteRichTextArea textArea = page.getContentEditor().getRichTextArea();
        // Import in a new empty paragraph, which a successful import would replace.
        textArea.click().sendKeys(Keys.END, Keys.ENTER);
        // Test.odt has an image link and an image inside text, which BlockNote can't hold.
        importFile(textArea, getResourceFile(testConfiguration, "Test.odt"));

        // The user is told why, and the edited content is left as it was.
        page.waitForNotificationErrorMessage("Could not import office file");
        assertEquals("Before.", textArea.getText().trim());
        // The office file and the images extracted from it are removed before the user is told.
        assertTrue(setup.rest().get(AttachmentsResource.class, testReference).getAttachments().isEmpty());
    }

    private void importFile(BlockNoteRichTextArea textArea, File file)
    {
        textArea.sendKeys("/");
        SlashMenu slashMenu = new SlashMenu();
        textArea.sendKeys("office");
        slashMenu.waitForItemSelected("Import Office File");
        textArea.sendKeys(Keys.ENTER);
        new OfficeImporterDialog().setFile(file).clickImport();
    }

    private File getResourceFile(TestConfiguration testConfiguration, String fileName)
    {
        return new File(testConfiguration.getBrowser().getTestResourcesPath(), "office/" + fileName);
    }
}
