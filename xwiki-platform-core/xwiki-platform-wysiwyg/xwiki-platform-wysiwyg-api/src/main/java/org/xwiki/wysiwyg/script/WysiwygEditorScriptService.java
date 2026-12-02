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

import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.ObjectPropertyReference;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.rendering.block.MacroBlock;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.rendering.macro.MacroIdFactory;
import org.xwiki.rendering.macro.MacroLookupException;
import org.xwiki.rendering.macro.MacroManager;
import org.xwiki.rendering.macro.descriptor.MacroDescriptor;
import org.xwiki.rendering.parser.ParseException;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.AuthorExecutor;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.stability.Unstable;
import org.xwiki.store.TemporaryAttachmentSessionsManager;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.wysiwyg.converter.HTMLConverter;
import org.xwiki.wysiwyg.importer.AttachmentImporter;
import org.xwiki.wysiwyg.internal.converter.EditedContentRefresher;
import org.xwiki.wysiwyg.internal.macro.MacroDescriptorUIFactory;
import org.xwiki.wysiwyg.macro.MacroDescriptorUI;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.edit.EditModeResolver;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.classes.BaseClass;
import com.xpn.xwiki.objects.classes.TextAreaClass;

/**
 * The WYSIWYG editor API exposed to server-side scripts like Velocity.
 *
 * @version $Id$
 */
@Component
@Named("wysiwyg")
@Singleton
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class WysiwygEditorScriptService implements ScriptService
{
    /**
     * The context property which indicates if the current code was called from a template (only Velocity execution) or
     * from a wiki page (wiki syntax rendering).
     *
     * @see #parseAndRender(String, String)
     */
    private static final String IS_IN_RENDERING_ENGINE = "isInRenderingEngine";

    /**
     * The user whose rights are used to execute the converted content and whether the execution is restricted.
     *
     * @param author the user whose rights are used to execute the content
     * @param restricted {@code true} if the content is executed in a restricted context
     */
    private record ContentExecution(DocumentReference author, boolean restricted)
    {
    }

    @Inject
    private Logger logger;

    /**
     * The component manager. We need it because we have to access components dynamically.
     */
    @Inject
    @Named("context")
    private ComponentManager contextComponentManager;

    @Inject
    private ContextualAuthorizationManager authorization;

    @Inject
    private EditModeResolver editModeResolver;

    /**
     * The component used to convert HTML to wiki syntax.
     */
    @Inject
    private HTMLConverter htmlConverter;

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    @Named("office")
    private AttachmentImporter officeAttachmentImporter;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    @Inject
    private MacroDescriptorUIFactory macroDescriptorUIFactory;

    @Inject
    private AuthorizationManager authorizationManager;

    @Inject
    private MacroManager macroManager;

    @Inject
    private MacroIdFactory macroIdFactory;

    @Inject
    private AuthorExecutor authorExecutor;

    @Inject
    @Named("document")
    private UserReferenceSerializer<DocumentReference> userDocumentReferenceSerializer;

    @Inject
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceResolver;

    @Inject
    private EditedContentRefresher editedContentRefresher;

    /**
     * Checks if there is a parser and a renderer available for the specified syntax.
     * <p>
     * This method should be called before attempting to load the WYSIWYG editor.
     *
     * @param syntaxId the syntax identifier, like {@code xwiki/2.0}
     * @return {@code true} if the specified syntax is currently supported by the editor, {@code false} otherwise
     */
    public boolean isSyntaxSupported(String syntaxId)
    {
        return this.editModeResolver.isSyntaxWYSIWYGEditable(syntaxId);
    }

    /**
     * @return The syntax identifier of the rendered HTML.
     * @since 14.1RC1
     */
    public Syntax getHTMLSyntax()
    {
        return Syntax.ANNOTATED_HTML_5_0;
    }

    /**
     * Parses the given HTML fragment and renders the result in annotated XHTML syntax.
     * <p>
     * This method is currently used in {@code wysiwyginput.vm} and its purpose is to refresh the content of the WYSIWYG
     * editor. This method is called for instance when a macro is inserted or edited.
     *
     * @param html the HTML fragment to be rendered
     * @param syntaxId the storage syntax identifier
     * @return the XHTML result of rendering the given HTML fragment
     * @deprecated use {@link #parseAndRender(String, Syntax, EntityReference)} instead
     */
    @Deprecated(since = "11.9RC1")
    public String parseAndRender(String html, String syntaxId)
    {
        return parseAndRender(html, getSyntax(syntaxId), null);
    }

    /**
     * Parses the given HTML fragment and renders the result in annotated XHTML syntax.
     * <p>
     * This method is currently used in {@code wysiwyginput.vm} and its purpose is to refresh the content of the WYSIWYG
     * editor. This method is called for instance when a macro is inserted or edited.
     *
     * @param html the HTML fragment to be rendered
     * @param syntax the storage syntax identifier
     * @param sourceReference the reference of the html (where it's coming from)
     * @return the XHTML result of rendering the given HTML fragment
     * @since 11.9RC1
     */
    public String parseAndRender(String html, Syntax syntax, EntityReference sourceReference)
    {
        return parseAndRender(html, syntax, sourceReference, false);
    }

    /**
     * Parses the given HTML fragment and renders the result in annotated XHTML syntax.
     * <p>
     * This method is currently used in {@code wysiwyginput.vm} and its purpose is to refresh the content of the WYSIWYG
     * editor. This method is called for instance when a macro is inserted or edited.
     *
     * @param html the HTML fragment to be rendered
     * @param syntax the storage syntax identifier
     * @param sourceReference the reference of the html (where it's coming from)
     * @param restricted true if the content of this property should be executed in a restricted content, false
     *     otherwise
     * @return the XHTML result of rendering the given HTML fragment
     * @since 14.10
     * @since 14.4.7
     * @since 13.10.11
     */
    public String parseAndRender(String html, Syntax syntax, EntityReference sourceReference, boolean restricted)
    {
        XWikiDocument securityDocument = createSecurityDocument();
        XWikiDocument originalSecurityDocument = setSecurityDocument(securityDocument);

        // Save the value of the "is in rendering engine" context property.
        Object isInRenderingEngine = this.xcontextProvider.get().get(IS_IN_RENDERING_ENGINE);

        try {
            // This tells display() methods that we are inside the rendering engine and thus that they can return wiki
            // syntax and not HTML syntax (which is needed when outside the rendering engine, i.e. when we're inside
            // templates using only Velocity for example).
            this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, true);

            // If the source reference is not set, do a best effort by using the security doc reference (i.e. the
            // current document reference since most of the time the content comes from the current document.
            // However, callers of this method are expected to provide a non-null source reference for more accurate
            // results. We do this because the main caller of this method is the CKEditor extension and it needs to
            // work with several version of XWiki (including versions older than 11.9RC1 - in which this new method
            // signature was added) and for simplicity reasons is currently passing null.
            // TODO: Fix the CKEditor plugin to call the non-deprecated toAnnotatedXHTML() method and remove this
            // fallback.
            EntityReference resolvedSourceReference = sourceReference;
            if (resolvedSourceReference == null) {
                resolvedSourceReference = securityDocument.getDocumentReference();
            }

            return this.htmlConverter.parseAndRender(html, syntax, resolvedSourceReference, restricted);
        } catch (Exception e) {
            // Leave the previous HTML in case of an exception.
            return html;
        } finally {
            // Restore the value of the value of the "is in rendering engine" context property.
            if (isInRenderingEngine != null) {
                this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, isInRenderingEngine);
            } else {
                this.xcontextProvider.get().remove(IS_IN_RENDERING_ENGINE);
            }

            setSecurityDocument(originalSecurityDocument);
        }
    }

    /**
     * Produces the input for the editor by rendering the specified content template as a full HTML page, making sure
     * the skin extension hooks are resolved. The template is rendered in the context of the current document and the
     * Velocity context is not isolated so you can put the data needed by the template in the Velocity context before
     * calling this method. The advantage of using this method to obtain the editor input is that the editor doesn't
     * have to make an additional HTTP request for the content template.
     *
     * @param templateReference specifies the document that serves as the template for the editor content
     * @return the result of rendering the specified content template
     * @deprecated only the deprecated classic (iframe-based) WYSIWYG editor needs a full HTML page; use
     *     {@link #toAnnotatedXHTML(String, Syntax, EntityReference, boolean)} to produce the input of the WYSIWYG
     *     editor, which edits the content directly in the page
     */
    @Deprecated(since = "19.0.0RC1,18.10.2")
    public String render(DocumentReference templateReference)
    {
        if (!this.authorization.hasAccess(Right.VIEW, templateReference)) {
            return null;
        }

        XWikiContext xcontext = this.xcontextProvider.get();
        try {
            XWikiDocument template = xcontext.getWiki().getDocument(templateReference, xcontext);
            String templateSyntax = template.getSyntax().toIdString();
            String output = xcontext.getDoc().getRenderedContent(template.getContent(), templateSyntax, xcontext);
            // Make sure the skin extension hooks are properly replaced with style sheets includes.
            return xcontext.getWiki().getPluginManager().endParsing(output, xcontext);
        } catch (XWikiException e) {
            this.logger.debug("Failed to render [{}].", templateReference, e);
            return null;
        }
    }

    /**
     * Converts the given source text from the specified syntax to annotated XHTML, which can be used as input for the
     * WYSIWYG editor.
     *
     * @param source the text to be converted
     * @param syntaxId the syntax identifier
     * @return the annotated XHTML result of the conversion
     * @deprecated use
     */
    @Deprecated(since = "11.9RC1")
    public String toAnnotatedXHTML(String source, String syntaxId)
    {
        XWikiDocument currentDocument = this.xcontextProvider.get().getDoc();
        // Pass a null source reference when there's no current document and let the overload below handle it, so that
        // the null case is handled in a single place.
        EntityReference sourceReference = currentDocument == null ? null : currentDocument.getDocumentReference();
        return toAnnotatedXHTML(source, getSyntax(syntaxId), sourceReference);
    }

    /**
     * Converts the given source text from the specified syntax to annotated XHTML, which can be used as input for the
     * WYSIWYG editor.
     *
     * @param source the text to be converted
     * @param syntax the syntax of the source
     * @param sourceReference the reference of the source
     * @return the annotated XHTML result of the conversion
     * @since 11.9RC1
     */
    public String toAnnotatedXHTML(String source, Syntax syntax, EntityReference sourceReference)
    {
        return toAnnotatedXHTML(source, syntax, sourceReference, false);
    }

    /**
     * Converts the given source text from the specified syntax to annotated XHTML, which can be used as input for the
     * WYSIWYG editor.
     *
     * @param source the text to be converted
     * @param syntax the syntax of the source
     * @param sourceReference the reference of the source
     * @param restricted true if the content of this property should be executed in a restricted content, false
     *     otherwise
     * @return the annotated XHTML result of the conversion
     * @since 14.10
     * @since 14.4.7
     * @since 13.10.11
     */
    public String toAnnotatedXHTML(String source, Syntax syntax, EntityReference sourceReference, boolean restricted)
    {
        if (sourceReference == null) {
            // Without a source reference, we can't resolve either the author to execute as, or the document to convert
            // against. Thus we return the source unchanged, as is also done when the conversion fails below.
            return source;
        }

        XWikiDocument securityDocument = createSecurityDocument();
        XWikiDocument originalSecurityDocument = setSecurityDocument(securityDocument);

        // Save the value of the "is in rendering engine" context property.
        Object isInRenderingEngine = this.xcontextProvider.get().get(IS_IN_RENDERING_ENGINE);

        try {
            // This tells display() methods that we are inside the rendering engine and thus that they can return wiki
            // syntax and not HTML syntax (which is needed when outside the rendering engine, i.e. when we're inside
            // templates using only Velocity for example).
            this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, true);

            ContentExecution contentExecution = getContentExecution(source, syntax, sourceReference, restricted);
            // The source reference can be an object property reference (e.g. when editing a TextArea property),
            // but the converter and the author executor work at the document level, so we resolve the document
            // reference from the source reference.
            DocumentReference sourceDocumentReference =
                new DocumentReference(sourceReference.extractReference(EntityType.DOCUMENT));
            return this.authorExecutor.call(
                () -> this.htmlConverter.toHTML(source, syntax, sourceDocumentReference,
                    contentExecution.restricted()),
                contentExecution.author(),
                sourceDocumentReference);
        } catch (Exception e) {
            // Return the source text in case of an exception.
            return source;
        } finally {
            // Restore the value of the value of the "is in rendering engine" context property.
            if (isInRenderingEngine != null) {
                this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, isInRenderingEngine);
            } else {
                this.xcontextProvider.get().remove(IS_IN_RENDERING_ENGINE);
            }

            setSecurityDocument(originalSecurityDocument);
        }
    }

    /**
     * Executes the macro calls of the content edited with a WYSIWYG editor whose content syntax is not HTML (for
     * example BlockNote), so that the editor can show the output of the macro calls that were inserted or modified
     * since the content was loaded. All the macro calls are executed, not only those that were modified, because the
     * output of a macro call can depend on the rest of the content (for example the table of contents, or the
     * variables set by a script macro and used by another).
     * <p>
     * The edited content is not the stored content, so it is executed with the rights of the request effective author
     * (see {@code XWikiRequest#getEffectiveAuthor()}), which is the current user, unless the content is edited in a
     * realtime collaboration session indicated by the request: then it's the session participant with the least script
     * rights among those that changed the content, so that the current user doesn't execute, with their own rights,
     * the scripts inserted by the other participants.
     *
     * @param content the edited content, in the syntax of the editor (for example the BlockNote JSON)
     * @param editorSyntax the syntax of the editor (for example {@code blocknote/1.0}), used to parse the given content
     *            and to render the result
     * @param sourceSyntax the syntax used to save the edited content (for example {@code xwiki/2.1}): the content and
     *            the parameters of the macro calls that are edited in-place are converted to this syntax before the
     *            macros are executed, like when the content is saved
     * @param sourceReference the document where the edited content is saved, which is the context of the macro calls
     *            (for example to resolve the relative references)
     * @param restricted {@code true} to execute the macros in a restricted context (for example when editing a
     *            comment), where the macros that are not safe (for example the script macros) are not executed
     * @return the content with the output of its macro calls, in the syntax of the editor
     * @throws AccessDeniedException if the author of the calling script doesn't have programming right, because the
     *             macros are executed with the rights of the request effective author (for example the user viewing
     *             the page that holds the calling script)
     * @throws Exception if the syntax of the editor is not supported (missing parser or renderer), or if the content
     *             can't be parsed or its macros can't be executed
     * @since 19.0.0RC1
     * @since 18.10.0
     */
    @Unstable
    public String refresh(String content, Syntax editorSyntax, Syntax sourceSyntax, DocumentReference sourceReference,
        boolean restricted) throws Exception
    {
        this.authorization.checkAccess(Right.PROGRAM);

        XWikiContext xcontext = this.xcontextProvider.get();
        // Save the value of the "is in rendering engine" context property.
        Object isInRenderingEngine = xcontext.get(IS_IN_RENDERING_ENGINE);
        try {
            // This tells display() methods that we are inside the rendering engine and thus that they can return wiki
            // syntax and not HTML syntax.
            xcontext.put(IS_IN_RENDERING_ENGINE, true);
            DocumentReference author = xcontext.getRequest().getEffectiveAuthor()
                .map(this.userDocumentReferenceSerializer::serialize).orElseGet(xcontext::getUserReference);
            // The author executor sets the security document itself, with the given author as content author.
            return this.authorExecutor.call(() -> this.editedContentRefresher.refresh(content, editorSyntax,
                sourceSyntax, sourceReference, restricted), author, sourceReference);
        } finally {
            if (isInRenderingEngine != null) {
                xcontext.put(IS_IN_RENDERING_ENGINE, isInRenderingEngine);
            } else {
                xcontext.remove(IS_IN_RENDERING_ENGINE);
            }
        }
    }

    /**
     * Determines how the given source is executed. The source is executed with the rights of the author of the
     * stored content it comes from only when it is executed the same way as the stored content is when viewed: same
     * text, same syntax and at least the same restrictions. Otherwise, the source is executed with the rights of the
     * current user.
     *
     * @param source the text to be converted
     * @param syntax the syntax the source is parsed with
     * @param sourceReference the reference of the stored content the source comes from
     * @param restricted {@code true} if the caller requested a restricted execution
     * @return the author to execute the source with and whether the execution is restricted
     */
    private ContentExecution getContentExecution(String source, Syntax syntax, EntityReference sourceReference,
        boolean restricted) throws XWikiException
    {
        ContentExecution storedContentExecution = null;
        if (sourceReference instanceof DocumentReference documentReference) {
            storedContentExecution = getDocumentContentExecution(source, syntax, documentReference, restricted);
        } else if (sourceReference instanceof ObjectPropertyReference objectPropertyReference) {
            storedContentExecution =
                getObjectPropertyContentExecution(source, syntax, objectPropertyReference, restricted);
        }
        if (storedContentExecution != null) {
            return storedContentExecution;
        }
        return new ContentExecution(this.xcontextProvider.get().getUserReference(), restricted);
    }

    private ContentExecution getDocumentContentExecution(String source, Syntax syntax,
        DocumentReference documentReference, boolean restricted) throws XWikiException
    {
        XWikiContext context = this.xcontextProvider.get();
        XWikiDocument document = context.getWiki().getDocument(documentReference, context);
        if (document.getContent().equals(source) && Objects.equals(document.getSyntax(), syntax)) {
            UserReference contentAuthor = document.getAuthors().getContentAuthor();
            return new ContentExecution(this.userDocumentReferenceSerializer.serialize(contentAuthor),
                restricted || document.isRestricted());
        }
        return null;
    }

    private ContentExecution getObjectPropertyContentExecution(String source, Syntax syntax,
        ObjectPropertyReference objectPropertyReference, boolean restricted) throws XWikiException
    {
        XWikiContext context = this.xcontextProvider.get();
        XWikiDocument document = context.getWiki().getDocument(objectPropertyReference, context);
        // getXObject() doesn't accept an object property reference, so we extract the object reference from it.
        BaseObject object = document.getXObject(objectPropertyReference.extractReference(EntityType.OBJECT));
        String propertyName = objectPropertyReference.getName();
        // TextArea properties holding wiki content are parsed with the syntax of their document.
        if (object != null && source.equals(object.getStringValue(propertyName))
            && Objects.equals(document.getSyntax(), syntax))
        {
            UserReference author = document.getAuthors().getEffectiveMetadataAuthor();
            return new ContentExecution(this.userDocumentReferenceSerializer.serialize(author),
                restricted || document.isRestricted() || isRestrictedProperty(object, propertyName, context));
        }
        return null;
    }

    private boolean isRestrictedProperty(BaseObject object, String propertyName, XWikiContext context)
    {
        // The class is null when it couldn't be loaded, in which case we can't tell if the property is restricted, so
        // we consider it restricted to be safe.
        BaseClass xclass = object.getXClass(context);
        return xclass == null
            || xclass.get(propertyName) instanceof TextAreaClass textAreaClass && textAreaClass.isRestricted();
    }

    /**
     * Converts the given annotated HTML produced by the WYSIWYG editor to the specified target syntax.
     *
     * @param html the annotated HTML to be converted
     * @param targetSyntaxId the target syntax
     * @return the result of converting the given annotated HTML to the specified target syntax
     * @since 10.10RC1
     */
    public String fromAnnotatedXHTML(String html, String targetSyntaxId)
    {
        XWikiDocument originalSecurityDocument = setSecurityDocument(createSecurityDocument());

        // Save the value of the "is in rendering engine" context property.
        Object isInRenderingEngine = this.xcontextProvider.get().get(IS_IN_RENDERING_ENGINE);

        try {
            // This tells display() methods that we are inside the rendering engine and thus that they can return wiki
            // syntax and not HTML syntax (which is needed when outside the rendering engine, i.e. when we're inside
            // templates using only Velocity for example).
            this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, true);

            return this.htmlConverter.fromHTML(html, targetSyntaxId);
        } catch (Exception e) {
            // Return the HTML input in case of an exception.
            return html;
        } finally {
            // Restore the value of the value of the "is in rendering engine" context property.
            if (isInRenderingEngine != null) {
                this.xcontextProvider.get().put(IS_IN_RENDERING_ENGINE, isInRenderingEngine);
            } else {
                this.xcontextProvider.get().remove(IS_IN_RENDERING_ENGINE);
            }

            setSecurityDocument(originalSecurityDocument);
        }
    }

    /**
     * When the user switches to the Source tab he'll be able to make modifications and when he switches back to the
     * WYSIWYG tab his changes will be rendered. If the document had PR, then we need to be sure that if the user
     * doesn't have PR he won't be able to execute the code. We do this by setting as security document a clone of the
     * current document that has the current user as content author (because the content author is used to check PR).
     */
    private XWikiDocument createSecurityDocument()
    {
        XWikiContext xwikiContext = this.xcontextProvider.get();
        // We clone the document in order to not impact the environment (the document cache for example).
        XWikiDocument clonedDocument = xwikiContext.getDoc().clone();
        // In cases where there is no effective author (e.g., a REST request), fallback to the current user
        UserReference contentAuthor = xwikiContext.getRequest().getEffectiveAuthor()
            .orElseGet(() -> this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE));
        clonedDocument.getAuthors().setContentAuthor(contentAuthor);
        this.injectTemoraryAttachments(clonedDocument);
        return clonedDocument;
    }

    private void injectTemoraryAttachments(XWikiDocument clonedDocument)
    {
        Collection<XWikiAttachment> uploadedAttachments =
            this.temporaryAttachmentSessionsManager.getUploadedAttachments(clonedDocument.getDocumentReference());
        if (!uploadedAttachments.isEmpty()) {
            for (XWikiAttachment uploadedAttachment : uploadedAttachments) {
                clonedDocument.setAttachment(uploadedAttachment);
            }
        }
    }

    /**
     * Sets the document that is going to be used to check for programming rights.
     *
     * @param document the document that is going to be used to check for programming rights
     * @return the previous security document
     */
    private XWikiDocument setSecurityDocument(XWikiDocument document)
    {
        return (XWikiDocument) this.xcontextProvider.get().put(XWikiDocument.CKEY_SDOC, document);
    }

    /**
     * Builds the content needed to import the specified office attachment in the WYSIWYG editor.
     *
     * @param attachmentReference the office attachment to import
     * @param parameters the import parameters; {@code filterStyles} controls whether styles are filtered when
     *     importing office text documents; {@code useOfficeViewer} controls whether the office viewer macro is used
     *     instead of converting the content of the office file to wiki syntax;
     *     {@link AttachmentImporter#OUTPUT_SYNTAX} (since 18.10.1, 19.0.0RC1) holds the {@link Syntax} the office content
     *     is converted to, annotated XHTML by default
     * @return the content needed to import the specified attachment into the content of the WYSIWYG editor, in the
     *     requested output syntax
     */
    public String importOfficeAttachment(AttachmentReference attachmentReference, Map<String, Object> parameters)
    {
        try {
            return this.officeAttachmentImporter.importAttachment(attachmentReference, parameters);
        } catch (Exception e) {
            this.logger.warn("Failed to import office attachment [{}]. Root cause is [{}]",
                this.entityReferenceSerializer.serialize(attachmentReference), ExceptionUtils.getRootCauseMessage(e));
            return null;
        }
    }

    private Syntax getSyntax(String syntaxId)
    {
        try {
            return Syntax.valueOf(syntaxId);
        } catch (ParseException e) {
            throw new RuntimeException(String.format("Invalid syntax [%s]", syntaxId), e);
        }
    }

    /**
     * Get a macro descriptor UI information to be used for configuring a macro.
     *
     * @param macroIdAsString the identifier of a macro
     * @return an instance of {@link MacroDescriptorUI} containing all info for configuring the macro or {@code null} if
     *     it couldn't be found or initialized.
     * @since 17.5.0
     */
    public MacroDescriptorUI getMacroDescriptorUI(String macroIdAsString)
    {
        try {
            MacroId macroId = this.resolveMacroId(macroIdAsString);
            if (macroId != null && this.macroManager.exists(macroId, true)) {
                MacroDescriptor descriptor = this.macroManager.getMacro(macroId).getDescriptor();
                return this.macroDescriptorUIFactory.buildMacroDescriptorUI(descriptor);
            }
        } catch (MacroLookupException e) {
            this.logger.warn("Failed to lookup macro id [{}]. Root cause is: [{}]", macroIdAsString,
                ExceptionUtils.getRootCauseMessage(e));
        }
        return null;
    }

    /**
     * Checks if the current user has the rights needed to insert the given macro in the given document, so that the
     * WYSIWYG editor can hide the macros the current user can't use. The required rights are those that the required
     * rights analyzer reports as certain for a call of the macro with its default parameter values and an empty
     * content; the ones that need a manual review are ignored. Only the rights of the current user are checked, not the
     * required rights enforced by the document, so that the user can insert the macro and then add the missing
     * required right to the document. The macro is considered usable when these rights can't be computed, for example
     * when the required rights analyzer isn't installed or when the analysis fails.
     *
     * @param macroId the identifier of the macro to check
     * @param documentReference the document where the macro is inserted
     * @return {@code false} if the current user lacks one of the rights the macro requires in the given document,
     *     {@code true} otherwise, including when the macro identifier or the document is {@code null}
     * @since 18.10.1
     * @since 19.0.0RC1
     */
    @Unstable
    public boolean canInsertMacro(MacroId macroId, DocumentReference documentReference)
    {
        // Only the API of the required rights analysis is a dependency, so the analyzer may be missing.
        Type analyzerType = new DefaultParameterizedType(null, RequiredRightAnalyzer.class, MacroBlock.class);
        if (macroId == null || documentReference == null || !this.contextComponentManager.hasComponent(analyzerType)) {
            return true;
        }

        DocumentReference user = this.xcontextProvider.get().getUserReference();
        try {
            RequiredRightAnalyzer<MacroBlock> analyzer = this.contextComponentManager.getInstance(analyzerType);
            // The macro as inserted without any change in the macro dialog: default parameter values, empty content.
            return analyzer.analyze(new MacroBlock(macroId.getId(), Map.of(), "", false)).stream()
                .flatMap(result -> result.getRequiredRights().stream())
                .filter(requiredRight -> !requiredRight.isManualReviewNeeded())
                .allMatch(requiredRight -> this.authorizationManager.hasAccess(requiredRight.getRight(), user,
                    documentReference.extractReference(requiredRight.getEntityType())));
        } catch (Exception e) {
            this.logger.debug("Failed to compute the rights required by the macro [{}]. Root cause is [{}].", macroId,
                ExceptionUtils.getRootCauseMessage(e));
            return true;
        }
    }

    /**
     * @param macroIdAsString a string representing a macro id
     * @return the resolved macro id or {@code null} if resolving the given string fails
     */
    private MacroId resolveMacroId(String macroIdAsString)
    {
        try {
            return this.macroIdFactory.createMacroId(macroIdAsString);
        } catch (ParseException e) {
            this.logger.warn("Failed to resolve macro id [{}]. Root cause is: [{}]", macroIdAsString,
                ExceptionUtils.getRootCauseMessage(e));
            return null;
        }
    }
}
