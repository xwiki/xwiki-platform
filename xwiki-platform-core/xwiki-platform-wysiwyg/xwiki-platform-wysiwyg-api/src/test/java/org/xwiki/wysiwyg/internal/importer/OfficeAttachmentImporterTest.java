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
package org.xwiki.wysiwyg.internal.importer;

import java.io.InputStream;
import java.util.Map;
import java.util.Optional;

import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.officeimporter.OfficeImporterException;
import org.xwiki.officeimporter.builder.XDOMOfficeDocumentBuilder;
import org.xwiki.officeimporter.document.OfficeDocumentArtifact;
import org.xwiki.officeimporter.document.XDOMOfficeDocument;
import org.xwiki.officeimporter.server.OfficeServer;
import org.xwiki.officeimporter.server.OfficeServer.ServerState;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.syntax.SyntaxType;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.store.TemporaryAttachmentSessionsManager;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.wysiwyg.importer.AttachmentImporter;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiAttachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OfficeAttachmentImporter}.
 * 
 * @version $Id$
 * @since 9.8
 */
@ComponentTest
class OfficeAttachmentImporterTest
{
    private static final AttachmentReference ATTACHMENT_REFERENCE =
        new AttachmentReference("my.doc", new DocumentReference("wiki", "Some", "Page"));

    private static final Syntax BLOCKNOTE = new Syntax(new SyntaxType("blocknote", "BlockNote"), "1.0");

    private static final String ANNOTATED_XHTML_ID = Syntax.ANNOTATED_XHTML_1_0.toIdString();

    private static final String BLOCKNOTE_ID = BLOCKNOTE.toIdString();

    @InjectMockComponents
    private OfficeAttachmentImporter officeAttachmentImporter;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @MockComponent
    private DocumentAccessBridge documentAccessBridge;

    @MockComponent
    private OfficeServer officeServer;

    @MockComponent
    private OfficeMacroImporter officeMacroImporter;

    @MockComponent
    private XDOMOfficeDocumentBuilder documentBuilder;

    @MockComponent
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    private XWikiContext context;

    @BeforeEach
    void configure()
    {
        when(this.entityReferenceSerializer.serialize(ATTACHMENT_REFERENCE)).thenReturn("Some.Page@my.doc");
        this.context = mock(XWikiContext.class);
        when(this.contextProvider.get()).thenReturn(this.context);
    }

    @Test
    void importAttachmentWithOfficeViewer() throws Exception
    {
        XDOM xdom = mock(XDOM.class);
        when(officeMacroImporter.buildXDOM(ATTACHMENT_REFERENCE, false)).thenReturn(xdom);
        when(officeMacroImporter.render(xdom, Syntax.ANNOTATED_XHTML_1_0)).thenReturn("foo");

        Map<String, Object> parameters = Map.of("useOfficeViewer", "true");
        assertEquals("foo", officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
    }

    @Test
    void importAttachmentWithOfficeViewerAndOutputSyntax() throws Exception
    {
        XDOM xdom = mock(XDOM.class);
        when(officeMacroImporter.buildXDOM(ATTACHMENT_REFERENCE, false)).thenReturn(xdom);
        when(officeMacroImporter.render(xdom, BLOCKNOTE)).thenReturn("[]");

        Map<String, Object> parameters = Map.of("useOfficeViewer", "true", AttachmentImporter.OUTPUT_SYNTAX, BLOCKNOTE);
        assertEquals("[]", officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
    }

    @Test
    void importAttachmentRequiresEditRight()
    {
        RuntimeException runtimeException = assertThrows(RuntimeException.class, () -> {
            officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, Map.of());
        });
        assertEquals("Edit right is required in order to import [Some.Page@my.doc].", runtimeException.getMessage());
    }

    @Test
    void importAttachmentNotFound()
    {
        when(this.authorization.hasAccess(Right.EDIT, ATTACHMENT_REFERENCE)).thenReturn(true);
        RuntimeException runtimeException = assertThrows(RuntimeException.class, () -> {
            officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, Map.of());
        });
        assertEquals("Attachment not found: [Some.Page@my.doc].", runtimeException.getMessage());
    }

    @Test
    void importAttachmentOfficeServerNotConnected() throws Exception
    {
        when(this.authorization.hasAccess(Right.EDIT, ATTACHMENT_REFERENCE)).thenReturn(true);
        when(this.documentAccessBridge.getAttachmentVersion(ATTACHMENT_REFERENCE)).thenReturn("1.3");

        RuntimeException runtimeException = assertThrows(RuntimeException.class, () -> {
            officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, Map.of());
        });
        assertEquals("The office server is not connected.", runtimeException.getMessage());
    }

    @Test
    void importAttachment() throws Exception
    {
        XDOMOfficeDocument xdomOfficeDocument = mockConvertibleAttachment();
        when(xdomOfficeDocument.getContentAsString(ANNOTATED_XHTML_ID)).thenReturn("test");

        Map<String, Object> parameters = Map.of("filterStyles", "true");
        assertEquals("test", officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
    }

    @Test
    void importAttachmentWithOutputSyntax() throws Exception
    {
        XDOMOfficeDocument xdomOfficeDocument = mockConvertibleAttachment();
        when(xdomOfficeDocument.getContentAsString(BLOCKNOTE_ID)).thenReturn("[]");

        Map<String, Object> parameters = Map.of("filterStyles", "true", AttachmentImporter.OUTPUT_SYNTAX, BLOCKNOTE);
        assertEquals("[]", officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
    }

    @Test
    void importAttachmentWithFailedRendering() throws Exception
    {
        XDOMOfficeDocument xdomOfficeDocument = mockConvertibleAttachment();
        OfficeDocumentArtifact artifact = mock(OfficeDocumentArtifact.class);
        when(xdomOfficeDocument.getArtifactsMap()).thenReturn(Map.of("image.png", artifact));
        when(xdomOfficeDocument.getContentAsString(ANNOTATED_XHTML_ID)).thenReturn(null);

        Map<String, Object> parameters = Map.of("filterStyles", "true");
        OfficeImporterException exception = assertThrows(OfficeImporterException.class,
            () -> officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
        assertEquals("Failed to render the imported content in syntax [annotatedxhtml/1.0].", exception.getMessage());
        // The import failed, so the target document is left as it was.
        verify(this.documentAccessBridge, never()).setAttachmentContent(any(AttachmentReference.class),
            any(InputStream.class));
    }

    @Test
    void toHTMLIgnoresTheOutputSyntaxParameter() throws Exception
    {
        XDOMOfficeDocument xdomOfficeDocument = mockConvertibleAttachment();
        when(xdomOfficeDocument.getContentAsString(ANNOTATED_XHTML_ID)).thenReturn("test");

        // Callers of the deprecated method get HTML whatever the map asks for.
        Map<String, Object> parameters = Map.of("filterStyles", "true", AttachmentImporter.OUTPUT_SYNTAX, BLOCKNOTE);
        assertEquals("test", officeAttachmentImporter.toHTML(ATTACHMENT_REFERENCE, parameters));
    }

    @Test
    void importAttachmentTemporaryUploadedAttachment() throws Exception
    {
        when(this.authorization.hasAccess(Right.EDIT, ATTACHMENT_REFERENCE)).thenReturn(true);
        when(this.documentAccessBridge.getAttachmentVersion(ATTACHMENT_REFERENCE)).thenReturn(null);
        XWikiAttachment attachment = mock(XWikiAttachment.class);
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachment(ATTACHMENT_REFERENCE))
            .thenReturn(Optional.of(attachment));

        when(this.officeServer.getState()).thenReturn(ServerState.CONNECTED);

        InputStream attachmentContent = mock(InputStream.class);
        when(attachment.getContentInputStream(this.context)).thenReturn(attachmentContent);

        XDOMOfficeDocument xdomOfficeDocument = mock(XDOMOfficeDocument.class);
        when(documentBuilder.build(attachmentContent, "my.doc", ATTACHMENT_REFERENCE.getDocumentReference(), true))
            .thenReturn(xdomOfficeDocument);
        when(xdomOfficeDocument.getArtifactsMap()).thenReturn(Map.of());
        when(xdomOfficeDocument.getContentAsString(ANNOTATED_XHTML_ID)).thenReturn("test");

        Map<String, Object> parameters = Map.of("filterStyles", "true");
        assertEquals("test", officeAttachmentImporter.importAttachment(ATTACHMENT_REFERENCE, parameters));
    }

    private XDOMOfficeDocument mockConvertibleAttachment() throws Exception
    {
        when(this.authorization.hasAccess(Right.EDIT, ATTACHMENT_REFERENCE)).thenReturn(true);
        when(this.documentAccessBridge.getAttachmentVersion(ATTACHMENT_REFERENCE)).thenReturn("1.3");
        when(this.officeServer.getState()).thenReturn(ServerState.CONNECTED);

        InputStream attachmentContent = mock(InputStream.class);
        when(this.documentAccessBridge.getAttachmentContent(ATTACHMENT_REFERENCE)).thenReturn(attachmentContent);

        XDOMOfficeDocument xdomOfficeDocument = mock(XDOMOfficeDocument.class);
        when(documentBuilder.build(attachmentContent, "my.doc", ATTACHMENT_REFERENCE.getDocumentReference(), true))
            .thenReturn(xdomOfficeDocument);
        when(xdomOfficeDocument.getArtifactsMap()).thenReturn(Map.of());
        return xdomOfficeDocument;
    }
}
