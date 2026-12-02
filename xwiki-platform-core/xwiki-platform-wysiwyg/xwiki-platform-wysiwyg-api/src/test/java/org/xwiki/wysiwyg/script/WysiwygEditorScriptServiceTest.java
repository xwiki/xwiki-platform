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
package org.xwiki.wysiwyg.script;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.ObjectPropertyReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.platform.security.requiredrights.RequiredRight;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalysisResult;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.platform.security.requiredrights.RequiredRightsException;
import org.xwiki.rendering.block.MacroBlock;
import org.xwiki.rendering.macro.Macro;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.rendering.macro.MacroIdFactory;
import org.xwiki.rendering.macro.MacroLookupException;
import org.xwiki.rendering.macro.MacroManager;
import org.xwiki.rendering.macro.descriptor.MacroDescriptor;
import org.xwiki.rendering.parser.ParseException;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.AuthorExecutor;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.wysiwyg.converter.HTMLConverter;
import org.xwiki.wysiwyg.internal.converter.EditedContentRefresher;
import org.xwiki.wysiwyg.internal.macro.MacroDescriptorUIFactory;
import org.xwiki.wysiwyg.macro.MacroDescriptorUI;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;
import com.xpn.xwiki.web.XWikiRequest;
import com.xpn.xwiki.web.XWikiServletRequestStub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link WysiwygEditorScriptService}.
 *
 * @version $Id$
 * @since 17.5.0
 */
@OldcoreTest
@ReferenceComponentList
@SuppressWarnings({ "checkstyle:MultipleStringLiterals", "checkstyle:ClassFanOutComplexity" })
class WysiwygEditorScriptServiceTest
{
    private static final Syntax SYNTAX = Syntax.XWIKI_2_1;

    private static final String EXPECTED_HTML = "obtained source";

    private static final String LONG_TEXT_PROPERTY = "longText1";

    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("xwiki", "Sandbox", "MyPage");

    private static final MacroId GROOVY_MACRO_ID = new MacroId("groovy");

    private static final DocumentReference CLASS_REFERENCE = new DocumentReference("xwiki", "Sandbox", "MyClass");

    @InjectMockComponents
    private WysiwygEditorScriptService editorScriptService;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private MacroIdFactory macroIdFactory;

    @MockComponent
    private MacroManager macroManager;

    @MockComponent
    private MacroDescriptorUIFactory macroDescriptorUIFactory;

    @MockComponent
    private RequiredRightAnalyzer<MacroBlock> macroBlockRequiredRightAnalyzer;

    @MockComponent
    @Named("document")
    private UserReferenceSerializer<DocumentReference> userDocumentReferenceSerializer;

    @MockComponent
    private AuthorExecutor authorExecutor;

    @MockComponent
    private HTMLConverter htmlConverter;

    @MockComponent
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceResolver;

    @MockComponent
    private EditedContentRefresher editedContentRefresher;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @BeforeEach
    void setup() throws Exception
    {
        // Run the code wrapped by the author executor with the current thread so that we can assert its result.
        when(this.authorExecutor.call(any(), any(), any()))
            .then(invocation -> ((Callable<?>) invocation.getArgument(0)).call());

        XWikiContext context = this.oldcore.getXWikiContext();
        // A context document and request are needed to build the security document.
        context.setDoc(new XWikiDocument(new DocumentReference("xwiki", "XWiki", "ContextDocument")));
        context.setRequest(new XWikiServletRequestStub());
    }

    @Test
    void getMacroDescriptorUI() throws ParseException, MacroLookupException
    {
        String macroIdString = "macroId";
        when(this.macroIdFactory.createMacroId(macroIdString)).thenReturn(null);
        assertNull(this.editorScriptService.getMacroDescriptorUI(macroIdString));

        MacroId macroId = mock();
        when(this.macroIdFactory.createMacroId(macroIdString)).thenReturn(macroId);
        when(this.macroManager.exists(macroId, true)).thenReturn(false);
        assertNull(this.editorScriptService.getMacroDescriptorUI(macroIdString));

        when(this.macroManager.exists(macroId, true)).thenReturn(true);
        MacroDescriptor macroDescriptor = mock();
        Macro macro = mock();
        when(macro.getDescriptor()).thenReturn(macroDescriptor);
        when(this.macroManager.getMacro(macroId)).thenReturn(macro);
        MacroDescriptorUI macroDescriptorUI = mock();
        when(this.macroDescriptorUIFactory.buildMacroDescriptorUI(macroDescriptor)).thenReturn(macroDescriptorUI);
        assertEquals(macroDescriptorUI, this.editorScriptService.getMacroDescriptorUI(macroIdString));
    }

    @Test
    void canInsertMacroWithoutDocument()
    {
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, null));
        assertTrue(this.editorScriptService.canInsertMacro(null, DOCUMENT_REFERENCE));
        verifyNoInteractions(this.macroBlockRequiredRightAnalyzer);
    }

    @Test
    void canInsertMacro() throws Exception
    {
        DocumentReference userReference = new DocumentReference("xwiki", "XWiki", "Alice");
        this.oldcore.getXWikiContext().setUserReference(userReference);
        AuthorizationManager authorizationManager = this.oldcore.getMockAuthorizationManager();

        // Programming right is checked on the farm, so without an entity reference.
        mockMacroAnalysis(RequiredRight.PROGRAM);
        assertFalse(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
        when(authorizationManager.hasAccess(Right.PROGRAM, userReference, null)).thenReturn(true);
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));

        // Script right is checked on the edited document.
        mockMacroAnalysis(RequiredRight.SCRIPT);
        assertFalse(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
        when(authorizationManager.hasAccess(Right.SCRIPT, userReference, DOCUMENT_REFERENCE)).thenReturn(true);
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    @Test
    void canInsertMacroIgnoresManualReviewRights() throws Exception
    {
        mockMacroAnalysis(RequiredRight.MAYBE_PROGRAM);
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    @Test
    void canInsertMacroIgnoresEnforcedRequiredRights() throws Exception
    {
        DocumentReference userReference = new DocumentReference("xwiki", "XWiki", "Alice");
        this.oldcore.getXWikiContext().setUserReference(userReference);
        mockMacroAnalysis(RequiredRight.SCRIPT);
        when(this.oldcore.getMockAuthorizationManager().hasAccess(Right.SCRIPT, userReference, DOCUMENT_REFERENCE))
            .thenReturn(true);
        // The edited document enforces required rights that don't include script right. The macro is still listed, so
        // that the user can insert it and then add script right to the required rights of the document.
        when(this.oldcore.getMockDocumentAuthorizationManager().hasAccess(Right.SCRIPT, EntityType.DOCUMENT,
            userReference, DOCUMENT_REFERENCE)).thenReturn(false);

        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    @Test
    void canInsertMacroWhenRequiredRightsAreUnknown() throws Exception
    {
        when(this.macroBlockRequiredRightAnalyzer.analyze(any()))
            .thenThrow(new RequiredRightsException("Analysis failed", null));
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));

        this.oldcore.getMocker().unregisterComponent(
            new DefaultParameterizedType(null, RequiredRightAnalyzer.class, MacroBlock.class), "default");
        assertTrue(this.editorScriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    private void mockMacroAnalysis(RequiredRight requiredRight) throws RequiredRightsException
    {
        RequiredRightAnalysisResult result = mock();
        when(result.getRequiredRights()).thenReturn(List.of(requiredRight));
        // The analyzed macro call has no parameters and an empty content.
        when(this.macroBlockRequiredRightAnalyzer.analyze(argThat(macroBlock -> macroBlock != null
            && GROOVY_MACRO_ID.getId().equals(macroBlock.getId()) && macroBlock.getParameters().isEmpty()
            && "".equals(macroBlock.getContent())))).thenReturn(List.of(result));
    }

    @Test
    void toAnnotatedXHTML() throws Exception
    {
        String source = "some source";

        // The content of the document matches the source, so the document's content author is used.
        UserReference contentAuthor = mock();
        DocumentReference contentAuthorReference = new DocumentReference("xwiki", "XWiki", "ContentAuthor");
        when(this.userDocumentReferenceSerializer.serialize(contentAuthor)).thenReturn(contentAuthorReference);

        XWikiContext context = this.oldcore.getXWikiContext();
        XWikiDocument sourceDocument = new XWikiDocument(DOCUMENT_REFERENCE);
        sourceDocument.setContent(source);
        sourceDocument.setSyntax(SYNTAX);
        // Saving a document with dirty content sets the content author to the effective metadata author, so we set
        // both to end up with the expected content author.
        sourceDocument.getAuthors().setEffectiveMetadataAuthor(contentAuthor);
        sourceDocument.getAuthors().setContentAuthor(contentAuthor);
        this.oldcore.getSpyXWiki().saveDocument(sourceDocument, context);

        when(this.htmlConverter.toHTML(source, SYNTAX, DOCUMENT_REFERENCE, false)).thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, SYNTAX, DOCUMENT_REFERENCE, false));
        verify(this.authorExecutor).call(any(), eq(contentAuthorReference), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLWithSyntaxDifferentFromDocumentSyntax() throws Exception
    {
        String source = "some source";

        DocumentReference currentUser = new DocumentReference("xwiki", "XWiki", "CurrentUser");
        this.oldcore.getXWikiContext().setUserReference(currentUser);

        XWikiDocument sourceDocument = new XWikiDocument(DOCUMENT_REFERENCE);
        sourceDocument.setContent(source);
        sourceDocument.setSyntax(SYNTAX);
        sourceDocument.getAuthors().setContentAuthor(mock());
        this.oldcore.getSpyXWiki().saveDocument(sourceDocument, this.oldcore.getXWikiContext());

        // The content matches the stored content but it's parsed with a different syntax than the stored one, so the
        // current user's rights are used.
        when(this.htmlConverter.toHTML(source, Syntax.XWIKI_2_0, DOCUMENT_REFERENCE, false))
            .thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, Syntax.XWIKI_2_0, DOCUMENT_REFERENCE, false));
        verify(this.authorExecutor).call(any(), eq(currentUser), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLForObjectProperty() throws Exception
    {
        String source = "some source";
        ObjectPropertyReference sourceReference = new ObjectPropertyReference(LONG_TEXT_PROPERTY,
            new ObjectReference("Sandbox.MyClass[0]", DOCUMENT_REFERENCE));

        // The content matches the stored value of the property, so the document's effective metadata author is used.
        UserReference metadataAuthor = mock();
        DocumentReference metadataAuthorReference = new DocumentReference("xwiki", "XWiki", "MetadataAuthor");
        when(this.userDocumentReferenceSerializer.serialize(metadataAuthor)).thenReturn(metadataAuthorReference);

        saveDocumentWithProperty(source, metadataAuthor, false);

        // The converter and the author executor work at the document level, so the document reference is resolved from
        // the object property reference.
        when(this.htmlConverter.toHTML(source, SYNTAX, DOCUMENT_REFERENCE, false)).thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, SYNTAX, sourceReference, false));
        verify(this.authorExecutor).call(any(), eq(metadataAuthorReference), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLForModifiedObjectProperty() throws Exception
    {
        String source = "modified source";
        ObjectPropertyReference sourceReference = new ObjectPropertyReference(LONG_TEXT_PROPERTY,
            new ObjectReference("Sandbox.MyClass[0]", DOCUMENT_REFERENCE));

        DocumentReference currentUser = new DocumentReference("xwiki", "XWiki", "CurrentUser");
        this.oldcore.getXWikiContext().setUserReference(currentUser);

        // The content doesn't match the stored value of the property (it was modified by the current user), so the
        // current user's rights are used instead of the author's, to prevent privilege escalation.
        saveDocumentWithProperty("stored source", mock(), false);

        when(this.htmlConverter.toHTML(source, SYNTAX, DOCUMENT_REFERENCE, false)).thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, SYNTAX, sourceReference, false));
        verify(this.authorExecutor).call(any(), eq(currentUser), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLForObjectPropertyWithSyntaxDifferentFromDocumentSyntax() throws Exception
    {
        String source = "some source";
        ObjectPropertyReference sourceReference = new ObjectPropertyReference(LONG_TEXT_PROPERTY,
            new ObjectReference("Sandbox.MyClass[0]", DOCUMENT_REFERENCE));

        DocumentReference currentUser = new DocumentReference("xwiki", "XWiki", "CurrentUser");
        this.oldcore.getXWikiContext().setUserReference(currentUser);

        // The content matches the stored value of the property but it's parsed with a different syntax than the
        // syntax of the document, so the current user's rights are used.
        saveDocumentWithProperty(source, mock(), false);

        when(this.htmlConverter.toHTML(source, Syntax.XWIKI_2_0, DOCUMENT_REFERENCE, false))
            .thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, Syntax.XWIKI_2_0, sourceReference, false));
        verify(this.authorExecutor).call(any(), eq(currentUser), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLForRestrictedObjectProperty() throws Exception
    {
        String source = "some source";
        ObjectPropertyReference sourceReference = new ObjectPropertyReference(LONG_TEXT_PROPERTY,
            new ObjectReference("Sandbox.MyClass[0]", DOCUMENT_REFERENCE));

        UserReference metadataAuthor = mock();
        DocumentReference metadataAuthorReference = new DocumentReference("xwiki", "XWiki", "MetadataAuthor");
        when(this.userDocumentReferenceSerializer.serialize(metadataAuthor)).thenReturn(metadataAuthorReference);

        saveDocumentWithProperty(source, metadataAuthor, true);

        // The property is restricted, so its stored value is converted in a restricted context, like when it's
        // displayed, even if the caller doesn't ask for it.
        when(this.htmlConverter.toHTML(source, SYNTAX, DOCUMENT_REFERENCE, true)).thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, SYNTAX, sourceReference, false));
        verify(this.authorExecutor).call(any(), eq(metadataAuthorReference), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void toAnnotatedXHTMLForObjectPropertyWhenClassCannotBeLoaded() throws Exception
    {
        String source = "some source";
        ObjectPropertyReference sourceReference = new ObjectPropertyReference(LONG_TEXT_PROPERTY,
            new ObjectReference("Sandbox.MyClass[0]", DOCUMENT_REFERENCE));

        UserReference metadataAuthor = mock();
        DocumentReference metadataAuthorReference = new DocumentReference("xwiki", "XWiki", "MetadataAuthor");
        when(this.userDocumentReferenceSerializer.serialize(metadataAuthor)).thenReturn(metadataAuthorReference);

        saveDocumentWithProperty(source, metadataAuthor, false);
        doThrow(new XWikiException()).when(this.oldcore.getSpyXWiki()).getXClass(eq(CLASS_REFERENCE), any());

        // Without its class, we can't know if the property is restricted, so its stored value is converted in a
        // restricted context to be safe, even if the caller doesn't ask for it.
        when(this.htmlConverter.toHTML(source, SYNTAX, DOCUMENT_REFERENCE, true)).thenReturn(EXPECTED_HTML);

        assertEquals(EXPECTED_HTML,
            this.editorScriptService.toAnnotatedXHTML(source, SYNTAX, sourceReference, false));
        verify(this.authorExecutor).call(any(), eq(metadataAuthorReference), eq(DOCUMENT_REFERENCE));
        assertEquals("Failed to get class [xwiki:Sandbox.MyClass]", this.logCapture.getMessage(0));
    }

    @Test
    void parseAndRenderDoesNotInheritContextDocumentAuthorWithoutEffectiveAuthor() throws Exception
    {
        String html = "<p>some html</p>";

        XWikiContext context = this.oldcore.getXWikiContext();

        // The context document is a shipped page whose content author has programming right (e.g. Main.WebHome).
        XWikiDocument contextDocument = new XWikiDocument(new DocumentReference("xwiki", "Main", "WebHome"));
        contextDocument.getAuthors().setContentAuthor(mock());
        context.setDoc(contextDocument);

        // The request doesn't carry an effective author, as is the case for a REST request.
        XWikiRequest request = mock();
        when(request.getEffectiveAuthor()).thenReturn(Optional.empty());
        context.setRequest(request);

        // The current user is an unprivileged user (e.g. a guest).
        UserReference currentUser = mock();
        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(currentUser);

        AtomicReference<UserReference> renderingContentAuthor = captureRenderingContentAuthor(context, html);

        assertEquals(EXPECTED_HTML, this.editorScriptService.parseAndRender(html, SYNTAX, DOCUMENT_REFERENCE, false));
        // The content submitted by the caller must be executed with the caller's rights, not with the privileged
        // content author inherited from the context document.
        assertEquals(currentUser, renderingContentAuthor.get());
    }

    @Test
    void parseAndRenderUsesRequestEffectiveAuthorWhenPresent() throws Exception
    {
        String html = "<p>some html</p>";

        XWikiContext context = this.oldcore.getXWikiContext();

        XWikiDocument contextDocument = new XWikiDocument(new DocumentReference("xwiki", "Main", "WebHome"));
        contextDocument.getAuthors().setContentAuthor(mock());
        context.setDoc(contextDocument);

        // The request carries an effective author (e.g. set by EffectiveAuthorSetterListener on a /bin/* action).
        UserReference effectiveAuthor = mock();
        XWikiRequest request = mock();
        when(request.getEffectiveAuthor()).thenReturn(Optional.of(effectiveAuthor));
        context.setRequest(request);

        AtomicReference<UserReference> renderingContentAuthor = captureRenderingContentAuthor(context, html);

        assertEquals(EXPECTED_HTML, this.editorScriptService.parseAndRender(html, SYNTAX, DOCUMENT_REFERENCE, false));
        assertEquals(effectiveAuthor, renderingContentAuthor.get());
        // The current user resolver is not consulted when the request already provides an effective author.
        verifyNoInteractions(this.currentUserReferenceResolver);
    }

    /**
     * Stubs the HTML converter so that it captures, while rendering, the content author of the security document that
     * is used to check rights.
     *
     * @param context the current context, holding the security document during the render
     * @param html the HTML fragment that will be passed to {@code parseAndRender}
     * @return a holder that will contain the captured content author once {@code parseAndRender} has been called
     */
    private AtomicReference<UserReference> captureRenderingContentAuthor(XWikiContext context, String html)
        throws Exception
    {
        AtomicReference<UserReference> renderingContentAuthor = new AtomicReference<>();
        when(this.htmlConverter.parseAndRender(eq(html), eq(SYNTAX), eq(DOCUMENT_REFERENCE), eq(false)))
            .then(invocation -> {
                XWikiDocument securityDocument = (XWikiDocument) context.get(XWikiDocument.CKEY_SDOC);
                renderingContentAuthor.set(securityDocument.getAuthors().getContentAuthor());
                return EXPECTED_HTML;
            });
        return renderingContentAuthor;
    }

    /**
     * Creates an XClass with a TextArea property, adds an object of that class holding the given value to the source
     * document, and saves it in the mock store.
     *
     * @param propertyValue the value stored in the TextArea property
     * @param metadataAuthor the effective metadata author of the source document
     * @param restricted whether the TextArea property is restricted
     */
    private void saveDocumentWithProperty(String propertyValue, UserReference metadataAuthor, boolean restricted)
        throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();

        XWikiDocument classDocument = new XWikiDocument(CLASS_REFERENCE);
        classDocument.getXClass().addTextAreaField(LONG_TEXT_PROPERTY, "Long Text", 40, 10, restricted);
        this.oldcore.getSpyXWiki().saveDocument(classDocument, context);

        XWikiDocument sourceDocument = new XWikiDocument(DOCUMENT_REFERENCE);
        sourceDocument.setSyntax(SYNTAX);
        BaseObject object = sourceDocument.newXObject(CLASS_REFERENCE, context);
        object.setLargeStringValue(LONG_TEXT_PROPERTY, propertyValue);
        sourceDocument.getAuthors().setEffectiveMetadataAuthor(metadataAuthor);
        this.oldcore.getSpyXWiki().saveDocument(sourceDocument, context);
    }

    @Test
    void refreshWithTheRightsOfTheRequestEffectiveAuthor() throws Exception
    {
        // The effective author of a request that holds content edited in realtime is the session participant with the
        // least script rights.
        UserReference effectiveAuthor = mock();
        DocumentReference effectiveAuthorReference = new DocumentReference("xwiki", "XWiki", "EffectiveAuthor");
        when(this.userDocumentReferenceSerializer.serialize(effectiveAuthor)).thenReturn(effectiveAuthorReference);
        XWikiContext context = this.oldcore.getXWikiContext();
        XWikiRequest request = mock();
        when(request.getEffectiveAuthor()).thenReturn(Optional.of(effectiveAuthor));
        context.setRequest(request);
        context.setUserReference(new DocumentReference("xwiki", "XWiki", "CurrentUser"));

        Syntax editorSyntax = Syntax.HTML_5_0;
        when(this.editedContentRefresher.refresh("edited", editorSyntax, SYNTAX, DOCUMENT_REFERENCE, true))
            .thenReturn("refreshed");

        assertEquals("refreshed",
            this.editorScriptService.refresh("edited", editorSyntax, SYNTAX, DOCUMENT_REFERENCE, true));
        verify(this.authorExecutor).call(any(), eq(effectiveAuthorReference), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void refreshWithTheRightsOfTheCurrentUser() throws Exception
    {
        DocumentReference currentUser = new DocumentReference("xwiki", "XWiki", "CurrentUser");
        this.oldcore.getXWikiContext().setUserReference(currentUser);

        Syntax editorSyntax = Syntax.HTML_5_0;
        when(this.editedContentRefresher.refresh("edited", editorSyntax, SYNTAX, DOCUMENT_REFERENCE, false))
            .thenReturn("refreshed");

        assertEquals("refreshed",
            this.editorScriptService.refresh("edited", editorSyntax, SYNTAX, DOCUMENT_REFERENCE, false));
        verify(this.authorExecutor).call(any(), eq(currentUser), eq(DOCUMENT_REFERENCE));
    }

    @Test
    void refreshWithoutProgrammingRight() throws Exception
    {
        // The macros are executed with the rights of the user viewing the page that holds the calling script.
        doThrow(AccessDeniedException.class).when(this.oldcore.getMockContextualAuthorizationManager())
            .checkAccess(Right.PROGRAM);

        Syntax editorSyntax = Syntax.HTML_5_0;
        assertThrows(AccessDeniedException.class,
            () -> this.editorScriptService.refresh("edited", editorSyntax, SYNTAX, DOCUMENT_REFERENCE, false));
        verifyNoInteractions(this.editedContentRefresher);
    }
}
