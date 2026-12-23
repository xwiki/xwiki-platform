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
package org.xwiki.sheet.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.bridge.DocumentModelBridge;
import org.xwiki.display.internal.DocumentDisplayer;
import org.xwiki.display.internal.DocumentDisplayerParameters;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.sheet.SheetManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SheetDocumentDisplayer}.
 *
 * @version $Id$
 */
@ComponentTest
class SheetDocumentDisplayerTest
{
    @InjectMockComponents
    private SheetDocumentDisplayer displayer;

    /**
     * The reference to the displayed document.
     */
    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("wiki1", "Space", "Page");

    /**
     * The reference to the sheet document.
     */
    private static final DocumentReference SHEET_REFERENCE = new DocumentReference("wiki2", "Code", "Sheet");

    /**
     * The component used to access the documents.
     */
    @MockComponent
    private DocumentAccessBridge documentAccessBridge;

    /**
     * The component used to access the model.
     */
    @MockComponent
    private ModelBridge modelBridge;

    @MockComponent
    private SheetManager sheetManager;

    @MockComponent
    private DocumentDisplayer documentDisplayer;

    @MockComponent
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @RegisterExtension
    LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @BeforeEach
    void configure()
    {
        // Assume the current action is view.
        when(this.modelBridge.getCurrentAction()).thenReturn("view");

        // Assume all documents are viewable by the current user.
        when(this.documentAccessBridge.isDocumentViewable(any(DocumentReference.class))).thenReturn(true);
    }

    /**
     * Creates a mock {@link DocumentModelBridge} that has the specified reference.
     *
     * @param documentReference the document reference
     * @return the mock {@link DocumentModelBridge}
     * @throws Exception if creating the mock fails
     */
    private DocumentModelBridge mockDocument(DocumentReference documentReference) throws Exception
    {
        StringBuilder id = new StringBuilder(documentReference.getLastSpaceReference().getName());
        // Allow different instances of the same document to exist.
        id.append('.').append(documentReference.getName()).append(RandomStringUtils.secure().nextAlphanumeric(3));
        DocumentModelBridge document = mock(DocumentModelBridge.class, id.toString());

        when(document.getDocumentReference()).thenReturn(documentReference);
        when(this.documentAccessBridge.getTranslatedDocumentInstance(documentReference)).thenReturn(document);
        when(this.modelBridge.getDefaultEditMode(document)).thenReturn("edit");
        when(this.modelBridge.getDefaultTranslation(document)).thenReturn(document);

        return document;
    }

    /**
     * Sets the given document as the current document, adding the necessary expectations.
     *
     * @param document an XWiki document
     */
    private void setCurrentDocument(DocumentModelBridge document)
    {
        DocumentReference documentReference = document.getDocumentReference();
        when(this.documentAccessBridge.getCurrentDocumentReference()).thenReturn(documentReference);
        when(this.modelBridge.isCurrentDocument(document)).thenReturn(true);
    }

    /**
     * Tests if the programming rights of the sheet are preserved when the document is already on the context.
     *
     * @throws Exception if something wrong happens
     */
    @Test
    void preserveSheetPRWhenDocumentIsOnContext() throws Exception
    {
        DocumentModelBridge document = mockDocument(DOCUMENT_REFERENCE);
        DocumentModelBridge sheet = mockDocument(SHEET_REFERENCE);

        setCurrentDocument(document);

        when(this.sheetManager.getSheets(document, "view")).thenReturn(List.of(SHEET_REFERENCE));

        DocumentModelBridge originalSecurityDoc = mock(DocumentModelBridge.class, "sdoc");
        // Required in order to preserve the programming rights of the sheet.
        when(this.modelBridge.setSecurityDocument(sheet)).thenReturn(originalSecurityDoc);

        XDOM output = new XDOM(List.of());
        when(this.documentDisplayer.display(eq(sheet), any(DocumentDisplayerParameters.class))).thenReturn(output);

        assertSame(output, this.displayer.display(document, new DocumentDisplayerParameters()));

        // The security document must be reverted.
        verify(this.modelBridge).setSecurityDocument(originalSecurityDoc);
    }

    /**
     * Tests if the programming rights of the sheet are preserved when the document is not on the context.
     *
     * @throws Exception if something wrong happens
     */
    @Test
    void preserveSheetPRWhenDocumentIsNotOnContext() throws Exception
    {
        DocumentModelBridge document = mockDocument(DOCUMENT_REFERENCE);
        DocumentModelBridge sheet = mockDocument(SHEET_REFERENCE);

        // We test that the displayed document is put on the context even if the current document is just a different
        // instance of the displayed document. This is needed because the displayed document can have unsaved changes.
        setCurrentDocument(mockDocument(DOCUMENT_REFERENCE));

        // The sheet must be determined and displayed in a new execution context that has the target document as
        // the current document.
        Map<String, Object> backupObjects = new HashMap<>();
        when(this.modelBridge.pushDocumentInContext(document)).thenReturn(backupObjects);

        when(this.sheetManager.getSheets(document, "view")).thenReturn(List.of(SHEET_REFERENCE));

        DocumentModelBridge originalSecurityDoc = mock(DocumentModelBridge.class, "sdoc");
        // Required in order to preserve the programming rights of the sheet.
        when(this.modelBridge.setSecurityDocument(sheet)).thenReturn(originalSecurityDoc);

        XDOM output = new XDOM(List.of());
        when(this.documentDisplayer.display(eq(sheet), any(DocumentDisplayerParameters.class))).thenReturn(output);

        assertSame(output, this.displayer.display(document, new DocumentDisplayerParameters()));

        // The security document must be reverted.
        verify(this.modelBridge).setSecurityDocument(originalSecurityDoc);

        // The previous execution context must be restored.
        verify(this.documentAccessBridge).popDocumentFromContext(backupObjects);
    }

    /**
     * Tests that the document is displayed by the default document displayer when the sheet is the document itself.
     * This ensures the unsaved changes of the document are not lost by rendering the version from the database.
     *
     * @throws Exception if something wrong happens
     */
    @Test
    void displayWithoutSheetWhenTheSheetIsTheDocumentItself() throws Exception
    {
        DocumentModelBridge document = mockDocument(DOCUMENT_REFERENCE);

        setCurrentDocument(document);

        when(this.sheetManager.getSheets(document, "view")).thenReturn(List.of(DOCUMENT_REFERENCE));

        XDOM output = new XDOM(List.of());
        DocumentDisplayerParameters parameters = new DocumentDisplayerParameters();
        when(this.documentDisplayer.display(document, parameters)).thenReturn(output);

        assertSame(output, this.displayer.display(document, parameters));
    }

    /**
     * Tests that the default document displayer is used when the title is displayed but the sheet doesn't control it.
     *
     * @throws Exception if something wrong happens
     */
    @Test
    void displayWithoutSheetWhenTheSheetDoesNotControlTheTitle() throws Exception
    {
        DocumentModelBridge document = mockDocument(DOCUMENT_REFERENCE);
        // The sheet has no title.
        mockDocument(SHEET_REFERENCE);

        setCurrentDocument(document);

        when(this.sheetManager.getSheets(document, "view")).thenReturn(List.of(SHEET_REFERENCE));

        XDOM output = new XDOM(List.of());
        DocumentDisplayerParameters parameters = new DocumentDisplayerParameters();
        parameters.setTitleDisplayed(true);
        when(this.documentDisplayer.display(document, parameters)).thenReturn(output);

        assertSame(output, this.displayer.display(document, parameters));

        // The sheet is not applied so there's no need to change the security document.
        verify(this.modelBridge, never()).setSecurityDocument(any(DocumentModelBridge.class));
    }

    /**
     * Tests that the default document displayer is used when applying the sheet fails.
     *
     * @throws Exception if something wrong happens
     */
    @Test
    void displayWithoutSheetWhenApplyingTheSheetFails() throws Exception
    {
        DocumentModelBridge document = mockDocument(DOCUMENT_REFERENCE);

        setCurrentDocument(document);

        when(this.sheetManager.getSheets(document, "view")).thenReturn(List.of(SHEET_REFERENCE));
        when(this.documentAccessBridge.getTranslatedDocumentInstance(SHEET_REFERENCE))
            .thenThrow(new Exception("Database is down"));
        when(this.entityReferenceSerializer.serialize(SHEET_REFERENCE)).thenReturn("wiki2:Code.Sheet");

        XDOM output = new XDOM(List.of());
        DocumentDisplayerParameters parameters = new DocumentDisplayerParameters();
        when(this.documentDisplayer.display(document, parameters)).thenReturn(output);

        assertSame(output, this.displayer.display(document, parameters));

        assertEquals("Failed to apply sheet [wiki2:Code.Sheet]",
            this.logCapture.getMessage(0));
    }
}
