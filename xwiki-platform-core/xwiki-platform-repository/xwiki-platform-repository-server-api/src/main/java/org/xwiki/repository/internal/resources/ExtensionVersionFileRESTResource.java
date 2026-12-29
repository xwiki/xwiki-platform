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

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;

import javax.inject.Inject;
import javax.inject.Named;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.QueryParam;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.ResponseBuilder;
import javax.ws.rs.core.Response.Status;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.impl.conn.ProxySelectorRoutePlanner;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.CoreProtocolPNames;
import org.xwiki.component.annotation.Component;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionFile;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.ResolveException;
import org.xwiki.extension.repository.DefaultExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepositoryFactory;
import org.xwiki.extension.repository.ExtensionRepositoryManager;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.AttachmentReferenceResolver;
import org.xwiki.query.QueryException;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.listener.reference.ResourceType;
import org.xwiki.repository.Resources;
import org.xwiki.repository.internal.RepositoryConfiguration;
import org.xwiki.repository.internal.XWikiRepositoryModel;
import org.xwiki.repository.internal.reference.ExtensionResourceReference;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

/**
 * @version $Id$
 * @since 3.2M3
 */
@Component
@Named("org.xwiki.repository.internal.resources.ExtensionVersionFileRESTResource")
@Path(Resources.EXTENSION_VERSION_FILE)
public class ExtensionVersionFileRESTResource extends AbstractExtensionRESTResource
{
    private static final String PATH_SEPARATOR = "/";

    @Inject
    private AttachmentReferenceResolver<String> attachmentResolver;

    @Inject
    private ExtensionRepositoryManager extensionRepositoryManager;

    @Inject
    private RepositoryConfiguration repositoryConfiguration;

    @GET
    public Response downloadExtension(@PathParam(Resources.PPARAM_EXTENSIONID) String extensionId,
        @PathParam(Resources.PPARAM_EXTENSIONVERSION) String extensionVersion,
        @QueryParam(ExtensionResourceReference.PARAM_REPOSITORYID) String repositoryId,
        @QueryParam(ExtensionResourceReference.PARAM_REPOSITORYTYPE) String repositoryType,
        @QueryParam(ExtensionResourceReference.PARAM_REPOSITORYURI) String repositoryURI)
        throws XWikiException, QueryException, URISyntaxException, IOException, ResolveException
    {
        ResponseBuilder response;

        if (repositoryId != null) {
            response =
                downloadRemoteExtension(new ExtensionResourceReference(extensionId, extensionVersion, repositoryId));
        } else if (repositoryType != null && repositoryURI != null && isAllowedRepository(repositoryURI)) {
            response = downloadRemoteExtension(
                new ExtensionResourceReference(extensionId, extensionVersion, repositoryType, new URI(repositoryURI)));
        } else {
            response = downloadLocalExtension(extensionId, extensionVersion);
        }

        return response.build();
    }

    private boolean isAllowedRepository(URI repositoryURI) throws XWikiException
    {
        return isAllowedRepository(repositoryURI != null ? repositoryURI.toString() : null);
    }

    private boolean isAllowedRepository(String repositoryURI) throws XWikiException
    {
        // No much point checking anything if the configuration allows any custom repository, so let's just return true
        // in that case.
        // Null or empty repositoryURI is also safe, dealing with that use case is not that method's role
        if (this.repositoryConfiguration.isAllowedCustomRepository() || repositoryURI == null
            || repositoryURI.isEmpty()) {
            return true;
        }

        URI uri;
        try {
            uri = new URI(repositoryURI);
        } catch (URISyntaxException e) {
            getLogger().debug("Invalid repository URI [{}]", repositoryURI, e);

            return false;
        }

        // Check if the URI matches one of the registered repositories
        for (ExtensionRepository repository : this.extensionRepositoryManager.getRepositories()) {
            ExtensionRepositoryDescriptor descriptor = repository.getDescriptor();
            if (descriptor != null && descriptor.getURI() != null
                && isInRepository(uri, descriptor.getURI())) {
                return true;
            }
        }

        // False if no standard repository matches the URI
        return false;
    }

    /**
     * @param uri the URI to check
     * @param repositoryURI the URI of a registered repository
     * @return true if the URI is the one of the repository, or the one of a resource located in that repository
     */
    private boolean isInRepository(URI uri, URI repositoryURI)
    {
        if (!Strings.CI.equals(uri.getScheme(), repositoryURI.getScheme())
            || !Strings.CI.equals(uri.getRawAuthority(), repositoryURI.getRawAuthority())) {
            return false;
        }

        String path = uri.getPath();
        String repositoryPath = repositoryURI.getPath();
        if (path == null || repositoryPath == null) {
            // Opaque URIs don't have any path
            return uri.equals(repositoryURI);
        }

        // Only support resolved paths
        if (ArrayUtils.contains(StringUtils.split(path, "/\\;"), "..")) {
            return false;
        }

        String repositoryRoot = Strings.CS.removeEnd(repositoryPath, PATH_SEPARATOR);

        return path.equals(repositoryRoot) || path.startsWith(repositoryRoot + PATH_SEPARATOR);
    }

    private ResponseBuilder downloadLocalExtension(String extensionId, String extensionVersion)
        throws ResolveException, IOException, QueryException, XWikiException
    {
        XWikiDocument extensionDocument = getExistingExtensionDocumentById(extensionId);

        checkRights(extensionDocument);

        ResourceReference resourceReference =
            this.repositoryManager.getDownloadReference(extensionDocument, extensionVersion);

        ResponseBuilder response = null;

        if (ResourceType.ATTACHMENT.equals(resourceReference.getType())) {
            // It's an attachment
            AttachmentReference attachmentReference = this.attachmentResolver.resolve(resourceReference.getReference(),
                extensionDocument.getDocumentReference());

            XWikiContext xcontext = getXWikiContext();

            XWikiDocument document =
                xcontext.getWiki().getDocument(attachmentReference.getDocumentReference(), xcontext);

            checkRights(document);

            XWikiAttachment xwikiAttachment = document.getAttachment(attachmentReference.getName());

            response = getAttachmentResponse(xwikiAttachment);
        } else if (ResourceType.URL.equals(resourceReference.getType())) {
            // It's a custom URL

            // Protect against downloading from a custom repository if the configuration does not allow it
            if (!isAllowedRepository(resourceReference.getReference())) {
                getLogger().warn(
                    "Download from a custom repository is not allowed, extension [{}] will not be downloaded from [{}]",
                    extensionId, resourceReference.getReference());

                throw new WebApplicationException(Status.NOT_FOUND);
            }

            URL url = new URL(resourceReference.getReference());

            DefaultHttpClient httpClient = new DefaultHttpClient();

            httpClient.getParams().setParameter(CoreProtocolPNames.USER_AGENT, "XWikiExtensionRepository");
            httpClient.getParams().setIntParameter(CoreConnectionPNames.SO_TIMEOUT, 60000);
            httpClient.getParams().setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT, 10000);

            ProxySelectorRoutePlanner routePlanner = new ProxySelectorRoutePlanner(
                httpClient.getConnectionManager().getSchemeRegistry(), ProxySelector.getDefault());
            httpClient.setRoutePlanner(routePlanner);

            HttpGet getMethod = new HttpGet(url.toString());

            HttpResponse subResponse;
            try {
                subResponse = httpClient.execute(getMethod);
            } catch (Exception e) {
                throw new IOException("Failed to request [" + getMethod.getURI() + "]", e);
            }

            response = Response.status(subResponse.getStatusLine().getStatusCode());

            HttpEntity entity = subResponse.getEntity();

            MediaType type = entity.getContentType() != null ? MediaType.valueOf(entity.getContentType().getValue())
                : MediaType.APPLICATION_OCTET_STREAM_TYPE;
            response.type(type);

            BaseObject extensionObject = getExtensionObject(extensionDocument);
            String extensionType =
                this.extensionStore.getValue(extensionObject, XWikiRepositoryModel.PROP_EXTENSION_TYPE);
            response.entity(entity.getContent());
            response.header("Content-Disposition",
                "attachment; filename=\"" + extensionId + '-' + extensionVersion + '.' + extensionType + "\"");
        } else if (ExtensionResourceReference.TYPE.equals(resourceReference.getType())) {
            ExtensionResourceReference extensionResource;
            if (resourceReference instanceof ExtensionResourceReference) {
                extensionResource = (ExtensionResourceReference) resourceReference;
            } else {
                extensionResource = new ExtensionResourceReference(resourceReference.getReference());
            }

            response = downloadRemoteExtension(extensionResource);
        } else {
            throw new WebApplicationException(Status.NOT_FOUND);
        }

        return response;
    }

    private ResponseBuilder downloadRemoteExtension(ExtensionResourceReference extensionResource)
        throws ResolveException, IOException, XWikiException
    {
        ExtensionRepository repository = null;
        if (extensionResource.getRepositoryId() != null) {
            repository = this.extensionRepositoryManager.getRepository(extensionResource.getRepositoryId());
        }

        if (repository == null && extensionResource.getRepositoryType() != null
            && extensionResource.getRepositoryURI() != null) {
            if (!isAllowedRepository(extensionResource.getRepositoryURI())) {
                // The indicated repository is not allowed, ignoring it
                getLogger().warn("The custom repository [{}] configured for extension [{}] is not allowed, ignoring it",
                    extensionResource.getRepositoryURI().toString(), extensionResource.getExtensionId());
            } else {
                ExtensionRepositoryDescriptor repositoryDescriptor = new DefaultExtensionRepositoryDescriptor("tmp",
                    extensionResource.getRepositoryType(), extensionResource.getRepositoryURI());
                try {
                    ExtensionRepositoryFactory repositoryFactory = this.componentManager
                        .getInstance(ExtensionRepositoryFactory.class, repositoryDescriptor.getType());

                    repository = repositoryFactory.createRepository(repositoryDescriptor);
                } catch (Exception e) {
                    // Ignore invalid repository
                    getLogger().warn("Invalid repository in download link [{}]", extensionResource);
                }
            }

        }

        // Resolve extension
        Extension downloadExtension;
        if (repository == null) {
            downloadExtension = this.extensionRepositoryManager
                .resolve(new ExtensionId(extensionResource.getExtensionId(), extensionResource.getExtensionVersion()));
        } else {
            downloadExtension = repository
                .resolve(new ExtensionId(extensionResource.getExtensionId(), extensionResource.getExtensionVersion()));
        }

        // Get file
        ExtensionFile extensionFile = downloadExtension.getFile();

        // TODO: indicate a more accurate media type (probably need to add the concept in ExtensionFile)
        ResponseBuilder response = Response.ok(extensionFile.openStream(), MediaType.WILDCARD_TYPE);
        response.header("Content-Disposition", "attachment; filename=\"" + downloadExtension.getId().toString() + '.'
            + downloadExtension.getType() + "\"");

        return response;
    }
}
