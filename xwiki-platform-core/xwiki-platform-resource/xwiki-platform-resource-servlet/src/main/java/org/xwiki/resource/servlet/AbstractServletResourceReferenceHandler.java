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
package org.xwiki.resource.servlet;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Date;
import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpHeaders;
import org.apache.http.HttpStatus;
import org.slf4j.Logger;
import org.xwiki.container.Container;
import org.xwiki.container.Request;
import org.xwiki.container.Response;
import org.xwiki.container.servlet.ServletRequest;
import org.xwiki.container.servlet.ServletResponse;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;
import org.xwiki.resource.AbstractResourceReferenceHandler;
import org.xwiki.resource.ResourceReference;
import org.xwiki.resource.ResourceReferenceHandler;
import org.xwiki.resource.ResourceReferenceHandlerChain;
import org.xwiki.resource.ResourceReferenceHandlerException;
import org.xwiki.resource.ResourceType;
import org.xwiki.stability.Unstable;
import org.xwiki.tika.internal.TikaUtils;

/**
 * Base class for {@link ResourceReferenceHandler}s that can handle servlet resource requests.
 *
 * @param <R> the resource type
 * @version $Id$
 * @since 7.4.6
 * @since 8.2.2
 * @since 8.3
 */
public abstract class AbstractServletResourceReferenceHandler<R extends ResourceReference>
    extends AbstractResourceReferenceHandler<ResourceType>
{
    /**
     * One year duration can be considered as permanent caching.
     */
    private static final long CACHE_DURATION = 365 * 24 * 3600 * 1000L;

    @Inject
    private Logger logger;

    @Inject
    private Container container;

    @Override
    public void handle(ResourceReference resourceReference, ResourceReferenceHandlerChain chain)
        throws ResourceReferenceHandlerException
    {
        @SuppressWarnings("unchecked")
        R typedResourceReference = (R) resourceReference;

        if (!isResourceAccessible(typedResourceReference)) {
            sendError(HttpStatus.SC_FORBIDDEN, "You are not allowed to view [%s].",
                getResourceName(typedResourceReference));
        } else if (!shouldBrowserUseCachedContent(typedResourceReference)) {
            // If we get here then either the resource is not cached by the browser or the resource is dynamic.
            try (InputStream resourceStream = getResourceStream(typedResourceReference)) {
                if (resourceStream != null) {
                    try (InputStream filteredSteam = filterResource(typedResourceReference, resourceStream)) {
                        serveResource(typedResourceReference, filteredSteam);
                    }
                } else {
                    sendError(HttpStatus.SC_NOT_FOUND, "Resource not found [%s].",
                        getResourceName(typedResourceReference));
                }
            } catch (Exception e) {
                this.logger.error("Failed to serve the resource [{}]", getResourceName(typedResourceReference), e);
                sendError(HttpStatus.SC_INTERNAL_SERVER_ERROR, e.getMessage());
            }
        }

        // Be a good citizen, continue the chain, in case some lower-priority handler has something to do for this
        // resource reference.
        chain.handleNext(resourceReference);
    }

    /**
     * @param resourceReference the reference of the requested resource
     * @return {@code true} if the specified resource is accessible, {@code false} otherwise
     */
    protected boolean isResourceAccessible(R resourceReference)
    {
        return true;
    }

    /**
     * @param resourceReference the reference of the requested resource
     * @return {@code true} if the requested resource is static and is cached by the browser, {@code false} if the
     *         browser should discard the cached version and use the new version from this response
     */
    private boolean shouldBrowserUseCachedContent(R resourceReference)
    {
        // If the request contains an "If-Modified-Since" header and the requested resource has not been modified then
        // return a 304 Not Modified to tell the browser to use its cached version.
        Request request = this.container.getRequest();
        if (request instanceof ServletRequest servletRequest
            && servletRequest.getRequest().getHeader("If-Modified-Since") != null
            && isResourceCacheable(resourceReference)) {
            // The user probably used F5 to reload the page and the browser checks if there are changes.
            Response response = this.container.getResponse();
            if (response instanceof ServletResponse servletResponse) {
                // Return the 304 Not Modified.
                servletResponse.getResponse().setStatus(HttpServletResponse.SC_NOT_MODIFIED);

                return true;
            }
        }

        return false;
    }

    /**
     * @param resourceReference a resource reference
     * @return {@code true} if the specified resource can be cached, {@code false} otherwise
     */
    protected boolean isResourceCacheable(R resourceReference)
    {
        return true;
    }

    /**
     * Indicates whether a cacheable resource can be stored by any cache (including shared ones, e.g. proxies) and
     * reused without asking the server for a long time. Only resources whose content is the same for all users and that
     * every user is allowed to access should be public. Other cacheable resources can only be stored by the browser,
     * which has to check with the server before each reuse, so that their access rights are verified each time
     * (the browser cache is shared by all the users of the browser, and access rights can change).
     *
     * @param resourceReference the reference of the resource to serve
     * @return {@code true} if the resource can be stored by any cache and reused without checking with the server,
     *         {@code false} (the default) if only the browser can store it and it has to check with the server before
     *         each reuse
     * @since 18.10.0RC1
     * @since 18.4.8
     * @since 17.10.15
     * @since 16.10.20
     */
    @Unstable
    protected boolean isResourceCachePublic(R resourceReference)
    {
        return false;
    }

    /**
     * Indicates whether pages of any origin may read the resource, which browsers require to use a font referenced
     * from a style sheet of another origin (for example from another wiki of a farm on its own domain). Only allow it
     * for resources that need it and that every user is allowed to access.
     *
     * @param resourceReference the reference of the resource to serve
     * @return {@code true} if the response allows every origin to read the resource, {@code false} (the default)
     *         otherwise
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 18.4.10
     * @since 17.10.16
     * @since 16.10.20
     */
    @Unstable
    protected boolean isResourceCrossOrigin(R resourceReference)
    {
        return false;
    }

    /**
     * @param resourceReference the reference of the requested resource
     * @return the stream that can be used to read the resource
     */
    protected abstract InputStream getResourceStream(R resourceReference);

    /**
     * @param resourceReference the reference of the requested resource
     * @return the name of the specified resource
     */
    protected abstract String getResourceName(R resourceReference);

    /**
     * Sends back the specified resource.
     *
     * @param resourceReference the reference of the requested resource
     * @param rawResourceStream the resource stream used to read the resource
     * @throws ResourceReferenceHandlerException if it fails to read the resource
     */
    private void serveResource(R resourceReference, InputStream rawResourceStream)
        throws ResourceReferenceHandlerException
    {
        // Detecting the content type consumes the beginning of the resource: Tika reads ahead into a buffer of its
        // own and restores only the position of the stream it buffered, leaving the stream it was given advanced. A
        // BufferedInputStream keeps those bytes in its own buffer and replays them, so read the resource through one
        // and serve that same wrapper, otherwise the client gets the resource without its first bytes (and an empty
        // response for a resource smaller than Tika's read-ahead).
        InputStream resourceStream = new BufferedInputStream(rawResourceStream);

        try {
            Response response = this.container.getResponse();
            setResponseHeaders(response, resourceReference);
            response.setContentType(getContentType(resourceStream, resourceReference));
            IOUtils.copy(resourceStream, response.getOutputStream());
        } catch (Exception e) {
            String resourceName = getResourceName(resourceReference);
            throw new ResourceReferenceHandlerException(String.format("Failed to read resource [%s]", resourceName), e);
        }
    }

    /**
     * Computes the content type of the resource. By default the content type is inferred by
     * {@link TikaUtils#detect(InputStream, String)} based on the resource content and name.
     *
     * @param resourceStream the stream of the requested resource
     * @param resourceReference the reference of the request resource
     * @return the content type of the resource
     * @throws IOException in case of error during the content type analysis
     * @since 13.3RC1
     */
    protected String getContentType(InputStream resourceStream, R resourceReference) throws IOException
    {
        return TikaUtils.detect(resourceStream, getResourceName(resourceReference));
    }

    /**
     * Filter the resource before sending it to the client.
     * 
     * @param resourceReference the resource to filter
     * @param resourceStream the resource content
     * @return the filtered resource content
     */
    protected InputStream filterResource(R resourceReference, InputStream resourceStream)
        throws ResourceReferenceHandlerException
    {
        return resourceStream;
    }

    /**
     * Sets the response headers needed to cache the resource permanently, if the resource can be cached.
     * 
     * @param response the response
     * @param resourceReference the resource that is being served
     */
    private void setResponseHeaders(Response response, R resourceReference)
    {
        if (!(response instanceof ServletResponse)) {
            return;
        }
        HttpServletResponse httpResponse = ((ServletResponse) response).getResponse();

        // Cache the resource if possible.
        if (isResourceCacheable(resourceReference)) {
            if (isResourceCachePublic(resourceReference)) {
                httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, "public");
                httpResponse.setDateHeader(HttpHeaders.EXPIRES, new Date().getTime() + CACHE_DURATION);
            } else {
                // Only the browser may store the resource, and it has to revalidate it before each reuse. The access
                // rights are checked before answering the revalidation request with a 304 Not Modified.
                httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-cache");
            }
            // Even if the resource is cached permanently, most browsers are still sending a request if the user reloads
            // the page using F5. We send back the "Last-Modified" header in the response so that the browser will send
            // us an "If-Modified-Since" request for any subsequent call for this static resource. When this happens we
            // return a 304 to tell the browser to use its cached version.
            httpResponse.setDateHeader(HttpHeaders.LAST_MODIFIED, new Date().getTime());
        }

        if (isResourceCrossOrigin(resourceReference)) {
            allowCrossOriginAccess(httpResponse);
        }

        // Use a different file name if specified.
        String fileName = getFileName(resourceReference);
        if (!StringUtils.isEmpty(fileName)) {
            try {
                // See https://httpwg.org/specs/rfc6266.html
                fileName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
            } catch (UnsupportedEncodingException e) {
                // Shouldn't happen.
            }
            httpResponse.setHeader("Content-Disposition", ";filename*=utf-8''" + fileName);
        }
    }

    // Only called for the resources that isResourceCrossOrigin accepts, which subclasses limit to fonts that guests can
    // access: style sheets of other domains, for example of another wiki of a farm, need to load them.
    @SuppressWarnings("java:S5122")
    private void allowCrossOriginAccess(HttpServletResponse httpResponse)
    {
        httpResponse.setHeader(CrossOriginFontManager.ALLOW_ORIGIN_HEADER, CrossOriginFontManager.ANY_ORIGIN);
    }

    /**
     * @param resourceReference the resource that is being served
     * @return the file name that should be used when the requested resource is saved on the user's file system
     */
    private String getFileName(R resourceReference)
    {
        String fileName = resourceReference.getParameterValue("fileName");
        if (fileName != null) {
            // The file name should not contain any path separator.
            fileName = fileName.substring(fileName.lastIndexOf('/') + 1);
            fileName = fileName.substring(fileName.lastIndexOf('\\') + 1);
            // The file name should not change the file type indicated by the resource name.
            if (!Objects.equals(StringUtils.substringAfterLast(fileName, '.'),
                StringUtils.substringAfterLast(getResourceName(resourceReference), '.'))) {
                fileName = null;
            }
        }

        return fileName;
    }

    /**
     * Sends back the specified status code with the given message in order for the browser to know the resource
     * couldn't be served. This is especially important as we don't want to cache an empty response.
     * 
     * @param statusCode the response status code to send
     * @param message the error message
     * @param parameters the message parameters
     * @throws ResourceReferenceHandlerException if setting the response status code fails
     */
    private void sendError(int statusCode, String message, Object... parameters)
        throws ResourceReferenceHandlerException
    {
        Response response = this.container.getResponse();
        if (response instanceof ServletResponse servletResponse) {
            HttpServletResponse httpResponse = servletResponse.getResponse();

            try {
                httpResponse.sendError(statusCode, String.format(message, parameters));
            } catch (IOException e) {
                throw new ResourceReferenceHandlerException(
                    String.format("Failed to return status code [%s].", statusCode), e);
            }
        }
    }
}
