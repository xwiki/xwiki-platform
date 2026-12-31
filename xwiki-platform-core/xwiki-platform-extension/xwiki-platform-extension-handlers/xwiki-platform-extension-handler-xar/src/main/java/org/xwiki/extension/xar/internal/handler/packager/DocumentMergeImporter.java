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
package org.xwiki.extension.xar.internal.handler.packager;

import java.util.Date;
import java.util.Objects;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.extension.xar.XWikiDocumentMerger;
import org.xwiki.extension.xar.XWikiDocumentMergerConfiguration;
import org.xwiki.extension.xar.XarExtensionException;
import org.xwiki.logging.LogLevel;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.store.merge.MergeDocumentResult;
import org.xwiki.store.merge.MergeManager;
import org.xwiki.xar.XarEntry;
import org.xwiki.xar.XarEntryType;
import org.xwiki.xar.XarEntryType.UpgradeType;
import org.xwiki.xar.XarEntryTypeResolver;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.doc.merge.MergeConfiguration;

/**
 * Take care of properly merging and saving a document.
 * 
 * @version $Id$
 */
@Component(roles = DocumentMergeImporter.class)
@Singleton
public class DocumentMergeImporter
{
    /**
     * The number of times the document is checked before saving it, when it keeps being saved by someone else while
     * it is merged.
     */
    private static final int SAVE_ATTEMPTS = 5;

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    @Named("context")
    private Provider<ComponentManager> componentManagerProvider;

    @Inject
    private XWikiDocumentMerger defaultMerger;

    @Inject
    private XarEntryTypeResolver typeResolver;

    @Inject
    private EntityReferenceSerializer<String> referenceSerializer;

    @Inject
    private MergeManager mergeManager;

    /**
     * @param comment the comment to use if saving the document
     * @param currentDocument the document currently in database
     * @param previousDocument the standard version of the document
     * @param nextDocument the new standard version of the document
     * @param configuration the configuration of the import
     * @return {@code false} if the document couldn't be imported because it kept being saved by someone else while it
     *         was merged, {@code true} otherwise
     * @throws Exception when failing to import document
     */
    public boolean importDocument(String comment, XWikiDocument previousDocument, XWikiDocument currentDocument,
        XWikiDocument nextDocument, PackageConfiguration configuration) throws Exception
    {
        XarEntryType type = this.typeResolver.getDefault();
        XWikiDocumentMerger merger = this.defaultMerger;

        ComponentManager componentManager = this.componentManagerProvider.get();

        XarEntry xarEntry = configuration.getXarEntry();
        if (xarEntry != null) {
            String reference = "document:" + this.referenceSerializer.serialize(xarEntry);

            // Resolve the type
            XarEntryType configuredType = this.typeResolver.resolve(xarEntry, false);

            // Try a merger specific to the type name
            if (configuredType != null
                && componentManager.hasComponent(XWikiDocumentMerger.class, configuredType.getName())) {
                // Try a merger specific to the XAR entry type
                merger = componentManager.getInstance(XWikiDocumentMerger.class, configuredType.getName());
            } else if (componentManager.hasComponent(XWikiDocumentMerger.class, reference)) {
                // Try a merger specific to the document reference
                merger = componentManager.getInstance(XWikiDocumentMerger.class, reference);
            }

            if (configuredType != null) {
                type = configuredType;
            }
        }

        XWikiDocumentMergerConfiguration mergeConfiguration = new XWikiDocumentMergerConfiguration();
        mergeConfiguration.setAuthorReference(configuration.getUserReference());
        mergeConfiguration.setConflictActions(configuration.getConflictActions());
        mergeConfiguration.setType(getUpgradeType(type));

        return mergeAndSave(merger, mergeConfiguration, previousDocument, currentDocument, nextDocument, comment,
            configuration);
    }

    private boolean mergeAndSave(XWikiDocumentMerger merger, XWikiDocumentMergerConfiguration mergeConfiguration,
        XWikiDocument previousDocument, XWikiDocument currentDocument, XWikiDocument nextDocument, String comment,
        PackageConfiguration configuration) throws Exception
    {
        // The version of the document from the database that the document to save is computed from.
        XWikiDocument mergedDocument = currentDocument;
        XWikiDocument documentToSave =
            merge(merger, previousDocument, mergedDocument, nextDocument, mergeConfiguration);

        // The document can be saved by someone else while it is merged, e.g. while the conflict question waits for an
        // answer. The answer applies to the version of the document it was given for, so the changes saved since then
        // are merged into the document to save, and the question is asked again if they conflict.
        XWikiContext xcontext = this.xcontextProvider.get();
        for (int attempt = 1; documentToSave != null && documentToSave != mergedDocument; attempt++) {
            XWikiDocument storedDocument =
                xcontext.getWiki().getDocument(nextDocument.getDocumentReferenceWithLocale(), xcontext);
            if (isSameVersion(mergedDocument, storedDocument)) {
                saveDocument(documentToSave, storedDocument, comment, configuration);

                return true;
            } else if (attempt == SAVE_ATTEMPTS) {
                return false;
            }

            storedDocument.loadAttachmentsContentSafe(xcontext);
            XWikiDocument rebasedDocument = rebase(mergedDocument, storedDocument, documentToSave);
            if (rebasedDocument != null) {
                documentToSave = rebasedDocument;
            } else {
                documentToSave = merge(merger, previousDocument, storedDocument, nextDocument, mergeConfiguration);
            }
            mergedDocument = storedDocument;
        }

        return true;
    }

    private XWikiDocument merge(XWikiDocumentMerger merger, XWikiDocument previousDocument,
        XWikiDocument currentDocument, XWikiDocument nextDocument, XWikiDocumentMergerConfiguration configuration)
        throws XarExtensionException
    {
        return merger.merge(currentDocument != null && !currentDocument.isNew() ? currentDocument : null,
            previousDocument, nextDocument, configuration);
    }

    /**
     * Merges the changes saved since the document to save was computed.
     *
     * @param mergedDocument the version of the document from the database that the document to save is computed from
     * @param storedDocument the current version of the document in the database
     * @param documentToSave the document to save, computed from the merged document
     * @return the document to save with the changes saved since the merged document, or {@code null} if they can't be
     *         merged without asking again what to do: the document was created or deleted since then, or the changes
     *         conflict
     */
    private XWikiDocument rebase(XWikiDocument mergedDocument, XWikiDocument storedDocument,
        XWikiDocument documentToSave)
    {
        if (mergedDocument == null || mergedDocument.isNew() || storedDocument.isNew()) {
            return null;
        }

        MergeConfiguration mergeConfiguration = new MergeConfiguration();
        mergeConfiguration.setProvidedVersionsModifiables(false);
        MergeDocumentResult result =
            this.mergeManager.mergeDocument(mergedDocument, storedDocument, documentToSave, mergeConfiguration);
        if (result.hasConflicts() || result.getLog().hasLogLevel(LogLevel.ERROR)) {
            return null;
        }

        return (XWikiDocument) result.getMergeResult();
    }

    private boolean isSameVersion(XWikiDocument document, XWikiDocument storedDocument)
    {
        if (document == null || document.isNew()) {
            return storedDocument.isNew();
        }

        return !storedDocument.isNew() && Objects.equals(document.getVersion(), storedDocument.getVersion());
    }

    private UpgradeType getUpgradeType(XarEntryType type)
    {
        if (type != null) {
            return type.getUpgradeType();
        }

        return null;
    }

    /**
     * @param document the document to save
     * @param storedDocument the current version of the document in the database
     */
    private void saveDocument(XWikiDocument document, XWikiDocument storedDocument, String comment,
        PackageConfiguration configuration) throws Exception
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        XWikiDocument currentDocument = storedDocument;

        if (!currentDocument.isNew()) {
            if (document != currentDocument) {
                // A document that isn't based on the stored version (e.g. the new version of the document, or a
                // document merged with the changes saved after the version it was computed from) is applied on it.
                if (!isSameVersion(document, currentDocument)) {
                    // Avoid modifying the cached document
                    currentDocument = currentDocument.clone();

                    currentDocument.loadAttachmentsContentSafe(xcontext);
                    currentDocument.apply(document);
                } else {
                    currentDocument = document;
                }
            }
        } else {
            currentDocument = document;
        }

        if (currentDocument.isCached()) {
            // Avoid modifying the cached document
            currentDocument = currentDocument.clone();
        }

        // Set document authors
        setDocumentAuthor(currentDocument, document, configuration);

        saveDocumentSetContextUser(currentDocument, comment);
    }

    private void setDocumentAuthor(XWikiDocument currentDocument, XWikiDocument document,
        PackageConfiguration configuration)
    {
        DocumentReference configuredUser = configuration.getUserReference();
        if (configuredUser != null) {
            if (currentDocument.isNew()) {
                currentDocument.setCreatorReference(configuredUser);
            }
            currentDocument.setAuthorReference(configuredUser);
            currentDocument.setContentAuthorReference(configuredUser);

            // Set attachments authors
            for (XWikiAttachment attachment : currentDocument.getAttachmentList()) {
                if (attachment.isContentDirty()) {
                    attachment.setAuthorReference(currentDocument.getAuthorReference());
                }
            }
        } else {
            if (document != currentDocument) {
                if (currentDocument.isNew()) {
                    currentDocument.setCreatorReference(document.getCreatorReference());
                }
                currentDocument.setAuthorReference(document.getAuthorReference());
                currentDocument.setContentAuthorReference(document.getContentAuthorReference());

                // Set attachments authors
                for (XWikiAttachment attachment : document.getAttachmentList()) {
                    if (attachment.isContentDirty()) {
                        currentDocument.getAttachment(attachment.getFilename())
                            .setAuthorReference(attachment.getAuthorReference());
                    }
                }
            }

            // Make sure to keep the content author we want
            currentDocument.setContentDirty(false);
            currentDocument.setContentUpdateDate(new Date());
        }
    }

    private void saveDocumentSetContextUser(XWikiDocument document, String comment) throws Exception
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        DocumentReference userReference = xcontext.getUserReference();

        try {
            // Make sure to have context user corresponding to document author for badly designed listeners expecting
            // the document to actually be saved by context user
            xcontext.setUserReference(document.getAuthorReference());

            xcontext.getWiki().saveDocument(document, comment, false, xcontext);
        } finally {
            xcontext.setUserReference(userReference);
        }
    }
}
