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

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.List;

import javax.ws.rs.WebApplicationException;

import jakarta.inject.Named;
import jakarta.inject.Provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionFile;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.repository.DefaultExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepositoryFactory;
import org.xwiki.extension.repository.ExtensionRepositoryManager;
import org.xwiki.ratings.RatingsManagerFactory;
import org.xwiki.repository.internal.ExtensionStore;
import org.xwiki.repository.internal.RepositoryConfiguration;
import org.xwiki.repository.internal.RepositoryManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ExtensionVersionFileRESTResource}.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(ExtensionFactory.class)
class ExtensionVersionFileRESTResourceTest
{
    private static final ExtensionId EXTENSION_ID = new ExtensionId("org.example:extension", "1.0");

    private static final String TYPE = "maven";

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private ExtensionStore extensionStore;

    @MockComponent
    private RepositoryManager repositoryManager;

    @MockComponent
    private RatingsManagerFactory ratingsManagerFactory;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private ExtensionRepositoryManager extensionRepositoryManager;

    @MockComponent
    private RepositoryConfiguration repositoryConfiguration;

    @MockComponent
    @Named("context")
    private ComponentManager componentManager;

    @InjectMockComponents
    private ExtensionVersionFileRESTResource resource;

    private final ExtensionRepositoryFactory repositoryFactory = mock();

    @BeforeComponent
    void beforeComponent()
    {
        XWikiContext xcontext = mock();
        when(this.xcontextProvider.get()).thenReturn(xcontext);
    }

    private void registerRepository(String uri) throws Exception
    {
        ExtensionRepository registeredRepository = mock();
        when(registeredRepository.getDescriptor())
            .thenReturn(new DefaultExtensionRepositoryDescriptor("registered", TYPE, new URI(uri)));
        when(this.extensionRepositoryManager.getRepositories()).thenReturn(List.of(registeredRepository));

        ExtensionFile file = mock();
        when(file.openStream()).thenReturn(new ByteArrayInputStream(new byte[0]));
        Extension extension = mock();
        when(extension.getId()).thenReturn(EXTENSION_ID);
        when(extension.getFile()).thenReturn(file);
        ExtensionRepository repository = mock();
        when(repository.resolve(EXTENSION_ID)).thenReturn(extension);
        when(this.repositoryFactory.createRepository(any(ExtensionRepositoryDescriptor.class))).thenReturn(repository);
        when(this.componentManager.getInstance(ExtensionRepositoryFactory.class, TYPE))
            .thenReturn(this.repositoryFactory);
        when(this.extensionStore.getExistingExtensionDocumentById(EXTENSION_ID.getId()))
            .thenThrow(new WebApplicationException(404));
    }

    private int download(String uri) throws Exception
    {
        return this.resource
            .downloadExtension(EXTENSION_ID.getId(), EXTENSION_ID.getVersion().getValue(), null, TYPE, uri)
            .getStatus();
    }

    private void verifyRepository(String uri) throws Exception
    {
        ExtensionRepositoryDescriptor descriptor =
            new DefaultExtensionRepositoryDescriptor("tmp", TYPE, new URI(uri));
        verify(this.repositoryFactory).createRepository(descriptor);
    }

    @ParameterizedTest
    @CsvSource({
        "https://host, https://host",
        "https://host, https://host/",
        "https://host, https://host/path",
        "https://host/, https://host",
        "https://host/path, https://host/path",
        "https://host/path, https://host/path/",
        "https://host/path, https://HOST/path/sub/file.jar",
        "https://host/path/, https://host/path",
        "https://host/path/, https://host/path/sub..name",
        "https://host:8443/path, https://host:8443/path/sub",
        "file:///path, file:///path/sub",
        "custom:path, custom:path"
    })
    void downloadExtensionFromRegisteredRepository(String registeredURI, String uri) throws Exception
    {
        registerRepository(registeredURI);

        assertEquals(200, download(uri));

        verifyRepository(uri);
    }

    @ParameterizedTest
    @CsvSource({
        "https://host, https://other",
        "https://host, http://host",
        "https://host, https://host.other",
        "https://host, https://host.other/path",
        "https://host, https://host@other/path",
        "https://host, https://host:8443/path",
        "https://host:84, https://host:8443/path",
        "https://host/path, https://host",
        "https://host/path, https://host/pathother",
        "https://host/path, https://host/path/../other",
        "https://host/path, https://host/path/%2e%2e/other",
        "https://host/path, https://host/path/..%5Cother",
        "https://host/path, https://host/path/..;/other",
        "https://host/path, https://host.other/path",
        "custom:path, custom:path/other",
        "https://host, https://host/invalid path"
    })
    void downloadExtensionFromNotRegisteredRepository(String registeredURI, String uri) throws Exception
    {
        registerRepository(registeredURI);

        assertThrows(WebApplicationException.class, () -> download(uri));

        verify(this.repositoryFactory, never()).createRepository(any(ExtensionRepositoryDescriptor.class));
    }

    @Test
    void downloadExtensionFromNotRegisteredRepositoryWhenAllowed() throws Exception
    {
        registerRepository("https://host");
        when(this.repositoryConfiguration.isAllowedCustomRepository()).thenReturn(true);

        assertEquals(200, download("https://other/path"));

        verifyRepository("https://other/path");
    }
}
