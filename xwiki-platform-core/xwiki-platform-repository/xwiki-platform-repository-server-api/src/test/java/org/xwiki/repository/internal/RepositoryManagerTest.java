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
import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.extension.DefaultExtensionSupportPlans;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.result.CollectionIterableResult;
import org.xwiki.extension.version.Version;
import org.xwiki.extension.version.internal.DefaultVersion;
import org.xwiki.model.document.DocumentAuthors;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.PageReference;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.listener.reference.ResourceType;
import org.xwiki.rendering.parser.ResourceReferenceParser;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.xwiki.extension.version.Version.Type.STABLE;

/**
 * Unit tests for {@link RepositoryManager}.
 *
 * @version $Id$
 */
@ComponentTest
class RepositoryManagerTest
{
    @InjectMockComponents
    private RepositoryManager repositoryManager;

    @MockComponent
    private ExtensionStore extensionStore;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceResolver;

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    private RepositoryConfiguration configuration;

    @MockComponent
    @Named("link")
    private ResourceReferenceParser resourceReferenceParser;

    @MockComponent
    @Named("default")
    private DocumentReferenceResolver<EntityReference> referenceResolver;

    @Test
    void importExtensionChecksEditRightBeforeAnySideEffect() throws Exception
    {
        String extensionIdString = "my-ext";
        ExtensionId extensionId = new ExtensionId(extensionIdString, new DefaultVersion("1.0"));

        ExtensionRepository repository = mock(ExtensionRepository.class);
        when(repository.resolveVersions(extensionIdString, 0, -1))
            .thenReturn(new CollectionIterableResult<>(1, 0, List.of(extensionId.getVersion())));
        Extension extension = mock(Extension.class);
        when(extension.getId()).thenReturn(extensionId);
        when(repository.resolve(extensionId)).thenReturn(extension);

        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        DocumentReference extensionReference =
            new DocumentReference("xwiki", List.of("Extension", "MyExt"), "WebHome");
        when(this.extensionStore.getExistingExtensionDocumentReferenceById(extensionIdString))
            .thenReturn(extensionReference);

        doThrow(AccessDeniedException.class).when(this.authorization).checkAccess(Right.EDIT, extensionReference);

        assertThrows(AccessDeniedException.class,
            () -> this.repositoryManager.importExtension(extensionIdString, repository, STABLE));

        // The edit right must be checked on the imported document before performing any side effect on the wiki.
        verify(this.authorization).checkAccess(Right.EDIT, extensionReference);
        verify(xwiki, never()).saveDocument(any(XWikiDocument.class), anyString(), any(XWikiContext.class));
        verify(xwiki, never()).deleteDocument(any(XWikiDocument.class), any(XWikiContext.class));
    }

    @Test
    void importExtensionIgnoresLegacyVersionWithBlankVersion() throws Exception
    {
        String extensionIdString = "my-ext";
        ExtensionId extensionId = new ExtensionId(extensionIdString, new DefaultVersion("1.0"));

        ExtensionRepository repository = mock(ExtensionRepository.class);
        when(repository.resolveVersions(extensionIdString, 0, -1))
            .thenReturn(new CollectionIterableResult<>(1, 0, List.of(extensionId.getVersion())));
        Extension extension = mock(Extension.class);
        when(extension.getId()).thenReturn(extensionId);
        when(repository.resolve(extensionId)).thenReturn(extension);

        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        DocumentReference extensionReference =
            new DocumentReference("xwiki", List.of("Extension", "MyExt"), "WebHome");
        when(this.extensionStore.getExistingExtensionDocumentReferenceById(extensionIdString))
            .thenReturn(extensionReference);

        // A legacy extension page, using dedicated version pages, which still holds version objects in the main page
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        when(extensionDocument.getDocumentReference()).thenReturn(extensionReference);
        when(extensionDocument.getPageReference()).thenReturn(new PageReference("xwiki", "Extension", "MyExt"));
        when(xwiki.getDocument(extensionReference, xcontext)).thenReturn(extensionDocument);
        when(xwiki.getDocument(any(PageReference.class), eq(xcontext))).thenReturn(mock(XWikiDocument.class));
        BaseObject extensionObject = mock(BaseObject.class);
        when(this.extensionStore.getExtensionObject(extensionDocument)).thenReturn(extensionObject);
        when(this.extensionStore.isVersionPageEnabled(extensionObject)).thenReturn(true);

        BaseObject blankVersionObject = mock(BaseObject.class);
        when(blankVersionObject.getStringValue(XWikiRepositoryModel.PROP_VERSION_VERSION)).thenReturn("");
        BaseObject whitespaceVersionObject = mock(BaseObject.class);
        when(whitespaceVersionObject.getStringValue(XWikiRepositoryModel.PROP_VERSION_VERSION)).thenReturn(" ");
        BaseObject versionObject = mock(BaseObject.class);
        when(versionObject.getStringValue(XWikiRepositoryModel.PROP_VERSION_VERSION)).thenReturn("0.9");
        when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION))
            .thenReturn("0.9");
        BaseObject versionObjectClone = mock(BaseObject.class);
        when(versionObject.clone()).thenReturn(versionObjectClone);
        List<BaseObject> versionObjects = new ArrayList<>();
        versionObjects.add(blankVersionObject);
        versionObjects.add(null);
        versionObjects.add(whitespaceVersionObject);
        versionObjects.add(versionObject);
        when(extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE))
            .thenReturn(versionObjects);

        XWikiDocument versionDocument = mock(XWikiDocument.class);
        XWikiDocument versionDocumentClone = mock(XWikiDocument.class);
        when(versionDocument.clone()).thenReturn(versionDocumentClone);
        when(this.extensionStore.getExtensionVersionDocument(extensionDocument, new DefaultVersion("0.9"), xcontext))
            .thenReturn(versionDocument);

        // Interrupt the import right after the legacy versions migration, when looking for the existing version pages
        when(this.queryManager.createQuery(anyString(), anyString())).thenThrow(QueryException.class);

        assertThrows(QueryException.class,
            () -> this.repositoryManager.importExtension(extensionIdString, repository, STABLE));

        // Only the version object with an actual version is moved to a dedicated version page.
        verify(this.extensionStore, times(1)).getExtensionVersionDocument(any(XWikiDocument.class),
            any(Version.class), any(XWikiContext.class));
        verify(versionDocumentClone).addXObject(versionObjectClone);
        verify(xwiki).saveDocument(versionDocumentClone, "Migrate the extension version", xcontext);
        verify(blankVersionObject, never()).clone();
        verify(whitespaceVersionObject, never()).clone();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void validateExtensionMarksDeprecatedExtensionAsNotInstallable(boolean deprecated) throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        // An extension which is installable with Extension Manager, apart from its deprecated status
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        BaseObject extensionObject = mock(BaseObject.class);
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.resolveExtensionSupportPlans(any()))
            .thenReturn(new DefaultExtensionSupportPlans(List.of()));
        when(this.extensionStore.getExtensionId(extensionDocument)).thenReturn("my-ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID))
            .thenReturn("my-ext");
        when(this.extensionStore.isVersionPageEnabled(extensionDocument)).thenReturn(true);
        when(this.extensionStore.isVersionPageEnabled(extensionObject)).thenReturn(true);
        when(this.extensionStore.getExtensionLastVersion("my-ext")).thenReturn("1.0");
        when(this.extensionStore.getExtensionVersionsLatestFirst("my-ext")).thenReturn(List.of("1.0"));
        when(extensionDocument.getStringValue(XWikiRepositoryModel.PROP_LASTVERSION)).thenReturn("1.0");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_LASTVERSION, ""))
            .thenReturn("1.0");
        when(this.configuration.isValidType(any())).thenReturn(true);

        // The extension used to be installable
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED,
            false)).thenReturn(deprecated);

        this.repositoryManager.validateExtension(extensionDocument, true);

        if (deprecated) {
            verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION, "0", xcontext);
            verify(xwiki).saveDocument(extensionDocument, "Validated extension", true, xcontext);
        } else {
            verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION), any(),
                any());
            verify(xwiki, never()).saveDocument(any(), anyString(), anyBoolean(), any());
        }
    }

    @ParameterizedTest
    @CsvSource({
        // download reference types of the extension versions (1.0, 2.0...), manual downloads accepted, installable,
        // last version
        "url, true, true, 1.0",
        "url, false, false, 1.0",
        "attach, false, false, 1.0",
        "extension, false, true, 1.0",
        "url extension, false, true, 2.0",
        "extension url, true, true, 2.0",
        "extension url, false, true, 1.0"
    })
    void validateExtensionWithManualDownloads(String downloadTypes, boolean manualDownloadAllowed, boolean valid,
        String lastVersion) throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        // An extension whose versions are stored on its own page
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        when(extensionDocument.getDocumentReference()).thenReturn(new DocumentReference("wiki", "Extension", "Ext"));
        DocumentReference versionClassReference = new DocumentReference("wiki", "ExtensionCode", "VersionClass");
        when(this.referenceResolver.resolve(eq(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE), any()))
            .thenReturn(versionClassReference);
        BaseObject extensionObject = mockExtension(extensionDocument, manualDownloadAllowed);

        List<BaseObject> versionObjects = new ArrayList<>();
        String[] types = downloadTypes.split(" ");
        for (int i = 0; i < types.length; i++) {
            String version = (i + 1) + ".0";
            String download = "download-" + version;
            BaseObject versionObject = mock(BaseObject.class);
            versionObjects.add(versionObject);
            when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
                XWikiRepositoryModel.PROP_VERSION_VERSION, version, false)).thenReturn(versionObject);
            when(this.extensionStore.getExtensionVersionDocument(extensionDocument, version, xcontext))
                .thenReturn(extensionDocument);
            when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION))
                .thenReturn(version);
            when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD))
                .thenReturn(download);
            when(this.resourceReferenceParser.parse(download))
                .thenReturn(new ResourceReference(download, new ResourceType(types[i])));
        }
        when(extensionDocument.getXObjects(versionClassReference)).thenReturn(versionObjects);
        when(extensionDocument.getXObjects(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE))
            .thenReturn(versionObjects);

        this.repositoryManager.validateExtension(extensionDocument, true);

        verify(extensionObject).set(XWikiRepositoryModel.PROP_LASTVERSION, lastVersion, xcontext);
        if (valid) {
            verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION), any(),
                any());
        } else {
            verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION, "0", xcontext);
        }
    }

    @ParameterizedTest
    @CsvSource({
        // manual downloads accepted, last version, saved
        "true, 2.0, false",
        "false, 1.0, true"
    })
    void validateExtensionWithVersionPagesAndNewerManualVersion(boolean manualDownloadAllowed, String lastVersion,
        boolean saved) throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        // An extension whose versions are stored on their own pages: 1.0 imported, then 2.0 published by hand
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        BaseObject extensionObject = mockExtension(extensionDocument, manualDownloadAllowed);
        when(this.extensionStore.isVersionPageEnabled(extensionDocument)).thenReturn(true);
        when(this.extensionStore.isVersionPageEnabled(extensionObject)).thenReturn(true);
        when(this.extensionStore.getExtensionLastVersion("my-ext")).thenReturn("2.0");
        when(this.extensionStore.getExtensionVersionsLatestFirst("my-ext")).thenReturn(List.of("2.0", "1.0"));
        mockVersionPage(extensionDocument, "1.0", "extension", xcontext);
        mockVersionPage(extensionDocument, "2.0", "url", xcontext);
        // The last version stored while the repository accepted manual downloads
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_LASTVERSION, ""))
            .thenReturn("2.0");
        // The last version as the validation stores it before checking the extension
        when(extensionDocument.getStringValue(XWikiRepositoryModel.PROP_LASTVERSION)).thenReturn(lastVersion);

        this.repositoryManager.validateExtension(extensionDocument, true);

        // Still installable
        verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION), any(), any());
        // The last version is saved only when it changes, even though the extension stays installable
        if (saved) {
            verify(extensionObject).set(XWikiRepositoryModel.PROP_LASTVERSION, lastVersion, xcontext);
            verify(xwiki).saveDocument(extensionDocument, "Validated extension", true, xcontext);
        } else {
            verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_LASTVERSION), any(), any());
            verify(xwiki, never()).saveDocument(any(), anyString(), anyBoolean(), any());
        }
    }

    @Test
    void validateExtensionWithoutVersionIsNotSavedAgain() throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        // An extension without any version page, already validated: no last version and not installable
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        BaseObject extensionObject = mockExtension(extensionDocument, true);
        when(this.extensionStore.isVersionPageEnabled(extensionDocument)).thenReturn(true);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(false);
        // An empty stored value is returned as the passed default
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_LASTVERSION, ""))
            .thenReturn("");

        this.repositoryManager.validateExtension(extensionDocument, true);

        verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_LASTVERSION), any(), any());
        verify(xwiki, never()).saveDocument(any(), anyString(), anyBoolean(), any());
    }

    @ParameterizedTest
    @CsvSource({
        // download reference type (empty when none), name of the file attached to the extension page,
        // manual downloads accepted, download allowed, manual download
        "url, , true, true, true",
        "url, , false, false, true",
        "extension, , false, true, false",
        ", org.example:ext-1.0.xar, true, true, true",
        ", org.example:ext-1.0.xar, false, false, true",
        // An attachment named without the groupId prefix is also a manual download
        ", ext-1.0.xar, false, false, true",
        ", , false, true, false"
    })
    void isDownloadAllowed(String downloadType, String attachmentName, boolean manualDownloadAllowed,
        boolean downloadAllowed, boolean manualDownload) throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(this.configuration.isManualDownloadAllowed()).thenReturn(manualDownloadAllowed);

        // An extension of type xar with the identifier org.example:ext, whose versions are stored on its own page
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        BaseObject extensionObject = mock(BaseObject.class);
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID))
            .thenReturn("org.example:ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE))
            .thenReturn("xar");
        BaseObject versionObject = mock(BaseObject.class);
        when(this.extensionStore.getExtensionVersionDocument(extensionDocument, "1.0", xcontext))
            .thenReturn(extensionDocument);
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
            XWikiRepositoryModel.PROP_VERSION_VERSION, "1.0", false)).thenReturn(versionObject);

        String download = downloadType != null ? "download-1.0" : "";
        if (downloadType != null) {
            when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD))
                .thenReturn(download);
            when(this.resourceReferenceParser.parse(download))
                .thenReturn(new ResourceReference(download, new ResourceType(downloadType)));
        }
        if (attachmentName != null) {
            XWikiAttachment attachment = mock(XWikiAttachment.class);
            when(attachment.getReference()).thenReturn(
                new AttachmentReference(attachmentName, new DocumentReference("wiki", "Extension", "Ext")));
            when(extensionDocument.getAttachment(attachmentName)).thenReturn(attachment);
        }

        assertEquals(downloadAllowed, this.repositoryManager.isDownloadAllowed(extensionDocument, "1.0"));
        // The same decision from the download value of the version metadata
        assertEquals(manualDownload, this.repositoryManager.isManualDownload(extensionDocument, "1.0", download));
    }

    /**
     * Mock an installable extension of type xar with the identifier {@code my-ext}.
     */
    private BaseObject mockExtension(XWikiDocument extensionDocument, boolean manualDownloadAllowed) throws Exception
    {
        BaseObject extensionObject = mock(BaseObject.class);
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.resolveExtensionSupportPlans(any()))
            .thenReturn(new DefaultExtensionSupportPlans(List.of()));
        when(this.extensionStore.getExtensionId(extensionDocument)).thenReturn("my-ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID))
            .thenReturn("my-ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE))
            .thenReturn("xar");
        when(this.configuration.isValidType(any())).thenReturn(true);
        when(this.configuration.isManualDownloadAllowed()).thenReturn(manualDownloadAllowed);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);

        return extensionObject;
    }

    private void mockVersionPage(XWikiDocument extensionDocument, String version, String downloadType,
        XWikiContext xcontext) throws Exception
    {
        XWikiDocument versionDocument = mock(XWikiDocument.class);
        BaseObject versionObject = mock(BaseObject.class);
        when(this.extensionStore.getExtensionVersionDocument(extensionDocument, version, xcontext))
            .thenReturn(versionDocument);
        when(versionDocument.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
            XWikiRepositoryModel.PROP_VERSION_VERSION, version, false)).thenReturn(versionObject);
        String download = "download-" + version;
        when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD))
            .thenReturn(download);
        when(this.resourceReferenceParser.parse(download))
            .thenReturn(new ResourceReference(download, new ResourceType(downloadType)));
    }

    @ParameterizedTest
    @CsvSource({
        // download reference type of the last version, manual downloads accepted, installable
        "url, true, true",
        "url, false, false",
        "extension, false, true"
    })
    void validateExtensionWithVersionPagesAndManualDownloads(String downloadType, boolean manualDownloadAllowed,
        boolean valid) throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        // An extension whose last version is stored on its own version page
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        BaseObject extensionObject = mock(BaseObject.class);
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.resolveExtensionSupportPlans(any()))
            .thenReturn(new DefaultExtensionSupportPlans(List.of()));
        when(this.extensionStore.getExtensionId(extensionDocument)).thenReturn("my-ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_ID))
            .thenReturn("my-ext");
        when(this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE))
            .thenReturn("xar");
        when(this.extensionStore.isVersionPageEnabled(extensionDocument)).thenReturn(true);
        when(this.extensionStore.isVersionPageEnabled(extensionObject)).thenReturn(true);
        when(this.extensionStore.getExtensionLastVersion("my-ext")).thenReturn("1.0");
        when(this.extensionStore.getExtensionVersionsLatestFirst("my-ext")).thenReturn(List.of("1.0"));
        when(extensionDocument.getStringValue(XWikiRepositoryModel.PROP_LASTVERSION)).thenReturn("1.0");
        XWikiDocument versionDocument = mock(XWikiDocument.class);
        BaseObject versionObject = mock(BaseObject.class);
        when(this.extensionStore.getExtensionVersionDocument(extensionDocument, "1.0", xcontext))
            .thenReturn(versionDocument);
        when(versionDocument.getXObject(XWikiRepositoryModel.EXTENSIONVERSION_CLASSREFERENCE,
            XWikiRepositoryModel.PROP_VERSION_VERSION, "1.0", false)).thenReturn(versionObject);
        when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_DOWNLOAD))
            .thenReturn("download");
        when(this.resourceReferenceParser.parse("download"))
            .thenReturn(new ResourceReference("download", new ResourceType(downloadType)));
        when(this.configuration.isValidType(any())).thenReturn(true);
        when(this.configuration.isManualDownloadAllowed()).thenReturn(manualDownloadAllowed);

        // The extension used to be installable
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);

        this.repositoryManager.validateExtension(extensionDocument, true);

        if (valid) {
            verify(extensionObject, never()).set(eq(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION), any(),
                any());
        } else {
            verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION, "0", xcontext);
        }
    }

    @Test
    void validateExtensionDeprecatesExtensionOfDeprecatedProject() throws Exception
    {
        XWikiContext xcontext = mock();
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        DocumentReference extensionReference =
            new DocumentReference("wiki", List.of("Extension", "MyProject", "MyExt"), "WebHome");
        XWikiDocument extensionDocument = mock();
        when(extensionDocument.getDocumentReference()).thenReturn(extensionReference);
        BaseObject extensionObject = mock();
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.resolveExtensionSupportPlans(any()))
            .thenReturn(new DefaultExtensionSupportPlans(List.of()));
        when(this.extensionStore.isVersionPageEnabled(extensionDocument)).thenReturn(true);
        when(this.extensionStore.getExtensionId(extensionDocument)).thenReturn("my-ext");
        when(this.extensionStore.getExtensionLastVersion("my-ext")).thenReturn("1.0");
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);
        when(this.extensionStore.isInDeprecatedProject(extensionDocument)).thenReturn(true);

        this.repositoryManager.validateExtension(extensionDocument, false);

        verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, "1", xcontext);
        verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION, "0", xcontext);
    }

    @ParameterizedTest
    @CsvSource({
        // project deprecated before, project deprecated now, extension already deprecated, expected new value
        "false, true, false, 1",
        "false, true, true, ",
        "true, false, true, 0",
        "true, false, false, ",
        "true, true, false, ",
        "false, false, true, "
    })
    void updateDeprecatedExtensions(boolean before, boolean now, boolean extensionDeprecated, String expected)
        throws Exception
    {
        XWikiContext xcontext = mock();
        XWiki xwiki = mock();
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);

        DocumentReference projectReference =
            new DocumentReference("wiki", List.of("Extension", "MyProject"), "WebHome");
        XWikiDocument projectDocument = mock();
        XWikiDocument originalDocument = mock();
        when(projectDocument.getDocumentReference()).thenReturn(projectReference);
        when(projectDocument.getOriginalDocument()).thenReturn(originalDocument);
        when(this.extensionStore.isProject(projectDocument)).thenReturn(true);
        when(this.extensionStore.isDeprecatedProject(projectDocument)).thenReturn(now);
        when(this.extensionStore.isDeprecatedProject(originalDocument)).thenReturn(before);

        DocumentReference extensionReference =
            new DocumentReference("wiki", List.of("Extension", "MyProject", "MyExt"), "WebHome");
        when(this.extensionStore.getProjectExtensionReferences(projectReference))
            .thenReturn(List.of(extensionReference));
        XWikiDocument cachedDocument = mock();
        XWikiDocument extensionDocument = mock();
        when(cachedDocument.clone()).thenReturn(extensionDocument);
        when(xwiki.getDocument(extensionReference, xcontext)).thenReturn(cachedDocument);
        BaseObject extensionObject = mock();
        when(this.extensionStore.getExtensionObject(extensionDocument)).thenReturn(extensionObject);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED,
            false)).thenReturn(extensionDeprecated);
        UserReference currentUser = mock();
        when(this.currentUserReferenceResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(currentUser);
        DocumentAuthors extensionAuthors = mock();
        when(extensionDocument.getAuthors()).thenReturn(extensionAuthors);

        this.repositoryManager.updateDeprecatedExtensions(projectDocument);

        if (expected != null) {
            verify(extensionObject).set(XWikiRepositoryModel.PROP_EXTENSION_DEPRECATED, expected, xcontext);
            verify(extensionAuthors).setOriginalMetadataAuthor(currentUser);
            // The rights of the extension page must not change
            verify(extensionAuthors, never()).setEffectiveMetadataAuthor(any());
            verify(xwiki).saveDocument(extensionDocument,
                "Updated the deprecated status to match the project", true, xcontext);
        } else {
            verify(extensionObject, never()).set(any(), any(), any());
            verify(xwiki, never()).saveDocument(any(), anyString(), anyBoolean(), any());
        }
    }
}
