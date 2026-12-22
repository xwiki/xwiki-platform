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

import javax.ws.rs.WebApplicationException;

import jakarta.inject.Provider;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.ratings.RatingsException;
import org.xwiki.ratings.RatingsManagerFactory;
import org.xwiki.repository.internal.ExtensionStore;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ExtensionVersionRESTResource}.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(ExtensionFactory.class)
class ExtensionVersionRESTResourceTest
{
    private static final String EXTENSION_ID = "org.example:extension";

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private ExtensionStore extensionStore;

    @MockComponent
    private RepositoryManager repositoryManager;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private RatingsManagerFactory ratingsManagerFactory;

    @InjectMockComponents
    private ExtensionVersionRESTResource resource;

    @BeforeComponent
    void beforeComponent()
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void getExtensionVersion(boolean downloadAllowed) throws Exception
    {
        XWikiDocument extensionDocument = mock(XWikiDocument.class);
        DocumentReference extensionReference = new DocumentReference("wiki", "Extension", "WebHome");
        when(extensionDocument.getDocumentReference()).thenReturn(extensionReference);
        BaseObject extensionObject = new BaseObject();
        when(extensionDocument.getXObject(XWikiRepositoryModel.EXTENSION_CLASSREFERENCE)).thenReturn(extensionObject);
        when(this.extensionStore.getBooleanValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_VALIDEXTENSION,
            false)).thenReturn(true);
        when(this.extensionStore.getExistingExtensionDocumentById(EXTENSION_ID)).thenReturn(extensionDocument);
        when(this.authorization.hasAccess(Right.VIEW, extensionReference)).thenReturn(true);
        BaseObject versionObject = new BaseObject();
        when(this.repositoryManager.getExtensionVersionObject(eq(extensionDocument), eq("1.0"), any()))
            .thenReturn(versionObject);
        when(this.extensionStore.getValue(versionObject, XWikiRepositoryModel.PROP_VERSION_VERSION)).thenReturn("1.0");
        XWikiDocument versionDocument = mock(XWikiDocument.class);
        when(this.extensionStore.getExtensionVersionDocument(eq(extensionDocument), eq("1.0"), any()))
            .thenReturn(versionDocument);
        // The rating is irrelevant here: an unavailable ratings manager falls back to an empty rating.
        when(this.ratingsManagerFactory.getRatingsManager(RatingsManagerFactory.DEFAULT_APP_HINT))
            .thenThrow(new RatingsException("Ratings are unavailable"));
        // A version published by hand isn't allowed when the repository doesn't accept such downloads
        when(this.repositoryManager.isDownloadAllowed(extensionDocument, "1.0")).thenReturn(downloadAllowed);

        if (downloadAllowed) {
            assertEquals("1.0", this.resource.getExtensionVersion(EXTENSION_ID, "1.0").getVersion());
        } else {
            WebApplicationException exception = assertThrows(WebApplicationException.class,
                () -> this.resource.getExtensionVersion(EXTENSION_ID, "1.0"));

            assertEquals(404, exception.getResponse().getStatus());
        }
    }
}
