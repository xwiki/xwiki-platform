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
package org.xwiki.display.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.inject.Inject;

import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.bridge.DocumentModelBridge;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.rendering.RenderingException;
import org.xwiki.rendering.async.AsyncContext;
import org.xwiki.rendering.async.internal.AsyncProperties;
import org.xwiki.rendering.async.internal.block.AbstractBlockAsyncRenderer;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.syntax.SyntaxType;

/**
 * Default implementation of DocumentContentAsyncRenderer.
 * 
 * @version $Id$
 * @since 11.8RC1
 */
@Component(roles = DocumentContentAsyncRenderer.class)
public class DocumentContentAsyncRenderer extends AbstractBlockAsyncRenderer
{
    /**
     * The context element holding the current locale.
     */
    private static final String LOCALE_CONTEXT_ELEMENT = "locale";

    @Inject
    private DocumentContentAsyncExecutor executor;

    @Inject
    private AsyncContext asyncContext;

    @Inject
    private DocumentAccessBridge documentAccessBridge;

    @Inject
    private EntityReferenceSerializer<String> defaultEntityReferenceSerializer;

    @Inject
    private DocumentContentAsyncParser asyncParser;

    private DocumentDisplayerParameters parameters;

    private AsyncProperties asyncProperties;

    private DocumentReference documentReference;

    private List<String> id;

    /**
     * @param document the document to execute
     * @param parameters display parameters
     * @return the context elements required during the execution
     */
    public Set<String> initialize(DocumentModelBridge document, DocumentDisplayerParameters parameters)
    {
        this.parameters = parameters;

        // Make sure the restricted property of the document is properly taken into account.
        if (document.isRestricted()) {
            parameters.setTransformationContextRestricted(true);
        }

        this.asyncProperties = this.asyncParser.getAsyncProperties(document);

        String transformationId = this.defaultEntityReferenceSerializer
            .serialize(parameters.isContentTransformed() && parameters.isTransformationContextIsolated()
                ? document.getDocumentReference() : this.documentAccessBridge.getCurrentDocumentReference());

        this.documentReference = document.getDocumentReference();

        this.executor.initialize(transformationId, document, parameters, isAsyncAllowed());

        if (isAsyncAllowed() || isCacheAllowed()) {
            // The reference does not contain the locale. The displayed document is the context document of an isolated
            // execution, and the content can come from another translation, so the result depends on both locales.
            // The content and its syntax can also be those of an old version, from the history or the recycle bin.
            this.id = createId("display", "document", "content",
                this.defaultEntityReferenceSerializer.serialize(this.documentReference), document.getLocale(),
                this.executor.getContentLocale(), this.executor.getContentDigest(), this.executor.getContentSyntax(),
                this.parameters.getSectionId(),
                this.parameters.getTargetSyntax() != null ? this.parameters.getTargetSyntax().toIdString() : "",
                transformationId, this.parameters.isContentTransformed(),
                this.parameters.isTransformationContextRestricted(), this.parameters.isTransformationContextIsolated());

            // The labels displayed by the macros of a translation must be in the language of the reader, who is reading
            // that translation, even when the author of the page did not select the locale.
            if (!Locale.ROOT.equals(this.executor.getContentLocale())) {
                Set<String> contextElements = new HashSet<>(this.asyncProperties.getContextElements());
                contextElements.add(LOCALE_CONTEXT_ELEMENT);

                return contextElements;
            }
        }

        return this.asyncProperties.getContextElements();
    }

    @Override
    public Block execute(boolean async, boolean cached) throws RenderingException
    {
        // Register the known involved references
        this.asyncContext.useEntity(this.documentReference);

        return this.executor.execute(async);
    }

    @Override
    public List<String> getId()
    {
        return this.id;
    }

    @Override
    public boolean isAsyncAllowed()
    {
        // Content which is not transformed by the displayer, like the content of a document included in the current
        // context, is executed by the caller in its own context and with the author it chooses (the include macro can
        // execute it with the author of the included content). The asynchronous execution transforms the content in
        // a background job instead, so it would be executed outside of that context and with another author. Since
        // the asynchronous execution is configured by the author of the displayed document and not by the caller, this
        // is a normal use case and not a mistake.
        // Editors convert annotated HTML back to wiki syntax when saving, so they would save the asynchronous
        // placeholder in place of the content.
        return this.asyncProperties.isAsyncAllowed() && this.parameters.isContentTransformed()
            && !isTargetSyntaxAnnotated();
    }

    private boolean isTargetSyntaxAnnotated()
    {
        Syntax targetSyntax = this.parameters.getTargetSyntax();

        return targetSyntax != null && (SyntaxType.ANNOTATED_HTML.equals(targetSyntax.getType())
            || SyntaxType.ANNOTATED_XHTML.equals(targetSyntax.getType()));
    }

    @Override
    public boolean isCacheAllowed()
    {
        // The result of displaying content which is not transformed by the displayer is the XDOM that the caller then
        // transforms in place, in its own context. Caching it would give the caller a shared XDOM which already
        // contains the result of a previous execution, in another context.
        return this.asyncProperties.isCacheAllowed() && this.parameters.isContentTransformed();
    }

    @Override
    public boolean isInline()
    {
        return false;
    }

    @Override
    public Syntax getTargetSyntax()
    {
        return this.parameters.getTargetSyntax();
    }
}
