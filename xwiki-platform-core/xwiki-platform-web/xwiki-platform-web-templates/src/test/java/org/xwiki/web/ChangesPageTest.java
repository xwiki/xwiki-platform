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
package org.xwiki.web;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.apache.commons.lang3.Strings;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.template.TemplateManager;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.criteria.impl.XWikiCriteriaServiceImpl;
import com.xpn.xwiki.doc.DocumentRevisionProvider;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiAttachmentArchive;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.store.AttachmentRecycleBinStore;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the {@code changes.vm} template.
 *
 * @version $Id$
 */
@WCAG
class ChangesPageTest extends PageTest
{
    private static final String CHANGES_VM = "changes.vm";

    private static final String INVALID_REVISION = "xar:'>Invalid<'";

    private static final String ENCODED_INVALID_REVISION = "xar%3A%27%3EInvalid%3C%27";

    private static final String NO_CONTENT_CHANGES = "web.history.changes.attachment.noContentChanges";

    private static final String TEXT_FILE = "file.txt";

    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("xwiki", "TestSpace", "TestPage");

    private TemplateManager templateManager;

    @MockComponent
    private DocumentRevisionProvider documentRevisionProvider;

    @BeforeEach
    void setUp() throws Exception
    {
        this.templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);

        this.xwiki.setCriteriaService(new XWikiCriteriaServiceImpl(this.context));

        // Create several revisions of the document for testing
        createDocumentRevisions();

        // Set up the current doc in the context so that $doc is bound in scripts
        this.context.setDoc(this.xwiki.getDocument(DOCUMENT_REFERENCE, this.context));

        // Get the mock database revision provider that was set up by MockitoOldcore.
        DocumentRevisionProvider databaseRevisionProvider =
            this.oldcore.getMocker().getInstance(DocumentRevisionProvider.class, "database");

        // Mock the default revision provider to handle xar: revision numbers for the test document.
        when(this.documentRevisionProvider.getRevision(any(DocumentReference.class), anyString()))
            .thenAnswer(invocation -> {
                DocumentReference reference = invocation.getArgument(0);
                String revision = invocation.getArgument(1);
                if (Strings.CS.startsWith(revision, "xar:")
                    && DOCUMENT_REFERENCE.equals(reference.withoutLocale())) {
                    return this.context.getDoc();
                }
                return databaseRevisionProvider.getRevision(reference, revision);
            });
    }

    private void createDocumentRevisions() throws Exception
    {
        XWikiDocument document = new XWikiDocument(DOCUMENT_REFERENCE);
        document.setSyntax(Syntax.XWIKI_2_1);
        document.setTitle("Test Page for Changes");

        // Revision 1.1.
        document.setContent("Initial content");
        document.setComment("Initial version");
        this.xwiki.saveDocument(document, this.context);

        // Revision 2.1.
        document.setContent("Initial content\nSecond line");
        document.setComment("Added second line");
        this.xwiki.saveDocument(document, this.context);

        // Revision 3.1.
        document.setContent("Initial content\nSecond line\nThird line");
        document.setComment("Added third line");
        this.xwiki.saveDocument(document, this.context);

        // Revision 4.1.
        document.setContent("Initial content\nSecond line\nFourth line");
        document.setComment("Added fourth line");
        this.xwiki.saveDocument(document, this.context);
    }

    @Test
    void renderChangesTemplateWithBasicParameters() throws Exception
    {
        this.stubRequest.put("rev1", "1.1");
        this.stubRequest.put("rev2", "2.1");

        String result = this.templateManager.render(CHANGES_VM);

        assertTrue(result.contains("document-title"));
        assertTrue(result.contains("Test Page for Changes"));
    }

    @Test
    void renderChangesTemplateWithInvalidRev2Parameters() throws Exception
    {
        // Set up request parameters for changes view with invalid revision numbers
        this.stubRequest.put("rev1", "2.1");
        this.stubRequest.put("rev2", INVALID_REVISION);

        String result = this.templateManager.render(CHANGES_VM);

        // Verify that the revision has been sanitized.
        assertThat(result, not(containsString(INVALID_REVISION)));
        // Verify that the URL-escaped revision is present in the result.
        assertThat(result, containsString(ENCODED_INVALID_REVISION));
    }

    @Test
    void renderChangesTemplateWithInvalidRev1Parameters() throws Exception
    {
        // Set up request parameters for changes view with invalid revision numbers
        this.stubRequest.put("rev1", INVALID_REVISION);
        this.stubRequest.put("rev2", "3.1");

        String result = this.templateManager.render(CHANGES_VM);

        // Verify that the revision has been sanitized.
        assertThat(result, not(containsString(INVALID_REVISION)));
        // Verify that the URL-escaped revision is present in the result.
        assertThat(result, containsString(ENCODED_INVALID_REVISION));
    }

    @Test
    void renderAttachmentDiffWhenBinaryAttachmentAdded() throws Exception
    {
        Element content = renderAttachmentContentDiff(null, createAttachment("image.png", "binary"));

        assertEquals(NO_CONTENT_CHANGES, getContentDiffHint(content));
    }

    @Test
    void renderAttachmentDiffWhenBinaryAttachmentReplaced() throws Exception
    {
        Element content = renderAttachmentContentDiff(createAttachment("image.png", "before"),
            createAttachment("image.png", "after"));

        assertEquals(NO_CONTENT_CHANGES, getContentDiffHint(content));
    }

    @Test
    void renderAttachmentDiffWhenBinaryAttachmentDeleted() throws Exception
    {
        Element content = renderAttachmentContentDiff(createAttachment("image.png", "binary"), null);

        assertEquals(NO_CONTENT_CHANGES, getContentDiffHint(content));
    }

    @Test
    void renderAttachmentDiffWhenLargeTextAttachmentAdded() throws Exception
    {
        Element content = renderAttachmentContentDiff(null, createAttachment(TEXT_FILE, "a".repeat(50000)));

        assertEquals(NO_CONTENT_CHANGES, getContentDiffHint(content));
    }

    @Test
    void renderAttachmentDiffWhenEmptyTextAttachmentGetsContent() throws Exception
    {
        Element content =
            renderAttachmentContentDiff(createAttachment(TEXT_FILE, ""), createAttachment(TEXT_FILE, "added line"));

        assertEquals("", getContentDiffHint(content));
        assertNotNull(content.nextElementSibling().selectFirst(".diff-container"));
    }

    @Test
    void renderAttachmentDiffWhenTextAttachmentContentIsUnavailable() throws Exception
    {
        // The attachment has been removed from the recycle bin too: only its metadata is still known.
        XWikiAttachment attachment = new XWikiAttachment();
        attachment.setFilename(TEXT_FILE);
        attachment.setLongSize(10);
        XWikiAttachmentArchive archive = new XWikiAttachmentArchive();
        archive.setAttachment(attachment);
        attachment.setAttachment_archive(archive);
        this.xwiki.setAttachmentRecycleBinStore(mock(AttachmentRecycleBinStore.class));

        Element content = renderAttachmentContentDiff(attachment, null);

        assertEquals("web.history.changes.attachment.notAvailable", getContentDiffHint(content));
    }

    private XWikiAttachment createAttachment(String fileName, String content) throws Exception
    {
        XWikiAttachment attachment = new XWikiAttachment();
        attachment.setFilename(fileName);
        attachment.setContent(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
        return attachment;
    }

    /**
     * Renders the changes between two revisions that differ only by the given attachment.
     *
     * @param oldAttachment the attachment in the first revision, {@code null} if it doesn't have it
     * @param newAttachment the attachment in the second revision, {@code null} if it doesn't have it
     * @return the header of the attachment content diff
     */
    private Element renderAttachmentContentDiff(XWikiAttachment oldAttachment, XWikiAttachment newAttachment)
        throws Exception
    {
        mockRevision("1.1", oldAttachment);
        mockRevision("2.1", newAttachment);
        this.stubRequest.put("rev1", "1.1");
        this.stubRequest.put("rev2", "2.1");

        Document html = Jsoup.parse(this.templateManager.render(CHANGES_VM));
        Element content = html.selectFirst("dt[data-property-name='attachment.content']");
        assertNotNull(content);
        return content;
    }

    private void mockRevision(String version, XWikiAttachment attachment) throws Exception
    {
        XWikiDocument revision = new XWikiDocument(DOCUMENT_REFERENCE);
        revision.setSyntax(Syntax.XWIKI_2_1);
        revision.setVersion(version);
        if (attachment != null) {
            revision.setAttachment(attachment);
        }
        doReturn(revision).when(this.documentRevisionProvider).getRevision(any(DocumentReference.class), eq(version));
        doReturn(revision).when(this.documentRevisionProvider).getRevision(any(XWikiDocument.class), eq(version));
    }

    private String getContentDiffHint(Element content)
    {
        return content.select(".diff-info-icon").attr("title");
    }
}
