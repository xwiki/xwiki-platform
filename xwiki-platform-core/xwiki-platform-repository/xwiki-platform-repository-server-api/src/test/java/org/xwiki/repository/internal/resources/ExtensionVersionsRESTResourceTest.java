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
package org.xwiki.repository.internal.resources;

import java.util.List;

import jakarta.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.result.CollectionIterableResult;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersionSummary;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersions;
import org.xwiki.extension.version.Version;
import org.xwiki.extension.version.internal.DefaultVersion;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryManager;
import org.xwiki.repository.internal.ExtensionStore;
import org.xwiki.repository.internal.RepositoryConfiguration;
import org.xwiki.repository.internal.RepositoryManager;
import org.xwiki.repository.internal.XWikiRepositoryModel;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ExtensionVersionsRESTResource}.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(ExtensionFactory.class)
class ExtensionVersionsRESTResourceTest
{
    private static final String EXTENSION_ID = "org.example:extension";

    private static final String MANUAL_DOWNLOAD = "https://example.org/extension-2.0.xar";

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    private ExtensionStore extensionStore;

    @MockComponent
    private RepositoryManager repositoryManager;

    @MockComponent
    private RepositoryConfiguration repositoryConfiguration;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @InjectMockComponents
    private ExtensionVersionsRESTResource resource;

    private XWikiDocument extensionDocument;

    @BeforeComponent
    void beforeComponent()
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
    }

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.extensionDocument = mock(XWikiDocument.class);
        DocumentReference extensionReference = new DocumentReference("wiki", "Extension", "WebHome");
        when(this.extensionDocument.getDocumentReference()).thenReturn(extensionReference);
        when(this.extensionStore.getExistingExtensionDocumentById(EXTENSION_ID)).thenReturn(this.extensionDocument);
        BaseObject extensionObject = new BaseObject();
        when(this.extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE))
            .thenReturn(extensionObject);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);
        when(this.authorization.hasAccess(Right.VIEW, extensionReference)).thenReturn(true);

        // The downloads stored in the version metadata: 2.0 was published by hand
        Query downloadsQuery = mock(Query.class);
        when(this.queryManager.createQuery(startsWith("select extensionVersion.version, extensionVersion.download"),
            eq(Query.XWQL))).thenReturn(downloadsQuery);
        when(downloadsQuery.<Object[]>execute()).thenReturn(List.of(
            new Object[] { "1.0", "extension:org.example:extension/1.0" },
            new Object[] { "2.0", MANUAL_DOWNLOAD },
            new Object[] { "3.0", "extension:org.example:extension/3.0" }));
        when(this.repositoryManager.isManualDownload(this.extensionDocument, "2.0", MANUAL_DOWNLOAD)).thenReturn(true);
    }

    private void mockVersionPages() throws Exception
    {
        when(this.extensionStore.isVersionPageEnabled(this.extensionDocument)).thenReturn(true);
        Query query = mock(Query.class);
        when(this.queryManager.createQuery(startsWith("select doc.name"), eq(Query.XWQL))).thenReturn(query);
        when(query.bindValue("extensionId", EXTENSION_ID)).thenReturn(query);
        when(query.<Object[]>execute()).thenReturn(List.of(version("1.0", 0), version("2.0", 1), version("3.0", 2)));
    }

    @ParameterizedTest
    @CsvSource({
        // offset, number, listed versions
        "0, -1, 1.0 3.0",
        "0, 1, 1.0",
        "1, 1, 3.0"
    })
    void getExtensionVersionsWhenManualDownloadsAreRefused(int offset, int number, String listedVersions)
        throws Exception
    {
        mockVersionPages();

        ExtensionVersions versions = this.resource.getExtensionVersions(EXTENSION_ID, offset, number, null);

        assertEquals(List.of(listedVersions.split(" ")), getVersions(versions));
        assertEquals(2, versions.getTotalHits());
    }

    @Test
    void getExtensionVersionsWhenManualDownloadsAreAccepted() throws Exception
    {
        when(this.repositoryConfiguration.isManualDownloadAllowed()).thenReturn(true);
        mockVersionPages();

        ExtensionVersions versions = this.resource.getExtensionVersions(EXTENSION_ID, 0, -1, null);

        assertEquals(List.of("1.0", "2.0", "3.0"), getVersions(versions));
    }

    @Test
    void getExtensionVersionsWhenVersionsAreProxied() throws Exception
    {
        // The versions come from another repository, and only 2.0 has metadata in this repository
        when(this.extensionStore.isVersionProxyingEnabled(this.extensionDocument)).thenReturn(true);
        ExtensionRepository repository = mock(ExtensionRepository.class);
        when(this.repositoryManager.getExtensionRepository(this.extensionDocument)).thenReturn(repository);
        when(repository.resolveVersions(EXTENSION_ID, 0, -1)).thenReturn(new CollectionIterableResult<Version>(2, 0,
            List.of(new DefaultVersion("1.0"), new DefaultVersion("2.0"), new DefaultVersion("4.0"))));

        ExtensionVersions versions = this.resource.getExtensionVersions(EXTENSION_ID, 0, -1, null);

        assertEquals(List.of("1.0", "4.0"), getVersions(versions));
    }

    private List<String> getVersions(ExtensionVersions versions)
    {
        return versions.getExtensionVersionSummaries().stream().map(ExtensionVersionSummary::getVersion).toList();
    }

    private Object[] version(String version, int index)
    {
        return new Object[] { "WebHome", "Extension.Versions." + version, EXTENSION_ID, "Extension", "xar", version,
            index };
    }
}
