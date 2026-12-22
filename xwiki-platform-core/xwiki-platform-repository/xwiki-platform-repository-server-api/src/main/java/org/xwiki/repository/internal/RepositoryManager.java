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
package org.xwiki.repository.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.Response;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.extension.DefaultExtensionDependency;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionAuthor;
import org.xwiki.extension.ExtensionComponent;
import org.xwiki.extension.ExtensionDependency;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.ExtensionIssueManagement;
import org.xwiki.extension.ExtensionNotFoundException;
import org.xwiki.extension.ExtensionScm;
import org.xwiki.extension.ExtensionSupportPlans;
import org.xwiki.extension.ResolveException;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.internal.ExtensionUtils;
import org.xwiki.extension.internal.converter.ExtensionComponentConverter;
import org.xwiki.extension.internal.converter.ExtensionIdConverter;
import org.xwiki.extension.internal.converter.ExtensionPatternConverter;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.ExtensionRepositoryManager;
import org.xwiki.extension.repository.result.IterableResult;
import org.xwiki.extension.version.Version;
import org.xwiki.extension.version.Version.Type;
import org.xwiki.extension.version.internal.DefaultVersion;
import org.xwiki.extension.version.internal.DefaultVersionConstraint;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.AttachmentReferenceResolver;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.PageReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.rendering.listener.reference.AttachmentResourceReference;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.listener.reference.ResourceType;
import org.xwiki.rendering.parser.ResourceReferenceParser;
import org.xwiki.rendering.renderer.reference.ResourceReferenceTypeSerializer;
import org.xwiki.repository.internal.reference.ExtensionResourceReference;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.sheet.SheetBinder;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReferenceResolver;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.StringProperty;

/**
 * Expose various tools to manipulate extensions in the wiki.
 * 
 * @version $Id$
 */
@Component(roles = RepositoryManager.class)
@Singleton
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class RepositoryManager
{
    private static final Pattern PATTERN_NEWLINE = Pattern.compile("[\n\r]");

    private static final LocalDocumentReference EXTENSION_VERSIONSHOME_REFERENCE =
        new LocalDocumentReference("ExtensionCode", "VersionsHome");

    private static final LocalDocumentReference PROJECT_VERSIONSHOME_REFERENCE =
        new LocalDocumentReference("ExtensionCode", "ProjectVersionsHome");

    private class Versions
    {
        private final Map<Version, Long> versions = new HashMap<>();

        private long lastIndex;

        public void addVersion(Version version, Long index)
        {
            this.versions.put(version, index);
            if (index != null && index > this.lastIndex) {
                this.lastIndex = index;
            }
        }
    }

    /**
     * Get the reference of the class in the current wiki.
     */
    @Inject
    @Named("default")
    private DocumentReferenceResolver<EntityReference> referenceResolver;

    @Inject
    @Named("current")
    private DocumentReferenceResolver<EntityReference> currentResolver;

    @Inject
    @Named("current")
    private DocumentReferenceResolver<String> currentStringResolver;

    /**
     * Used to validate download reference.
     */
    @Inject
    @Named("link")
    private ResourceReferenceParser resourceReferenceParser;

    @Inject
    private ResourceReferenceTypeSerializer resourceReferenceSerializer;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    @Named("local")
    private EntityReferenceSerializer<String> localReferenceSerializer;

    @Inject
    @Named("compactwiki")
    private EntityReferenceSerializer<String> compactwikiReferenceSerializer;

    @Inject
    private ExtensionRepositoryManager extensionRepositoryManager;

    /**
     * Used to validate download reference.
     */
    @Inject
    private AttachmentReferenceResolver<String> attachmentResolver;

    @Inject
    private QueryManager queryManager;

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private RepositoryConfiguration configuration;

    @Inject
    private ExtensionFactory extensionFactory;

    @Inject
    private ExtensionStore extensionStore;

    @Inject
    @Named("document")
    private SheetBinder documentSheetBinder;

    @Inject
    private ContextualAuthorizationManager authorization;

    @Inject
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceResolver;

    @Inject
    private ObservationManager observation;

    @Inject
    private Logger logger;

    private int maxTitleSize = -1;

    private int maxStringPropertySize = -1;

    public void validateExtension(XWikiDocument document, boolean save) throws XWikiException, QueryException
    {
        BaseObject extensionObject = document.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);

        if (extensionObject == null) {
            // Not an extension
            return;
        }

        boolean needSave = false;

        XWikiContext xcontext = this.xcontextProvider.get();

        // Update the legacy recommended property based on the support

        ExtensionSupportPlans supportPlans = this.extensionStore.resolveExtensionSupportPlans(
            this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SUPPORTPLANS));
        boolean recommended = !supportPlans.getSupporters().isEmpty();
        if (this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_RECOMMENDED,
            false) != recommended) {
            extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_RECOMMENDED, recommended ? "1" : "0", xcontext);

            needSave = true;
        }

        // Update deprecated field

        needSave |= inheritDeprecated(document, extensionObject, xcontext);

        // Update last version field

        String lastVersion = StringUtils.defaultString(findExtensionLastVersion(document));
        // The last version can change while the extension stays valid, e.g. when the repository stops accepting
        // manually published downloads
        if (updateLastVersion(lastVersion, extensionObject, xcontext)) {
            needSave = true;
        }

        // Update valid extension field

        boolean valid;
        if (StringUtils.isEmpty(lastVersion)) {
            valid = false;
        } else if (this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED,
            false)) {
            // A deprecated extension is not recommended for new installations, so it's not exposed to the Extension
            // Manager
            valid = false;
        } else {
            valid = isValid(document, extensionObject, xcontext);
        }

        if (valid) {
            this.logger.debug("The extension in the document [{}] is valid", document.getDocumentReference());
        } else {
            this.logger.debug("The extension in the document [{}] is not valid", document.getDocumentReference());
        }

        if (this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false) != valid) {
            extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION, valid ? "1" : "0", xcontext);

            needSave = true;
        }

        // Save document
        if (save && needSave) {
            xcontext.getWiki().saveDocument(document, "Validated extension", true, xcontext);
        }
    }

    /**
     * Mark the extension as deprecated if its project is deprecated.
     *
     * @return true if the extension object was modified
     */
    private boolean inheritDeprecated(XWikiDocument document, BaseObject extensionObject, XWikiContext xcontext)
        throws XWikiException
    {
        if (this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, false)
            || !this.extensionStore.isInDeprecatedProject(document)) {
            return false;
        }

        extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, "1", xcontext);

        return true;
    }

    /**
     * Apply the deprecated status of a project to all its extensions, if it was just modified.
     * <p>
     * The right to edit the extensions is not checked on purpose: being allowed to edit the project is enough to decide
     * the status of its extensions.
     *
     * @param projectDocument the project document which was just saved
     * @throws QueryException when failing to search for the extensions of the project
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public void updateDeprecatedExtensions(XWikiDocument projectDocument) throws QueryException
    {
        boolean deprecated = this.extensionStore.isDeprecatedProject(projectDocument);

        // Don't touch the extensions when the status of the project did not change, to not lose the status of the
        // extensions which are individually deprecated
        if (!this.extensionStore.isProject(projectDocument)
            || this.extensionStore.isDeprecatedProject(projectDocument.getOriginalDocument()) == deprecated) {
            return;
        }

        for (DocumentReference extensionReference : this.extensionStore
            .getProjectExtensionReferences(projectDocument.getDocumentReference())) {
            try {
                updateDeprecatedExtension(extensionReference, deprecated);
            } catch (Exception e) {
                this.logger.error("Failed to update the deprecated status of the extension [{}] from project [{}]",
                    extensionReference, projectDocument.getDocumentReference(), e);
            }
        }
    }

    private void updateDeprecatedExtension(DocumentReference extensionReference, boolean deprecated)
        throws XWikiException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        // Avoid modifying the cached document
        XWikiDocument extensionDocument = xcontext.getWiki().getDocument(extensionReference, xcontext).clone();
        BaseObject extensionObject = this.extensionStore.getExtensionObject(extensionDocument);

        if (extensionObject != null && this.extensionStore.getBooleanValue(extensionObject,
            XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, false) != deprecated) {
            extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, deprecated ? "1" : "0", xcontext);

            // Indicate in the history who is behind the change, but keep the effective author since it's the one which
            // gives its rights to the page
            extensionDocument.getAuthors().setOriginalMetadataAuthor(
                this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE));

            // The rest of the metadata (especially the validity) is updated by the listener called during the save
            xcontext.getWiki().saveDocument(extensionDocument,
                "Updated the deprecated status to match the project", true, xcontext);
        }
    }

    /**
     * Compare all version located in a document to find the last one.
     * <p>
     * When the repository doesn't accept manually published downloads, the versions published that way can't be
     * downloaded, so the last version is the latest one that can. A version published that way is the last version
     * only when no other version can be downloaded: the extension is then not valid, and its page tells why.
     *
     * @param extensionDocument the extension document
     * @return the last version
     * @throws QueryException when failing to resolve the last version
     * @throws XWikiException when failing to read the repository configuration
     */
    private String findExtensionLastVersion(XWikiDocument extensionDocument) throws QueryException, XWikiException
    {
        String extensionId = this.extensionStore.getExtensionId(extensionDocument);
        boolean manualDownloadAllowed = this.configuration.isManualDownloadAllowed();
        String type = getExtensionType(extensionDocument);

        if (this.extensionStore.isVersionPageEnabled(extensionDocument)) {
            if (manualDownloadAllowed) {
                return this.extensionStore.getExtensionLastVersion(extensionId);
            }

            List<String> versions = this.extensionStore.getExtensionVersionsLatestFirst(extensionId);
            for (String version : versions) {
                if (!isManualVersion(extensionDocument, type, version)) {
                    return version;
                }
            }

            return versions.isEmpty() ? null : versions.get(0);
        } else {
            DocumentReference versionClassReference =
                getClassReference(extensionDocument, XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE);

            List<BaseObject> versionObjects = extensionDocument.getXObjects(versionClassReference);

            DefaultVersion lastVersion = null;
            DefaultVersion lastDownloadableVersion = null;
            if (versionObjects != null) {
                for (BaseObject versionObject : versionObjects) {
                    DefaultVersion version = getVersion(versionObject, extensionId);
                    if (version != null) {
                        if (lastVersion == null || version.compareTo(lastVersion) > 0) {
                            lastVersion = version;
                        }
                        if ((lastDownloadableVersion == null || version.compareTo(lastDownloadableVersion) > 0)
                            && (manualDownloadAllowed
                                || !isManualVersion(extensionDocument, type, version.getValue()))) {
                            lastDownloadableVersion = version;
                        }
                    }
                }
            }

            DefaultVersion result = lastDownloadableVersion != null ? lastDownloadableVersion : lastVersion;

            return result != null ? result.getValue() : null;
        }
    }

    /**
     * @return the version held by the passed version object, or null if it has none or belongs to another extension
     */
    private DefaultVersion getVersion(BaseObject versionObject, String extensionId)
    {
        if (versionObject != null) {
            String versionId = this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_ID);

            if (StringUtils.isEmpty(versionId) || Objects.equals(extensionId, versionId)) {
                String versionString =
                    this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION);
                if (versionString != null) {
                    return new DefaultVersion(versionString);
                }
            }
        }

        return null;
    }

    private String getExtensionType(XWikiDocument extensionDocument)
    {
        BaseObject extensionObject = extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);

        return extensionObject != null
            ? this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE) : null;
    }

    private String findProjectLastVersion(XWikiDocument projectDocument) throws QueryException
    {
        String projectId = this.extensionStore.getProjectId(projectDocument);

        return this.extensionStore.getProjectLastVersion(projectId);
    }

    private DocumentReference getClassReference(XWikiDocument document, EntityReference localReference)
    {
        return this.referenceResolver.resolve(localReference, document.getDocumentReference().getWikiReference());
    }

    /**
     * @param extensionDocument the extension document
     * @param extensionObject the extension object
     * @param xcontext the XWiki context
     * @return true if the extension is valid from Extension Manager point of view
     * @throws XWikiException unknown issue when manipulating the model
     */
    private boolean isValid(XWikiDocument extensionDocument, BaseObject extensionObject, XWikiContext xcontext)
        throws XWikiException
    {
        String extensionId = this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID);
        boolean valid = !StringUtils.isBlank(extensionId);
        if (valid) {
            // Type
            String type = this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE);

            valid = this.configuration.isValidType(type);

            if (valid) {
                valid = false;

                // Versions with a manually published download don't count when the repository doesn't accept them
                boolean manualDownloadAllowed = this.configuration.isManualDownloadAllowed();

                // Legacy Versions
                List<BaseObject> extensionVersions =
                    extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE);
                if (extensionVersions != null) {
                    for (BaseObject extensionVersionObject : extensionVersions) {
                        if (extensionVersionObject != null) {
                            String extensionVersion = this.extensionStore.getValue(extensionVersionObject,
                                XWikiRepositoryModel.PROP_VERSION_VERSION);
                            ResourceReference download =
                                getDownloadReference(extensionDocument, type, extensionVersion);
                            if (manualDownloadAllowed || download == null || !isManualDownload(download)) {
                                valid =
                                    isVersionValid(extensionDocument, type, extensionVersion, download, xcontext);

                                if (!valid) {
                                    return false;
                                }
                            }
                        }
                    }
                }

                // New version storage
                if (this.extensionStore.isVersionPageEnabled(extensionObject)) {
                    // Current version
                    String lastVersion = extensionDocument.getStringValue(XWikiRepositoryModel.PROP_LASTVERSION);
                    if (StringUtils.isNotBlank(lastVersion)) {
                        ResourceReference download = getDownloadReference(extensionDocument, type, lastVersion);
                        if (manualDownloadAllowed || download == null || !isManualDownload(download)) {
                            valid = isVersionValid(extensionDocument, type, lastVersion, download, xcontext);

                            if (!valid) {
                                return false;
                            }
                        }
                    }
                }
            }
        }

        return valid;
    }

    /**
     * Tell whether the repository refuses to serve the download of an extension version because it was published by
     * hand while the repository only accepts the downloads imported from another repository.
     *
     * @param document the document holding the extension metadata
     * @param extensionVersion the version of the extension
     * @return false when the download of the version was published by hand (a file attached to the extension page or
     *         a URL) and the repository doesn't accept such downloads, true otherwise (including when the version has
     *         no download)
     * @throws XWikiException when failing to read the repository configuration or the version metadata
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public boolean isDownloadAllowed(XWikiDocument document, String extensionVersion) throws XWikiException
    {
        if (this.configuration.isManualDownloadAllowed()) {
            return true;
        }

        // A version without metadata in this repository is proxied: it's downloaded from the repository it comes from
        // (and resolving its download reference would mean a remote request)
        if (this.extensionStore.isVersionProxyingEnabled(document)
            && getExtensionVersionObject(document, extensionVersion, false, this.xcontextProvider.get()) == null) {
            return true;
        }

        return !isManualVersion(document, getExtensionType(document), extensionVersion);
    }

    private boolean isManualVersion(XWikiDocument document, String type, String extensionVersion)
    {
        ResourceReference download = getDownloadReference(document, type, extensionVersion);

        return download != null && isManualDownload(download);
    }

    /**
     * Tell whether a version was published by hand, from the download value of its metadata, which avoids loading the
     * metadata of each version when checking many of them.
     *
     * @param document the document holding the extension metadata
     * @param extensionVersion the version of the extension
     * @param download the download value of the version metadata, empty when it has none
     * @return true if the download of the version is a file attached to the extension page or a URL
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public boolean isManualDownload(XWikiDocument document, String extensionVersion, String download)
    {
        if (StringUtils.isEmpty(getExtensionType(document))) {
            // No file to download
            return false;
        }

        ResourceReference reference = StringUtils.isNotEmpty(download) ? this.resourceReferenceParser.parse(download)
            : getAttachmentDownloadReference(document, extensionVersion);

        return reference != null && isManualDownload(reference);
    }

    /**
     * @return the download reference of the version, or null when the extension has no file to download, the version
     *         has no download or it can't be resolved
     */
    private ResourceReference getDownloadReference(XWikiDocument document, String type, String extensionVersion)
    {
        if (StringUtils.isEmpty(type) || StringUtils.isBlank(extensionVersion)) {
            return null;
        }

        try {
            return getDownloadReference(document, extensionVersion);
        } catch (Exception e) {
            this.logger.debug("Cannot obtain download source reference for version [({})]", extensionVersion, e);

            return null;
        }
    }

    private boolean isVersionValid(XWikiDocument document, String type, String extensionVersion,
        ResourceReference resourceReference, XWikiContext xcontext)
    {
        // Has a version
        if (StringUtils.isBlank(extensionVersion)) {
            this.logger.debug("No actual version provided for document [{}({})]",
                XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE, document.getDocumentReference());

            return false;
        }

        boolean valid;

        if (StringUtils.isEmpty(type)) {
            // We don't care about the file when type is "no file"
            valid = true;
        } else if (resourceReference != null) {
            if (ResourceType.ATTACHMENT.equals(resourceReference.getType())) {
                AttachmentReference attachmentReference =
                    this.attachmentResolver.resolve(resourceReference.getReference(), document.getDocumentReference());

                XWikiDocument attachmentDocument;
                try {
                    if (attachmentReference.getDocumentReference().equals(document.getDocumentReference())) {
                        attachmentDocument = document;
                    } else {
                        attachmentDocument =
                            xcontext.getWiki().getDocument(attachmentReference.getDocumentReference(), xcontext);
                    }

                    valid = attachmentDocument.getAttachment(attachmentReference.getName()) != null;
                } catch (XWikiException e) {
                    this.logger.error("Failed to get document [{}]", attachmentReference.getDocumentReference(), e);

                    valid = false;
                }

                if (!valid) {
                    this.logger.debug("Attachment [{}] does not exist", attachmentReference);
                }
            } else if (ResourceType.URL.equals(resourceReference.getType())
                || ExtensionResourceReference.TYPE.equals(resourceReference.getType())) {
                valid = true;
            } else {
                valid = false;

                this.logger.debug("Unknown resource type [{}]", resourceReference.getType());
            }
        } else {
            valid = false;

            this.logger.debug("No actual download provided for version [{}]", extensionVersion);
        }

        return valid;
    }

    /**
     * @param resourceReference the download reference of an extension version
     * @return true if the download was published by hand on the extension page (an attached file or a URL), rather
     *         than imported from a Maven repository
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public static boolean isManualDownload(ResourceReference resourceReference)
    {
        return ResourceType.ATTACHMENT.equals(resourceReference.getType())
            || ResourceType.URL.equals(resourceReference.getType());
    }

    public void validateExtensions() throws QueryException, XWikiException
    {
        Query query = this.queryManager.createQuery("select doc.fullName from Document doc, doc.object("
            + XWikiRepositoryModel.EXTENSION_CLASSNAME + ") as extension", Query.XWQL);

        for (String documentName : query.<String>execute()) {
            // Avoid modifying the cached document
            validateExtension(getDocument(documentName).clone(), true);
        }
    }

    /**
     * Update the extension last version if needed.
     * 
     * @throws XWikiException when failing to update the last version of the extension
     * @throws QueryException when failing to update the last version of the extension
     * @since 18.7.0RC1
     * @since 18.4.4
     * @since 17.10.12
     */
    public void updateLastExtensionVersion(DocumentReference extensionReference) throws XWikiException, QueryException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        XWikiDocument extensionDocument = xcontext.getWiki().getDocument(extensionReference, xcontext);

        if (!extensionDocument.isNew()) {
            // Avoid modifying cached document
            extensionDocument = extensionDocument.clone();

            if (updateLastExtensionVersion(extensionDocument, xcontext)) {
                xcontext.getWiki().saveDocument(extensionDocument, "Updated last version of the extension", true,
                    xcontext);
            }
        }
    }

    private boolean updateLastExtensionVersion(XWikiDocument extensionDocument, XWikiContext xcontext)
        throws XWikiException, QueryException
    {
        BaseObject extensionObject = extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);

        if (extensionObject == null) {
            // Not an extension
            return false;
        }

        return updateLastExtensionVersion(extensionObject, xcontext);
    }

    private boolean updateLastExtensionVersion(BaseObject extensionObject, XWikiContext xcontext)
        throws QueryException, XWikiException
    {
        String lastVersion = StringUtils.defaultString(findExtensionLastVersion(extensionObject.getOwnerDocument()));

        return updateLastVersion(lastVersion, extensionObject, xcontext);
    }

    /**
     * Update the project last version if needed.
     * 
     * @throws XWikiException when failing to update the last version of the extension
     * @throws QueryException when failing to update the last version of the extension
     * @since 18.7.0RC1
     * @since 18.4.4
     */
    public void updateLastProjectVersion(DocumentReference projectReference) throws XWikiException, QueryException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        XWikiDocument projectDocument = xcontext.getWiki().getDocument(projectReference, xcontext);

        if (!projectDocument.isNew()) {
            // Avoid modifying cached document
            projectDocument = projectDocument.clone();

            if (updateLastProjectVersion(projectDocument, xcontext)) {
                xcontext.getWiki().saveDocument(projectDocument, "Updated last version of the extension", true,
                    xcontext);
            }
        }
    }

    /**
     * Update the project last version if needed.
     * 
     * @throws XWikiException when failing to update the last version of the extension
     * @throws QueryException when failing to update the last version of the extension
     * @since 18.7.0RC1
     * @since 18.4.4
     */
    public void updateLastProjectVersion(XWikiDocument projectDocument) throws XWikiException, QueryException
    {
        updateLastProjectVersion(projectDocument, this.xcontextProvider.get());
    }

    private boolean updateLastProjectVersion(XWikiDocument projectDocument, XWikiContext xcontext)
        throws XWikiException, QueryException
    {
        BaseObject projectObject = projectDocument.getXObject(XWikiRepositoryModel.PROJECT_CLASSREFERENCE);

        if (projectObject == null) {
            // Not an extension
            return false;
        }

        return updateLastProjectVersion(projectObject, xcontext);
    }

    private boolean updateLastProjectVersion(BaseObject extensionObject, XWikiContext xcontext)
        throws QueryException, XWikiException
    {
        String lastVersion = StringUtils.defaultString(findProjectLastVersion(extensionObject.getOwnerDocument()));

        return updateLastVersion(lastVersion, extensionObject, xcontext);
    }

    private boolean updateLastVersion(String lastVersion, BaseObject extensionObject, XWikiContext xcontext)
        throws XWikiException
    {
        boolean needSave = false;

        // No last version is stored as an empty value, which getValue returns as the passed default
        if (!Strings.CS.equals(StringUtils.defaultString(lastVersion),
            this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_LASTVERSION, ""))) {
            extensionObject.set(XWikiRepositoryModel.PROP_LASTVERSION, lastVersion, xcontext);

            needSave = true;
        }

        return needSave;
    }

    private XWikiDocument getDocument(String fullName) throws XWikiException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        return xcontext.getWiki().getDocument(this.currentStringResolver.resolve(fullName), xcontext);
    }

    /**
     * @param document the document holding the extension metadata
     * @param extensionVersion the version for which to return the download reference
     * @return the download reference
     * @throws ResolveException when failing to resolve the download reference
     * @throws XWikiException when failing to resolve the download reference
     */
    public ResourceReference getDownloadReference(XWikiDocument document, String extensionVersion)
        throws ResolveException, XWikiException
    {
        String downloadURL = null;

        BaseObject extensionVersionObject =
            getExtensionVersionObject(document, extensionVersion, false, this.xcontextProvider.get());
        if (extensionVersionObject != null) {
            downloadURL =
                this.extensionStore.getValue(extensionVersionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD);
        } else if (this.extensionStore.isVersionProxyingEnabled(document)) {
            downloadURL = resolveExtensionDownloadURL(document, extensionVersion);
        }

        ResourceReference resourceReference = null;

        if (StringUtils.isNotEmpty(downloadURL)) {
            resourceReference = this.resourceReferenceParser.parse(downloadURL);
        } else {
            resourceReference = getAttachmentDownloadReference(document, extensionVersion);
        }

        return resourceReference;
    }

    /**
     * @return the reference of the file attached to the extension page for the version, named
     *         {@code <id>-<version>.<type>} or without the groupId prefix of the identifier, or null if there is none
     */
    private ResourceReference getAttachmentDownloadReference(XWikiDocument document, String extensionVersion)
    {
        BaseObject extensionObject = document.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);
        String extensionId = this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID);

        String fileName = extensionId + '-' + extensionVersion + '.'
            + this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE);

        XWikiAttachment attachment = document.getAttachment(fileName);
        if (attachment == null) {
            // Try without the prefix
            int index = fileName.indexOf(':');
            if (index != -1 && index < extensionId.length()) {
                fileName = fileName.substring(index + 1);

                attachment = document.getAttachment(fileName);
            }
        }

        return attachment != null
            ? new AttachmentResourceReference(this.entityReferenceSerializer.serialize(attachment.getReference()))
            : null;
    }

    /**
     * This method should be used only, when the info about extension version cannot be obtained from document xobjects
     * but should be proxied.
     */
    private String resolveExtensionDownloadURL(XWikiDocument extensionDocument, String extensionVersion)
        throws ResolveException
    {
        Extension extension = resolveExtensionVersion(extensionDocument, extensionVersion);
        if (extension == null) {
            return null;
        }
        return getDownloadURL(extension);
    }

    private Version getRemoteVersions(String extensionId, ExtensionRepository repository, Type type,
        Map<Version, String> remoteVersions) throws ResolveException
    {
        Version lastVersion = null;

        IterableResult<Version> versionsIterable = repository.resolveVersions(extensionId, 0, -1);

        for (Version version : versionsIterable) {
            if (type == null || version.getType() == type) {
                remoteVersions.putIfAbsent(version, extensionId);
            }

            lastVersion = version;
        }

        return lastVersion;
    }

    private DocumentReference tryUpdateExtension(Extension extension, ExtensionRepository repository, Type type,
        TreeMap<Version, String> versions, DocumentReference projectReference)
        throws AccessDeniedException, XWikiException, QueryException
    {
        // Search for an existing extension page
        DocumentReference extensionDocumentReference =
            this.extensionStore.getExistingExtensionDocumentReferenceById(extension.getId().getId());

        // If the extension already exist, update it
        if (extensionDocumentReference != null) {
            // Update the extension
            return updateExtension(extension, extensionDocumentReference, repository, type, versions, projectReference);
        }

        return null;
    }

    private DocumentReference tryUpdateProject(Extension extension, ExtensionRepository repository, Type type,
        TreeMap<Version, String> versions) throws QueryException, XWikiException, AccessDeniedException
    {
        // A project type is null, by definition
        if (extension.getType() == null) {
            // Search for an extension project page
            DocumentReference projectDocumentReference =
                this.extensionStore.getExistingProjectDocumentReferenceById(extension.getId().getId());

            if (projectDocumentReference != null) {
                // Update the project
                updateProject(extension, projectDocumentReference, repository, type, versions);

                return projectDocumentReference;
            }
        }

        return null;
    }

    private DocumentReference startNewPage(Extension extension) throws XWikiException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        DocumentReference documentReference = new DocumentReference(xcontext.getWikiId(),
            Arrays.asList("Extension", extension.getName()), XWiki.DEFAULT_SPACE_HOMEPAGE);

        // Search for an available location for the page
        for (int i = 1; xcontext.getWiki().exists(documentReference, xcontext); ++i) {
            documentReference = new DocumentReference(xcontext.getWikiId(),
                Arrays.asList("Extension", extension.getName() + ' ' + i), XWiki.DEFAULT_SPACE_HOMEPAGE);
        }

        return documentReference;
    }

    /**
     * Create or update an extension from the metadata found in the indicated repository.
     * 
     * @param extensionId the identifier of the extension to import
     * @param repository the repository from which to import the extension
     * @param type the type of versions to import, or {@code null} to import all types of versions
     * @return the reference to the main document created or updated for the extension
     * @throws QueryException when failing to import the extension
     * @throws XWikiException when failing to import the extension
     * @throws ResolveException when failing to import the extension
     * @throws AccessDeniedException when failing to import the extension
     */
    public DocumentReference importExtension(String extensionId, ExtensionRepository repository, Type type)
        throws QueryException, XWikiException, ResolveException, AccessDeniedException
    {
        return importExtension(extensionId, repository, type, null);
    }

    /**
     * Create or update an extension from the metadata found in the indicated repository.
     * 
     * @param extensionId the identifier of the extension to import
     * @param repository the repository from which to import the extension
     * @param type the type of versions to import, or {@code null} to import all types of versions
     * @param projectReference the reference to the project document to associate the extension to
     * @return the reference to the main document created or updated for the extension
     * @throws QueryException when failing to import the extension
     * @throws XWikiException when failing to import the extension
     * @throws ResolveException when failing to import the extension
     * @throws AccessDeniedException when failing to import the extension
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public DocumentReference importExtension(String extensionId, ExtensionRepository repository, Type type,
        DocumentReference projectReference)
        throws QueryException, XWikiException, ResolveException, AccessDeniedException
    {
        TreeMap<Version, String> extensionVersions = new TreeMap<>();

        Version lastVersion = getRemoteVersions(extensionId, repository, type, extensionVersions);

        if (lastVersion == null) {
            throw new ExtensionNotFoundException(
                "Can't find any version for the extension [" + extensionId + "] on repository [" + repository + "]");
        } else if (extensionVersions.isEmpty()) {
            // If no valid version import the last version
            extensionVersions.put(lastVersion, extensionId);
        } else {
            // Select the last valid version
            lastVersion = extensionVersions.lastKey();
        }

        Extension extension = repository.resolve(new ExtensionId(extensionId, lastVersion));

        // Update existing extension when it exist
        DocumentReference reference =
            tryUpdateExtension(extension, repository, type, extensionVersions, projectReference);
        if (reference != null) {
            return reference;
        }

        // Update existing project when it exist
        reference = tryUpdateProject(extension, repository, type, extensionVersions);
        if (reference != null) {
            return reference;
        }

        // No page already exist, create a new one
        DocumentReference extensionDocumentReference = startNewPage(extension);

        // Fill the extension page
        return updateExtension(extension, extensionDocumentReference, repository, type, extensionVersions,
            projectReference);
    }

    /**
     * Create or update a project from the metadata found in the indicated repository.
     * 
     * @param extensionId the identifier of the project to import
     * @param repository the repository from which to import the project
     * @param type the type of versions to import, or {@code null} to import all types of versions
     * @return the reference to the main document created or updated for the project
     * @throws QueryException when failing to import the project
     * @throws XWikiException when failing to import the project
     * @throws ResolveException when failing to import the project
     * @throws AccessDeniedException when failing to import the project
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public DocumentReference importProject(String extensionId, ExtensionRepository repository, Type type)
        throws QueryException, XWikiException, ResolveException, AccessDeniedException
    {
        TreeMap<Version, String> extensionVersions = new TreeMap<>();

        Version lastVersion = getRemoteVersions(extensionId, repository, type, extensionVersions);

        if (lastVersion == null) {
            throw new ExtensionNotFoundException(
                "Can't find any version for the extension [" + extensionId + "] on repository [" + repository + "]");
        } else if (extensionVersions.isEmpty()) {
            // If no valid version import the last version
            extensionVersions.put(lastVersion, extensionId);
        } else {
            // Select the last valid version
            lastVersion = extensionVersions.lastKey();
        }

        Extension extension = repository.resolve(new ExtensionId(extensionId, lastVersion));

        // Update existing project, if one exist
        DocumentReference reference = tryUpdateProject(extension, repository, type, extensionVersions);
        if (reference != null) {
            return reference;
        }

        // Update existing extension, if one exist
        reference = tryUpdateExtension(extension, repository, type, extensionVersions, null);
        if (reference != null) {
            return reference;
        }

        // No page already exist, create a new one
        DocumentReference projectDocumentReference = startNewPage(extension);

        // TODO: get the list of extension from the project poms

        // Fill the project page
        updateProject(extension, projectDocumentReference, repository, type, extensionVersions);

        return projectDocumentReference;
    }

    private DocumentReference updateExtension(Extension extension, DocumentReference extensionDocumentReference,
        ExtensionRepository repository, Type type, TreeMap<Version, String> remoteVersions,
        DocumentReference projectReference) throws AccessDeniedException, XWikiException, QueryException
    {
        // Make sure the current user is allowed to edit the extension document before performing any side effect
        // (saving the extension document, creating or deleting version pages, etc.).
        this.authorization.checkAccess(Right.EDIT, extensionDocumentReference);

        this.observation.notify(new ExtensionImportStartingEvent(), extensionDocumentReference);

        try {
            String extensionId = extension.getId().getId();

            XWikiContext xcontext = this.xcontextProvider.get();

            // /////////////////
            // Preparation

            XWikiDocument extensionDocument = xcontext.getWiki().getDocument(extensionDocumentReference, xcontext);
            BaseObject extensionObject = this.extensionStore.getExtensionObject(extensionDocument);

            // Get former ids versions
            TreeMap<Version, String> previousRemoteVersions = new TreeMap<>();
            List<String> previousIds = getPreviousIDs(extension);
            if (CollectionUtils.isEmpty(previousIds)) {
                // If it's empty but not explicitly empty it means it's unset so we use the old behavior of using
                // features as previous ids
                if (previousIds == null) {
                    Collection<ExtensionId> features = extension.getExtensionFeatures();
                    for (ExtensionId feature : features) {
                        try {
                            getRemoteVersions(feature.getId(), repository, type, previousRemoteVersions);
                        } catch (ResolveException e) {
                            // Ignore
                        }
                    }
                }
            } else {
                // Use the explicit previous ids
                for (String previousId : previousIds) {
                    try {
                        getRemoteVersions(previousId, repository, type, previousRemoteVersions);
                    } catch (ResolveException e) {
                        // Ignore
                    }
                }
            }

            // /////////////////
            // Version pages

            // The versions moved from the main page to dedicated version pages
            Set<String> migratedVersions = new HashSet<>();

            boolean isVersionPage = this.extensionStore.isVersionPageEnabled(extensionObject);
            if (isVersionPage) {
                // Make sure the Versions home page exist
                updateExtensionVersionHome(extensionDocument, xcontext);

                // Move the versions still stored in the main page to dedicated version pages
                migrateLegacyExtensionVersions(extensionDocument, migratedVersions);

                // Update version pages
                updateExtensionVersions(extension, extensionDocument, repository, remoteVersions,
                    previousRemoteVersions, xcontext);
            }

            // /////////////////
            // Main page

            boolean needSave = false;

            // Reload the document in case it's changed during the version update
            extensionDocument = xcontext.getWiki().getDocument(extensionDocumentReference, xcontext);

            // Avoid modifying the cached document
            extensionDocument = extensionDocument.clone();

            if (extensionDocument.isNew()) {
                // Copy the template
                extensionDocument.readFromTemplate(
                    this.currentResolver.resolve(XWikiRepositoryModel.EXTENSION_TEMPLATEREFERENCE), xcontext);

                needSave = true;
            }

            // Update document

            extensionObject = this.extensionStore.getExtensionObject(extensionDocument);
            if (extensionObject == null) {
                extensionObject = extensionDocument.newXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE, xcontext);
                needSave = true;
            }

            if (!Strings.CS.equals(extensionId,
                this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID, (String) null))) {
                extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_ID, extensionId, xcontext);
                needSave = true;
            }

            // Make sure we use the dedicated version page mode
            needSave |= this.extensionStore.setVersionPageEnabled(extensionObject);

            // Update main extension page

            needSave |= updateExtension(extension, extensionObject, projectReference, xcontext);
            needSave |= updateExtensionMain(extension, extensionObject, xcontext);
            needSave |= updateExtensionVersionDependencies(extension, extensionDocument);

            // Proxy marker

            BaseObject extensionProxyObject =
                extensionDocument.getXObject(XWikiRepositoryModel.EXTENSIONPROXY_CLASSREFERENCE);
            if (extensionProxyObject == null) {
                extensionProxyObject =
                    extensionDocument.newXObject(XWikiRepositoryModel.EXTENSIONPROXY_CLASSREFERENCE, xcontext);
                extensionProxyObject.setIntValue(XWikiRepositoryModel.PROP_PROXY_AUTOUPDATE, 1);
                needSave = true;
            }

            needSave |= update(extensionProxyObject, XWikiRepositoryModel.PROP_PROXY_REPOSITORYID,
                repository.getDescriptor().getId());
            needSave |= update(extensionProxyObject, XWikiRepositoryModel.PROP_PROXY_REPOSITORYTYPE,
                repository.getDescriptor().getType());
            needSave |= update(extensionProxyObject, XWikiRepositoryModel.PROP_PROXY_REPOSITORYURI,
                repository.getDescriptor().getURI().toString());

            // Versions

            // Cleanup the version and dependency objects of the reloaded main page
            needSave |= cleanExtensionMainPageVersions(extension, extensionDocument, migratedVersions, remoteVersions,
                previousRemoteVersions, xcontext);

            if (!isVersionPage) {
                updateExtensionVersions(extension, extensionDocument, repository, remoteVersions,
                    previousRemoteVersions, xcontext);
            }

            // Update last version
            needSave |= updateLastExtensionVersion(extensionObject, xcontext);

            // Save
            if (needSave) {
                saveDocument(extensionDocument,
                    "Imported extension [" + extensionId + "] from repository [" + repository.getDescriptor() + "]",
                    xcontext);
            }

            return extensionDocument.getDocumentReference();
        } finally {
            this.observation.notify(new ExtensionImportFinishedEvent(), extensionDocumentReference);
        }
    }

    /**
     * Move to dedicated version pages the versions still stored in the main page. The corresponding objects are not
     * removed from the main page here: the main page is reloaded after the version pages are updated, so the removal is
     * done by {@link #cleanExtensionMainPageVersions} on the reloaded document.
     *
     * @param extensionDocument the main page of the extension
     * @param migratedVersions the versions moved to dedicated version pages
     * @throws XWikiException when failing to save a version page
     */
    private void migrateLegacyExtensionVersions(XWikiDocument extensionDocument, Set<String> migratedVersions)
        throws XWikiException
    {
        List<BaseObject> versionObjects =
            extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE);
        if (versionObjects != null) {
            for (BaseObject versionObject : versionObjects) {
                if (versionObject != null && moveLegacyVersion(extensionDocument, versionObject)) {
                    migratedVersions
                        .add(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION));
                }
            }
        }
    }

    private boolean cleanExtensionMainPageVersions(Extension extension, XWikiDocument extensionDocument,
        Set<String> migratedVersions, TreeMap<Version, String> remoteVersions,
        TreeMap<Version, String> previousRemoteVersions, XWikiContext xcontext)
    {
        boolean needSave = false;

        Set<String> validVersions = new HashSet<>();

        // Check the versions proxy mode
        boolean versionProxyEnabled = this.extensionStore.isVersionProxyingEnabled(extensionDocument);

        // Remove unexisting versions
        List<BaseObject> versionObjects =
            extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE);
        if (versionObjects != null) {
            for (BaseObject versionObject : versionObjects) {
                if (versionObject != null) {
                    String version =
                        this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION);

                    // Remove the object if:
                    // * the version has been moved to a dedicated version page
                    // * the version is blank
                    // * versions should be proxied
                    // A version which is not moved yet is kept: it appeared after the migration and will be moved by
                    // the next import.
                    if (migratedVersions.contains(version) || StringUtils.isBlank(version) || (versionProxyEnabled
                        && !new DefaultVersion(version).equals(extension.getId().getVersion()))) {
                        extensionDocument.removeXObject(versionObject);
                        needSave = true;
                    } else {
                        if (!remoteVersions.containsKey(new DefaultVersion(version))
                            && previousRemoteVersions.containsKey(new DefaultVersion(version))) {
                            // Version are stored on dedicated pages
                            // The version does not exist on remote repository
                            String type = extension.getType();
                            if (!isVersionValid(extensionDocument, type, version,
                                getDownloadReference(extensionDocument, type, version), xcontext)) {
                                // The version is invalid, removing it to not make the whole extension invalid
                                extensionDocument.removeXObject(versionObject);
                                needSave = true;
                            } else {
                                // The version is valid, lets keep it
                                validVersions.add(version);
                            }
                        } else {
                            // This version exist on remote repository
                            validVersions.add(version);
                        }
                    }
                }
            }
        }

        // Current version is valid
        validVersions.add(extension.getId().getVersion().getValue());

        // Cleanup dependencies not associated to valid versions
        List<BaseObject> dependencyObjects =
            extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONDEPENDENCY_CLASSREFERENCE);
        if (dependencyObjects != null) {
            for (BaseObject dependencyObject : dependencyObjects) {
                if (dependencyObject != null) {
                    String version = this.extensionStore.getValue(dependencyObject,
                        XWikiRepositoryModel.PROP_DEPENDENCY_EXTENSIONVERSION);

                    if (!validVersions.contains(version)) {
                        // The version is invalid, removing it to not make the whole extension invalid
                        extensionDocument.removeXObject(dependencyObject);
                        needSave = true;
                    }
                }
            }
        }

        return needSave;
    }

    private void updateExtensionVersions(Extension extension, XWikiDocument extensionDocument,
        ExtensionRepository repository, TreeMap<Version, String> remoteVersions,
        TreeMap<Version, String> previousRemoteVersions, XWikiContext xcontext) throws XWikiException, QueryException
    {
        // Check the versions proxy mode
        boolean versionProxyEnabled = this.extensionStore.isVersionProxyingEnabled(extensionDocument);

        // Gather already stored versions stored in dedicated pages, to avoid re-importing them. It means that it won't
        // fix any problem in exist version pages, but re-verifying all version pages with every import is very slow
        // and useless 99% of the time.
        Versions validPageVersions = new Versions();

        // Remove version pages corresponding to not existing versions
        cleanNotExistingExtensionVersionPages(extensionDocument, extension.getId().getVersion(), remoteVersions,
            previousRemoteVersions, versionProxyEnabled, validPageVersions, xcontext);

        // Update versions associated to previous extension ids
        long index = 0;
        for (Map.Entry<Version, String> entry : previousRemoteVersions.entrySet()) {
            Version version = entry.getKey();
            String id = entry.getValue();

            // Give priority to the main extension versions in case of conflict
            if (!remoteVersions.containsKey(version)) {
                // Skip already stored versions, unless the index is invalid
                Long versionIndex = validPageVersions.versions.get(version);
                if (versionIndex == null || versionIndex != index) {
                    updateExtensionVersion(id, version, extension, repository, index, extensionDocument);
                }

                // Increment index even if the version was skipped, to ensure that the index is always incremented for
                // each
                // version in the remoteVersions map
                index++;
            }
        }

        // Update main extension versions
        for (Map.Entry<Version, String> entry : remoteVersions.entrySet()) {
            Version version = entry.getKey();
            String id = entry.getValue();

            // Skip already stored versions, unless the index is invalid
            Long versionIndex = validPageVersions.versions.get(version);
            if (versionIndex == null || versionIndex != index) {
                updateExtensionVersion(id, version, extension, repository, index, extensionDocument);
            }

            // Increment index even if the version was skipped, to ensure that the index is always incremented for each
            // version in the remoteVersions map
            index++;
        }
    }

    private void updateProject(Extension project, DocumentReference projectDocumentReference,
        ExtensionRepository repository, Type type, TreeMap<Version, String> projectVersions)
        throws AccessDeniedException, XWikiException, QueryException
    {
        // Make sure the current user is allowed to edit the extension document before performing any side effect
        // (saving the extension document, creating or deleting version pages, etc.).
        this.authorization.checkAccess(Right.EDIT, projectDocumentReference);

        this.observation.notify(new ProjectImportStartingEvent(), projectDocumentReference);

        try {
            String projectId = project.getId().getId();

            XWikiContext xcontext = this.xcontextProvider.get();

            // /////////////////////
            // Preparation

            XWikiDocument projectDocument = xcontext.getWiki().getDocument(projectDocumentReference, xcontext);

            // /////////////////////
            // Versions

            // Make sure the Versions home page exist
            updateProjectVersionHome(projectDocument, xcontext);

            // Gather already stored versions stored in dedicated pages, to avoid re-importing them. It means that it
            // won't fix any problem in exist version pages, but re-verifying all version pages with every import is
            // very slow and useless 99% of the time.
            Versions validPageVersions = new Versions();

            // Remove version pages corresponding to not existing versions
            cleanNotExistingProjectVersionPages(projectDocumentReference, project.getId().getVersion(), projectVersions,
                validPageVersions, xcontext);

            // The versions whose release note has been moved to a dedicated version page
            Set<String> migratedVersions = new HashSet<>();

            // Update project versions
            long index = 0;
            for (Map.Entry<Version, String> entry : projectVersions.entrySet()) {
                Version version = entry.getKey();

                // Skip already stored versions, unless the index is invalid
                Long versionIndex = validPageVersions.versions.get(version);
                if (versionIndex == null || versionIndex != index) {
                    updateProjectVersion(entry.getValue(), version, project, repository, index, projectDocument,
                        migratedVersions);
                }

                // Increment index even if the version was skipped, to ensure that the index is always incremented for
                // eachversion in the remoteVersions map
                index++;
            }

            // /////////////////////
            // Main page

            boolean needSave = false;

            // Reload the document in case it changed during the versions update
            projectDocument = xcontext.getWiki().getDocument(projectDocumentReference, xcontext);

            // Avoid modifying the cached document
            projectDocument = projectDocument.clone();

            if (projectDocument.isNew()) {
                // Copy the template
                projectDocument.readFromTemplate(
                    this.currentResolver.resolve(XWikiRepositoryModel.PROJECT_TEMPLATEREFERENCE), xcontext);

                needSave = true;
            }

            // Update document

            BaseObject projectObject = this.extensionStore.getProjectObject(projectDocument);
            if (projectObject == null) {
                projectObject = projectDocument.newXObject(XWikiRepositoryModel.PROJECT_CLASSREFERENCE, xcontext);
                needSave = true;
            }

            if (!Strings.CS.equals(projectId,
                this.extensionStore.getValue(projectObject, XWikiRepositoryModel.PROP_EXTENSION_ID, (String) null))) {
                projectObject.set(XWikiRepositoryModel.PROP_EXTENSION_ID, projectId, xcontext);
                needSave = true;
            }

            // Update main project page

            needSave |= updateProject(project, projectObject, xcontext);
            needSave |= updateProjectMain(project, projectObject, xcontext);

            // Versions

            // Remove from the reloaded main page the release notes moved to dedicated version pages
            for (String migratedVersion : migratedVersions) {
                BaseObject legacyVersionObject =
                    projectDocument.getXObject(XWikiRepositoryModel.PROJECTVERSION_CLASSREFERENCE,
                        XWikiRepositoryModel.PROP_VERSION_VERSION, migratedVersion, false);
                if (legacyVersionObject != null) {
                    projectDocument.removeXObject(legacyVersionObject);
                    needSave = true;
                }
            }

            // Make sure last version is up to date
            needSave |= updateLastProjectVersion(projectObject, xcontext);

            // Save

            if (needSave) {
                saveDocument(projectDocument,
                    "Imported project [" + projectId + "] from repository [" + repository.getDescriptor() + "]",
                    xcontext);
            }

            // Update project's extensions

            // Search for extensions
            List<String> extensionIds =
                this.extensionStore.getExtensionIds(projectDocument.getDocumentReference().getLastSpaceReference());

            // Update extensions
            for (String extensionId : extensionIds) {
                try {
                    importExtension(extensionId, repository, type, projectDocumentReference);
                } catch (Exception e) {
                    this.logger.error("Failed to import extension [{}] from project [{}] on repository [{}]",
                        extensionId, repository.getDescriptor(), projectId, e);
                }
            }
        } finally {
            this.observation.notify(new ProjectImportFinishedEvent(), projectDocumentReference);
        }
    }

    private void cleanNotExistingExtensionVersionPages(XWikiDocument extensionDocument, Version currentVersion,
        TreeMap<Version, String> extensionVersions, TreeMap<Version, String> featureVersions,
        boolean versionProxyEnabled, Versions validPageVersions, XWikiContext xcontext)
        throws QueryException, XWikiException
    {
        EntityReference versionsSpaceReference = new EntityReference(XWikiRepositoryModel.EXTENSIONVERSIONS_SPACENAME,
            EntityType.SPACE, extensionDocument.getDocumentReference().getLocalDocumentReference().getParent());
        Query query = this.queryManager
            .createQuery("select doc.fullName, version.version, version.index from Document doc, doc.object("
                + XWikiRepositoryModel.EXTENSIONVERSION_CLASSNAME
                + ") version where doc.space = :spaceExact OR doc.space like :spaceLike", Query.XWQL);
        String spaceReference = this.localReferenceSerializer.serialize(versionsSpaceReference);
        query.bindValue("spaceExact", spaceReference);
        query.bindValue("spaceLike").like(spaceReference + ".%");

        List<Object[]> results = query.execute();

        XWiki xwiki = xcontext.getWiki();
        for (Object[] result : results) {
            DocumentReference documentReference = this.currentStringResolver.resolve((String) result[0]);
            Version version = new DefaultVersion((String) result[1]);
            Long index = (Long) result[2];

            // Remove the document if:
            // * the versions does not exist
            // * versions should be proxied but it's not the current one
            if (versionProxyEnabled || (!currentVersion.equals(version) && !extensionVersions.containsKey(version)
                && !featureVersions.containsKey(version))) {
                XWikiDocument document = xwiki.getDocument(documentReference, xcontext);
                xwiki.deleteDocument(document, xcontext);
            } else if (!documentReference.equals(extensionDocument.getDocumentReference())) {
                // Remember already existing valid version stored in dedicated pages
                validPageVersions.addVersion(version, index);
            }
        }
    }

    private void cleanNotExistingProjectVersionPages(DocumentReference projectDocumentReference, Version currentVersion,
        TreeMap<Version, String> extensionVersions, Versions validPageVersions, XWikiContext xcontext)
        throws QueryException, XWikiException
    {
        EntityReference versionsSpaceReference = new EntityReference(XWikiRepositoryModel.EXTENSIONVERSIONS_SPACENAME,
            EntityType.SPACE, projectDocumentReference.getLocalDocumentReference().getParent());
        Query query = this.queryManager
            .createQuery("select doc.fullName, version.version, version.index from Document doc, doc.object("
                + XWikiRepositoryModel.PROJECTVERSION_CLASSNAME
                + ") version where doc.space = :space OR doc.space like :space", Query.XWQL);
        query.bindValue("space", this.localReferenceSerializer.serialize(versionsSpaceReference) + ".%");
        List<Object[]> results = query.execute();

        XWiki xwiki = xcontext.getWiki();
        for (Object[] result : results) {
            Version version = new DefaultVersion((String) result[1]);
            Long index = (Long) result[2];

            // Remove the document if the version does not exist
            if (!currentVersion.equals(version) && !extensionVersions.containsKey(version)) {
                DocumentReference documentReference = this.currentStringResolver.resolve((String) result[0]);
                XWikiDocument document = xwiki.getDocument(documentReference, xcontext);
                xwiki.deleteDocument(document, xcontext);
            } else {
                // Remember already existing valid version stored in dedicated pages
                validPageVersions.addVersion(version, index);
            }
        }
    }

    private void saveDocument(XWikiDocument document, String comment, XWikiContext xcontext) throws XWikiException
    {
        document.setAuthorReference(xcontext.getUserReference());
        if (document.isNew()) {
            document.setContentAuthorReference(xcontext.getUserReference());
            document.setCreatorReference(xcontext.getUserReference());
        }

        xcontext.getWiki().saveDocument(document, comment, xcontext);
    }

    private boolean updateExtensionVersion(String id, Version version, Extension extension,
        ExtensionRepository repository, long index, XWikiDocument extensionDocument)
    {
        try {
            Extension versionExtension;
            if (version.equals(extension.getId().getVersion())) {
                versionExtension = extension;
            } else if (this.extensionStore.isVersionProxyingEnabled(extensionDocument)) {
                return false;
            } else {
                versionExtension = repository.resolve(new ExtensionId(id, version));
            }

            // Update version related information
            return updateExtensionVersion(versionExtension, extensionDocument, index);
        } catch (Exception e) {
            this.logger.error("Failed to resolve extension with id [{}] and version [{}] on repository [{}]", id,
                version, repository, e);
        }

        return false;
    }

    private void updateProjectVersion(String id, Version version, Extension extension, ExtensionRepository repository,
        long index, XWikiDocument projectDocument, Set<String> migratedVersions)
    {
        try {
            Extension versionExtension;
            if (version.equals(extension.getId().getVersion())) {
                versionExtension = extension;
            } else {
                versionExtension = repository.resolve(new ExtensionId(id, version));
            }

            // Update version related information
            updateProjectVersion(versionExtension, projectDocument, index, migratedVersions);
        } catch (Exception e) {
            this.logger.error("Failed to resolve project with id [{}] and version [{}] on repository [{}]", id, version,
                repository, e);
        }
    }

    /**
     * @param extensionDocument the document holder the main extension metadata
     * @param version the version for which to return the object
     * @param xcontext the XWiki Context
     * @return the object holding the extension version metadata, or null if none could be found
     * @throws XWikiException when failing to get the extension version object
     * @since 17.9.0RC1
     */
    public BaseObject getExtensionVersionObject(XWikiDocument extensionDocument, String version, XWikiContext xcontext)
        throws XWikiException
    {
        return getExtensionVersionObject(extensionDocument, version, true, xcontext);
    }

    /**
     * @param extensionDocument the document holder the main extension metadata
     * @param version the version for which to return the object
     * @param allowProxying true if the method to follow the proxy when the version cannot be found locally
     * @param xcontext the XWiki Context
     * @return the object holding the extension version metadata, or null if none could be found
     * @throws XWikiException when failing to get the extension version object
     * @since 17.9.0RC1
     */
    public BaseObject getExtensionVersionObject(XWikiDocument extensionDocument, String version, boolean allowProxying,
        XWikiContext xcontext) throws XWikiException
    {
        XWikiDocument extensionVersionDocument =
            this.extensionStore.getExtensionVersionDocument(extensionDocument, version, xcontext);

        if (version == null) {
            List<BaseObject> objects =
                extensionVersionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE);

            if (objects == null || objects.isEmpty()) {
                return null;
            } else {
                return objects.get(objects.size() - 1);
            }
        }

        BaseObject extensionVersionObject =
            extensionVersionDocument.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
                XWikiRepositoryModel.PROP_VERSION_VERSION, version, false);

        if (extensionVersionObject == null && allowProxying
            && this.extensionStore.isVersionProxyingEnabled(extensionDocument)) {
            // No ExtensionVersionClass object for the version, but proxy is enabled, so try to find remotely
            Extension extension = null;
            try {
                extension = resolveExtensionVersion(extensionDocument, version);
            } catch (ExtensionNotFoundException e) {
                this.logger.debug("No extension could be found remotely with version [{}] for extension page [{}]",
                    version, extensionDocument.getDocumentReference());
            } catch (ResolveException e) {
                throw new WebApplicationException(e, Response.Status.INTERNAL_SERVER_ERROR);
            }

            // No extension could be found for the provided version
            if (extension == null) {
                return null;
            }

            // Create a "detached" xobject for that extension version
            // FIXME: find a more elegant solution
            try {
                XWikiDocument extensionDocumentClone = extensionDocument.clone();
                updateExtensionVersion(extension, extensionDocumentClone, 0, xcontext);
                extensionVersionObject =
                    extensionDocumentClone.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
                        XWikiRepositoryModel.PROP_VERSION_VERSION, version, false);
            } catch (XWikiException e) {
                throw new WebApplicationException(e, Response.Status.INTERNAL_SERVER_ERROR);
            }
        }

        return extensionVersionObject;
    }

    private boolean updateExtensionMain(Extension extension, BaseObject extensionObject, XWikiContext xcontext)
        throws XWikiException
    {
        boolean needSave = false;

        // Description
        if (StringUtils.isEmpty(this.extensionStore.getValue(extensionObject,
            XWikiRepositoryModel.PROP_EXTENSION_DESCRIPTION, (String) null))) {
            extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_DESCRIPTION, getDescription(extension), xcontext);
            needSave = true;
        }

        // Issue Management
        ExtensionIssueManagement issueManagement = extension.getIssueManagement();
        if (issueManagement != null) {
            if (issueManagement.getSystem() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ISSUEMANAGEMENT_SYSTEM,
                    issueManagement.getSystem());
            }
            if (issueManagement.getURL() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ISSUEMANAGEMENT_URL,
                    issueManagement.getURL());
            }
        }

        return needSave;
    }

    private boolean updateProjectMain(Extension project, BaseObject projectObject, XWikiContext xcontext)
        throws XWikiException
    {
        return updateExtensionMain(project, projectObject, xcontext);
    }

    // Null is used to indicate that the property is not set at all
    @SuppressWarnings("java:S1168")
    private List<String> getPreviousIDs(Extension extension)
    {
        String previousIdsString =
            extension.getProperty(Extension.IKEYPREFIX + XWikiRepositoryModel.PROP_EXTENSION_PREVIOUSIDS);
        if (previousIdsString != null) {
            return ExtensionUtils.importPropertyStringList(previousIdsString, true);
        }

        return null;
    }

    private boolean updateExtension(Extension extension, BaseObject extensionObject, DocumentReference projectReference,
        XWikiContext xcontext) throws XWikiException
    {
        boolean needSave = false;

        // Update properties

        // Project
        if (projectReference != null) {
            needSave |=
                update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_PROJECT, this.compactwikiReferenceSerializer
                    .serialize(projectReference, extensionObject.getOwnerDocument().getDocumentReference()));
        }

        // Type
        needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE,
            StringUtils.defaultString(extension.getType()));

        // Name
        needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_NAME, extension.getName());

        // Summary
        needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SUMMARY, getSummary(extension));

        // Category
        if (extension.getCategory() != null) {
            needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_CATEGORY, extension.getCategory());
        }

        // Website
        /*
         * Don't import website since most of the time we want the new page to be the extension entry point needSave |=
         * update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_WEBSITE, extension.getWebSite());
         */

        // License
        if (!extension.getLicenses().isEmpty()
            && !Strings.CS.equals(extension.getLicenses().iterator().next().getName(), this.extensionStore
                .getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_LICENSENAME, (String) null))) {
            extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_LICENSENAME,
                extension.getLicenses().iterator().next().getName(), xcontext);
            needSave = true;
        }

        // SCM
        ExtensionScm scm = extension.getScm();
        if (scm != null) {
            if (scm.getUrl() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SCMURL, scm.getUrl());
            }
            if (scm.getConnection() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SCMCONNECTION,
                    scm.getConnection().toString());
            }
            if (scm.getDeveloperConnection() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SCMDEVCONNECTION,
                    scm.getDeveloperConnection().toString());
            }
            if (scm.getTag() != null) {
                needSave |= update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_SCMTAG, scm.getTag());
            }
        }

        // Authors
        needSave |= updateAuthors(extensionObject, extension.getAuthors());

        // Features
        needSave |= updateFeatures(XWikiRepositoryModel.PROP_EXTENSION_FEATURES, extensionObject,
            extension.getExtensionFeatures());

        // Previous ids
        List<String> previousIds = getPreviousIDs(extension);
        needSave |=
            updateCollection(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_PREVIOUSIDS, previousIds, xcontext);
        extensionObject.set(XWikiRepositoryModel.PROP_EXTENSION_PREVIOUSIDS_EMPTY,
            (previousIds != null && previousIds.isEmpty()) ? "1" : "0", xcontext);

        // Allowed namespaces
        needSave |= updateCollection(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ALLOWEDNAMESPACES,
            extension.getAllowedNamespaces(), xcontext);

        // Properties
        needSave |= updateProperties(extensionObject, extension);

        return needSave;
    }

    private boolean updateProject(Extension project, BaseObject projectObject, XWikiContext xcontext)
        throws XWikiException
    {
        boolean needSave = false;

        // Update properties

        // Name
        needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_NAME, project.getName());

        // Summary
        needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_SUMMARY, getSummary(project));

        // Website
        /*
         * Don't import website since most of the time we want the new page to be the extension entry point needSave |=
         * update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_WEBSITE, extension.getWebSite());
         */

        // License
        if (!project.getLicenses().isEmpty()
            && !Strings.CS.equals(project.getLicenses().iterator().next().getName(), this.extensionStore
                .getValue(projectObject, XWikiRepositoryModel.PROP_EXTENSION_LICENSENAME, (String) null))) {
            projectObject.set(XWikiRepositoryModel.PROP_EXTENSION_LICENSENAME,
                project.getLicenses().iterator().next().getName(), xcontext);
            needSave = true;
        }

        // SCM
        ExtensionScm scm = project.getScm();
        if (scm != null) {
            if (scm.getUrl() != null) {
                needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_SCMURL, scm.getUrl());
            }
            if (scm.getConnection() != null) {
                needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_SCMCONNECTION,
                    scm.getConnection().toString());
            }
            if (scm.getDeveloperConnection() != null) {
                needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_SCMDEVCONNECTION,
                    scm.getDeveloperConnection().toString());
            }
            if (scm.getTag() != null) {
                needSave |= update(projectObject, XWikiRepositoryModel.PROP_EXTENSION_SCMTAG, scm.getTag());
            }
        }

        // Authors
        needSave |= updateAuthors(projectObject, project.getAuthors());

        // Properties
        needSave |= updateProperties(projectObject, project);

        return needSave;
    }

    private String getSummary(Extension extension)
    {
        String summary = extension.getSummary();
        if (summary != null) {
            // Extract first not blank line
            Matcher matcher = PATTERN_NEWLINE.matcher(summary);
            int previousIndex = 0;
            while (matcher.find()) {
                int index = matcher.start();
                String str = summary.substring(previousIndex, index);
                if (StringUtils.isNotBlank(str)) {
                    summary = str.trim();
                    break;
                }
            }
            // truncated to max title size in case it's too long, TODO: should probably be handled at a lower level)
            if (summary.length() > getMaxTitleSize()) {
                summary = summary.substring(0, getMaxTitleSize());
            }
        } else {
            summary = "";
        }

        return summary;
    }

    private int getMaxTitleSize()
    {
        if (this.maxTitleSize == -1) {
            XWikiContext xcontext = this.xcontextProvider.get();
            if (xcontext != null) {
                this.maxTitleSize = xcontext.getWiki().getStore().getLimitSize(xcontext, XWikiDocument.class, "title");
            }
        }

        return this.maxTitleSize != -1 ? this.maxTitleSize : 768;
    }

    private int getMaxStringPropertySize()
    {
        if (this.maxStringPropertySize == -1) {
            XWikiContext xcontext = this.xcontextProvider.get();
            if (xcontext != null) {
                this.maxStringPropertySize =
                    xcontext.getWiki().getStore().getLimitSize(xcontext, StringProperty.class, "value");
            }
        }

        return this.maxStringPropertySize != -1 ? this.maxStringPropertySize : 768;
    }

    private String getDescription(Extension extension)
    {
        String description;

        if (extension.getDescription() != null) {
            description = extension.getDescription();
        } else if (extension.getSummary() != null) {
            description = extension.getSummary();
        } else {
            description = "";
        }

        return description;
    }

    private boolean updateAuthors(BaseObject extensionObject, Collection<ExtensionAuthor> authors) throws XWikiException
    {
        List<String> authorIds = new ArrayList<>(authors.size());

        for (ExtensionAuthor author : authors) {
            authorIds.add(resolveAuthorId(author.getName()));
        }

        return update(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_AUTHORS, authorIds);
    }

    private boolean updateFeatures(String fieldName, BaseObject extensionObject, Collection<ExtensionId> features)
        throws XWikiException
    {
        List<String> featureStrings = new ArrayList<>(features.size());

        for (ExtensionId feature : features) {
            featureStrings.add(ExtensionIdConverter.toString(feature));
        }

        return update(extensionObject, fieldName, featureStrings);
    }

    private String resolveAuthorId(String authorName)
    {
        String[] authorElements = StringUtils.split(authorName, ' ');

        XWikiContext xcontext = this.xcontextProvider.get();

        String authorId = resolveAuthorIdOnWiki(xcontext.getWikiId(), authorName, authorElements, xcontext);

        if (authorId == null && !xcontext.isMainWiki()) {
            authorId = resolveAuthorIdOnWiki(xcontext.getMainXWiki(), authorName, authorElements, xcontext);

            if (authorId != null) {
                authorId = xcontext.getMainXWiki() + ':' + authorId;
            }
        }

        return authorId != null ? authorId : authorName;
    }

    private String resolveAuthorIdOnWiki(String wiki, String authorName, String[] authorElements, XWikiContext xcontext)
    {
        Query query;
        try {
            query = this.queryManager.createQuery("from doc.object(XWiki.XWikiUsers) as user"
                + " where user.first_name like :userfirstname OR user.last_name like :userlastname", Query.XWQL);

            query.bindValue("userfirstname", '%' + authorElements[0] + '%');
            query.bindValue("userlastname", '%' + authorElements[authorElements.length - 1] + '%');

            query.setWiki(wiki);

            List<String> documentNames = query.execute();

            if (!documentNames.isEmpty()) {
                WikiReference wikiReference = new WikiReference(wiki);
                for (String documentName : documentNames) {
                    DocumentReference documentReference =
                        this.currentStringResolver.resolve(documentName, wikiReference);

                    String userDisplayName = xcontext.getWiki().getPlainUserName(documentReference, xcontext);

                    if (userDisplayName.equals(authorName)) {
                        return documentName;
                    }
                }
            }
        } catch (QueryException e) {
            this.logger.error("Failed to resolve extension author [{}]", authorName, e);
        }

        return null;
    }

    private boolean updateExtensionVersionDependencies(Extension extension, XWikiDocument document)
        throws XWikiException
    {
        boolean needSave = false;

        List<ExtensionDependency> dependencies = new ArrayList<>(extension.getDependencies());
        int dependencyIndex = 0;

        // Clean misplaced or bad existing dependencies associated to this extension version
        List<BaseObject> xobjects = document.getXObjects(XWikiRepositoryModel.EXTENSIONDEPENDENCY_CLASSREFERENCE);
        if (xobjects != null) {
            boolean deleteExistingObjects = false;

            // Clone since we are going to modify and parse it at the same time
            xobjects = new ArrayList<>(document.getXObjects(XWikiRepositoryModel.EXTENSIONDEPENDENCY_CLASSREFERENCE));

            for (int i = 0; i < xobjects.size(); ++i) {
                BaseObject dependencyObject = xobjects.get(i);

                if (dependencyObject != null) {
                    String extensionVersion = this.extensionStore.getValue(dependencyObject,
                        XWikiRepositoryModel.PROP_DEPENDENCY_EXTENSIONVERSION, (String) null);

                    if (StringUtils.isNotEmpty(extensionVersion)
                        && extension.getId().getVersion().equals(new DefaultVersion(extensionVersion))) {
                        if (deleteExistingObjects) {
                            document.removeXObject(dependencyObject);
                            needSave = true;
                        } else {
                            String xobjectId =
                                this.extensionStore.getValue(dependencyObject, XWikiRepositoryModel.PROP_DEPENDENCY_ID);
                            String xobjectConstraint = this.extensionStore.getValue(dependencyObject,
                                XWikiRepositoryModel.PROP_DEPENDENCY_CONSTRAINT);
                            List<String> xobjectExclusions = (List<String>) this.extensionStore
                                .getValue(dependencyObject, XWikiRepositoryModel.PROP_DEPENDENCY_EXCLUSIONS);
                            List<String> xobjectRepositories = (List<String>) this.extensionStore
                                .getValue(dependencyObject, XWikiRepositoryModel.PROP_DEPENDENCY_REPOSITORIES);
                            boolean xobjectOptional = this.extensionStore.getBooleanValue(dependencyObject,
                                XWikiRepositoryModel.PROP_DEPENDENCY_OPTIONAL, false);

                            if (dependencies.size() > dependencyIndex) {
                                ExtensionDependency dependency = dependencies.get(dependencyIndex);

                                DefaultExtensionDependency xobjectDependency = new DefaultExtensionDependency(xobjectId,
                                    new DefaultVersionConstraint(xobjectConstraint), xobjectOptional,
                                    dependency.getProperties());
                                xobjectDependency.setExclusions(ExtensionPatternConverter
                                    .toExtensionPatternList(xobjectExclusions, this.extensionFactory));
                                xobjectDependency.setRepositories(XWikiRepositoryModel
                                    .toRepositoryDescriptors(xobjectRepositories, this.extensionFactory));

                                if (dependency.equals(xobjectDependency)) {
                                    ++dependencyIndex;

                                    continue;
                                }
                            }

                            deleteExistingObjects = true;

                            document.removeXObject(dependencyObject);
                            needSave = true;
                        }
                    }
                }
            }
        }

        // Add missing dependencies
        if (dependencyIndex < dependencies.size()) {
            XWikiContext xcontext = this.xcontextProvider.get();
            for (; dependencyIndex < dependencies.size(); ++dependencyIndex) {
                ExtensionDependency dependency = dependencies.get(dependencyIndex);

                BaseObject dependencyObject =
                    document.newXObject(XWikiRepositoryModel.EXTENSIONDEPENDENCY_CLASSREFERENCE, xcontext);

                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_EXTENSIONVERSION,
                    extension.getId().getVersion().getValue(), xcontext);
                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_ID, dependency.getId(), xcontext);
                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_CONSTRAINT,
                    dependency.getVersionConstraint().getValue(), xcontext);
                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_EXCLUSIONS,
                    ExtensionPatternConverter.toStringList(dependency.getExclusions()), xcontext);
                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_OPTIONAL, dependency.isOptional() ? 1 : 0,
                    xcontext);
                dependencyObject.set(XWikiRepositoryModel.PROP_DEPENDENCY_REPOSITORIES,
                    XWikiRepositoryModel.toStringList(dependency.getRepositories()), xcontext);

                needSave = true;
            }
        }

        return needSave;
    }

    /**
     * This method factually resolves extension from remote source (when it's possible). Call it only when the data that
     * is going to be obtained cannot be got from extension document xobject
     * 
     * @since 9.5RC1
     */
    public Extension resolveExtensionVersion(XWikiDocument extensionDocument, String extensionVersion)
        throws ResolveException
    {
        BaseObject extensionObject = extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);
        if (extensionObject == null) {
            return null;
        }
        String extensionId =
            this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID, (String) null);

        if (extensionId == null) {
            return null;
        }

        ExtensionRepository repository = getExtensionRepository(extensionDocument);
        if (isGivenVersionOneOfExtensionVersions(repository, extensionId, extensionVersion)) {
            return repository.resolve(new ExtensionId(extensionId, extensionVersion));
        } else {
            return tryToResolveExtensionFromExtensionFeatures(repository, extensionObject, extensionVersion);
        }
    }

    public ExtensionRepository getExtensionRepository(XWikiDocument extensionDocument)
    {
        BaseObject extensionObject = extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE);
        if (extensionObject == null) {
            return null;
        }
        String extensionId =
            this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID, (String) null);

        BaseObject extensionProxyObject =
            extensionDocument.getXObject(XWikiRepositoryModel.EXTENSIONPROXY_CLASSREFERENCE);
        if (extensionProxyObject == null) {
            return null;
        }
        String repositoryId = this.extensionStore.getValue(extensionProxyObject,
            XWikiRepositoryModel.PROP_PROXY_REPOSITORYID, (String) null);

        if (extensionId == null || repositoryId == null) {
            return null;
        }

        return this.extensionRepositoryManager.getRepository(repositoryId);
    }

    /**
     * @return resolved extension version or null if extension is not resolvable
     */
    private Extension tryToResolveExtensionFromExtensionFeatures(ExtensionRepository repository,
        BaseObject extensionObject, String extensionVersion)
    {
        List<String> features =
            (List<String>) this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_FEATURES);

        return features == null ? null : features.stream().map(feature -> {
            try {
                String featureId = feature.split("/")[0];
                return repository.resolve(new ExtensionId(featureId, extensionVersion));
            } catch (ResolveException e) {
                return null;
            }
        }).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private boolean isGivenVersionOneOfExtensionVersions(ExtensionRepository repository, String extensionId,
        String extensionVersion) throws ResolveException
    {
        IterableResult<Version> versions = repository.resolveVersions(extensionId, 0, -1);
        return StreamSupport.stream(versions.spliterator(), false)
            .anyMatch(version -> version.getValue().equals(extensionVersion));
    }

    private boolean moveLegacyVersion(XWikiDocument extensionDocument, BaseObject versionObject) throws XWikiException
    {
        XWikiContext xcontext = this.xcontextProvider.get();

        // Resolve the version
        String version = versionObject.getStringValue(XWikiRepositoryModel.PROP_VERSION_VERSION);

        if (StringUtils.isNotBlank(version)) {
            // Resolve the version document
            XWikiDocument extensionVersionDocument = this.extensionStore
                .getExtensionVersionDocument(extensionDocument, new DefaultVersion(version), xcontext).clone();

            extensionVersionDocument.addXObject(versionObject.clone());

            // Save if dedicated version page
            saveDocument(extensionVersionDocument, "Migrate the extension version", xcontext);

            return true;
        }

        return false;
    }

    private boolean updateExtensionVersion(Extension extensionVersion, XWikiDocument projectVersionDocument, long index,
        XWikiContext xcontext) throws XWikiException
    {
        boolean needSave = false;

        // Update version object
        BaseObject versionObject = this.extensionStore.getExtensionVersionObject(projectVersionDocument,
            extensionVersion.getId().getVersion());
        if (versionObject == null) {
            versionObject =
                projectVersionDocument.newXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE, xcontext);

            versionObject.set(XWikiRepositoryModel.PROP_VERSION_VERSION,
                extensionVersion.getId().getVersion().getValue(), xcontext);

            needSave = true;
        }

        // Id
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_ID, extensionVersion.getId().getId());

        // Features
        needSave |= updateFeatures(XWikiRepositoryModel.PROP_VERSION_FEATURES, versionObject,
            extensionVersion.getExtensionFeatures());

        // Repositories
        List<String> repositories = XWikiRepositoryModel.toStringList(extensionVersion.getRepositories());
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_REPOSITORIES, repositories);

        // Update dependencies
        needSave |= updateExtensionVersionDependencies(extensionVersion, projectVersionDocument);

        // Download
        if (!StringUtils.isEmpty(extensionVersion.getType())) {
            String download = getDownloadURL(extensionVersion);
            needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD, download);
        }

        // Common properties
        needSave |= updateExtension(extensionVersion, versionObject, null, xcontext);

        // index
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_INDEX, index);

        return needSave;
    }

    private boolean updateProjectVersion(Extension projectVersion, XWikiDocument extensionVersionDocument, long index,
        XWikiContext xcontext) throws XWikiException
    {
        boolean needSave = false;

        // Update version object
        BaseObject versionObject =
            this.extensionStore.getProjectVersionObject(extensionVersionDocument, projectVersion.getId().getVersion());
        if (versionObject == null) {
            versionObject =
                extensionVersionDocument.newXObject(XWikiRepositoryModel.PROJECTVERSION_CLASSREFERENCE, xcontext);

            versionObject.set(XWikiRepositoryModel.PROP_VERSION_VERSION, projectVersion.getId().getVersion().getValue(),
                xcontext);

            needSave = true;
        }

        // Id
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_ID, projectVersion.getId().getId());

        // Repositories
        List<String> repositories = XWikiRepositoryModel.toStringList(projectVersion.getRepositories());
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_REPOSITORIES, repositories);

        // Common properties
        needSave |= updateProject(projectVersion, versionObject, xcontext);

        // index
        needSave |= update(versionObject, XWikiRepositoryModel.PROP_VERSION_INDEX, index);

        return needSave;
    }

    private boolean updateExtensionVersion(Extension extensionVersion, XWikiDocument extensiondocument, long index)
        throws XWikiException
    {
        boolean needSave = false;

        XWikiContext xcontext = this.xcontextProvider.get();

        // Resolve the version document
        XWikiDocument extensionVersionDocument = this.extensionStore.getExtensionVersionDocument(extensiondocument,
            extensionVersion.getId().getVersion(), xcontext);
        if (extensionVersionDocument.isNew()) {
            // New document version
            needSave = true;
        }

        // Avoid modifying the cached document
        extensionVersionDocument = extensionVersionDocument.clone();

        needSave |= updateExtensionVersion(extensionVersion, extensionVersionDocument, index, xcontext);

        if (needSave) {
            boolean versionPageEnabled = this.extensionStore.isVersionPageEnabled(extensiondocument);
            if (versionPageEnabled) {
                // Save the version
                saveDocument(extensionVersionDocument, "Update", xcontext);

                // Since the data are saved, there is no point saving the extension document
                return false;
            }
        }

        return needSave;
    }

    private void updateProjectVersion(Extension projectVersion, XWikiDocument projectDocument, long index,
        Set<String> migratedVersions) throws XWikiException
    {
        boolean needVersionSave = false;

        XWikiContext xcontext = this.xcontextProvider.get();

        // Resolve the version document
        // Avoid modifying the cached document
        XWikiDocument projectVersionDocument = this.extensionStore
            .getProjectVersionDocument(projectDocument, projectVersion.getId().getVersion(), xcontext).clone();
        if (projectVersionDocument.isNew()) {
            // New document version
            needVersionSave = true;

            // Migrate the release note if it was stored on the main project page
            BaseObject legacyVersionObject =
                projectDocument.getXObject(XWikiRepositoryModel.PROJECTVERSION_CLASSREFERENCE,
                    XWikiRepositoryModel.PROP_VERSION_VERSION, projectVersion.getId().getVersion().getValue(), false);
            if (legacyVersionObject != null) {
                String releaseNote = this.extensionStore.getValue(legacyVersionObject,
                    XWikiRepositoryModel.PROP_VERSION_NOTES, (String) null);
                if (releaseNote != null) {
                    BaseObject newVersionObject =
                        projectVersionDocument.newXObject(XWikiRepositoryModel.PROJECTVERSION_CLASSREFERENCE, xcontext);

                    newVersionObject.set(XWikiRepositoryModel.PROP_VERSION_VERSION,
                        projectVersion.getId().getVersion().getValue(), xcontext);
                    newVersionObject.set(XWikiRepositoryModel.PROP_VERSION_NOTES, releaseNote, xcontext);

                    // The legacy object is removed from the main page when it's reloaded
                    migratedVersions.add(projectVersion.getId().getVersion().getValue());
                }
            }
        }

        needVersionSave |= updateProjectVersion(projectVersion, projectVersionDocument, index, xcontext);

        if (needVersionSave) {
            // Save the version
            saveDocument(projectVersionDocument, "Update", xcontext);
        }
    }

    private void updateVersionHome(XWikiDocument document, LocalDocumentReference versionPage, XWikiContext xcontext)
        throws XWikiException
    {
        PageReference versionsReference = new PageReference("Versions", document.getPageReference());

        XWikiDocument versionsDocument = xcontext.getWiki().getDocument(versionsReference, xcontext);

        // Avoid modifying the cached document
        versionsDocument = versionsDocument.clone();

        // Bind the Versions sheet to the Versions page if not already done
        if (this.documentSheetBinder.bind(versionsDocument, versionPage)) {
            saveDocument(versionsDocument, "", xcontext);
        }
    }

    private void updateExtensionVersionHome(XWikiDocument extensionDocument, XWikiContext xcontext)
        throws XWikiException
    {
        updateVersionHome(extensionDocument, EXTENSION_VERSIONSHOME_REFERENCE, xcontext);
    }

    private void updateProjectVersionHome(XWikiDocument projectDocument, XWikiContext xcontext) throws XWikiException
    {
        updateVersionHome(projectDocument, PROJECT_VERSIONSHOME_REFERENCE, xcontext);
    }

    private String getDownloadURL(Extension extension)
    {
        ExtensionResourceReference resource = new ExtensionResourceReference(extension.getId().getId(),
            extension.getId().getVersion().getValue(), extension.getRepository().getDescriptor().getId());
        return this.resourceReferenceSerializer.serialize(resource);
    }

    protected boolean updateProperties(BaseObject object, Extension extension) throws XWikiException
    {
        Map<String, Object> map = extension.getProperties();

        // [Retro compatibility] Reinject extension components as "unknow" properties since that's what XWiki version
        // between 13.3 and 14.5 expect to find
        Collection<ExtensionComponent> components = extension.getComponents();
        if (!components.isEmpty()) {
            map = new LinkedHashMap<>(map);
            map.put(Extension.IKEYPREFIX + Extension.FIELD_COMPONENTS,
                StringUtils.join(ExtensionComponentConverter.toStringList(components), '\n'));
        }

        List<String> list = new ArrayList<>(map.size());
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            String entryString = entry.getKey() + '=' + entry.getValue();
            if (entryString.length() > getMaxStringPropertySize()) {
                // Protect against properties too big
                entryString = entryString.substring(0, getMaxStringPropertySize());
            }
            list.add(entryString);
        }

        if (ObjectUtils.notEqual(list,
            this.extensionStore.getValue(object, XWikiRepositoryModel.PROP_EXTENSION_PROPERTIES))) {
            object.set(XWikiRepositoryModel.PROP_EXTENSION_PROPERTIES, list, this.xcontextProvider.get());

            return true;
        }

        return false;
    }

    protected boolean update(BaseObject object, String fieldName, Object value) throws XWikiException
    {
        // Get current value from the object
        Object objectValue;
        if (value instanceof Collection collection) {
            // Make sure collection are lists
            if (!(collection instanceof List)) {
                value = new ArrayList<>(collection);
            }

            objectValue = this.extensionStore.getValue(object, fieldName, Collections.emptyList());
        } else {
            objectValue = this.extensionStore.getValue(object, fieldName);
        }

        // Check if the value changed
        if (ObjectUtils.notEqual(value, objectValue)) {
            object.set(fieldName, value, this.xcontextProvider.get());

            return true;
        }

        return false;
    }

    private boolean updateCollection(BaseObject extensionObject, String fieldName, Collection<String> values,
        XWikiContext xcontext) throws XWikiException
    {
        boolean needSave = update(extensionObject, fieldName, values != null ? values : Collections.emptyList());

        String fieldNameEmpty = fieldName + XWikiRepositoryModel.PROPSUFFIX_EMPTYCOLLECTION;
        if (extensionObject.getXClass(xcontext).get(fieldNameEmpty) != null) {
            update(extensionObject, fieldNameEmpty, values != null && values.isEmpty() ? 1 : 0);
        }

        return needSave;
    }
}
