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
package org.xwiki.container.servlet;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.hc.core5.http.HeaderElement;
import org.apache.hc.core5.http.message.BasicHeader;
import org.apache.hc.core5.http.message.MessageSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.container.servlet.internal.ForwardedHeader;
import org.xwiki.jakartabridge.servlet.JakartaServletBridge;
import org.xwiki.stability.Unstable;

/**
 * Various helpers around the {@link HttpServletRequest} and {@link HttpServletResponse} API.
 * <p>
 * Takes care of proxy modifications.
 * 
 * @version $Id$
 * @since 10.7RC1
 */
public final class HttpServletUtils
{
    /**
     * RFC 7239, section 4: Forwarded.
     */
    public static final String HEADER_FORWARDED = "forwarded";

    /**
     * Apache stuff, old de-facto standard: X-Forwarded-Host.
     */
    public static final String HEADER_X_FORWARDED_HOST = "x-forwarded-host";

    /**
     * Apache stuff, old de-facto standard: X-Forwarded-Proto.
     */
    public static final String HEADER_X_FORWARDED_PROTO = "x-forwarded-proto";

    /**
     * Header containing the cache control.
     */
    private static final String HEADER_CACHE_CONTROL = "Cache-Control";

    private static final String HTTP = "http";

    private static final String HTTPS = "https";

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpServletUtils.class);

    private HttpServletUtils()
    {
        // Utility class
    }

    /**
     * Try to extract from various http headers the URL ({@code <protocol>://<host>[:<port>]/<path>[?<querystring>]}) as
     * close as possible to the one used by the client.
     * <p>
     * In theory HttpServletRequest#getRequestURL() is supposed to take care of all that but depending on the
     * application server and its configuration it's not always reliable. One less thing to configure.
     * 
     * @param servletRequest the servlet request input
     * @return the URL as close as possible from what the client used
     * @throws MalformedURLException when an invalid URL was received
     * @since 17.0.0RC1
     */
    @Unstable
    public static URL getSourceURL(HttpServletRequest servletRequest) throws MalformedURLException
    {
        URL baseURL = getSourceBaseURL(servletRequest);

        StringBuilder path = new StringBuilder();

        path.append(servletRequest.getRequestURI());

        if (StringUtils.isNoneEmpty(servletRequest.getQueryString())) {
            path.append('?');
            path.append(servletRequest.getQueryString());
        }

        return new URL(baseURL, path.toString());
    }

    /**
     * Try to extract from various http headers the base URL ({@code <protocol>://<host>[:<port>]}) as close as possible
     * to the one used by the client.
     * <p>
     * In theory HttpServletRequest#getRequestURL() is supposed to take care of all that but depending on the
     * application server and its configuration it's not always reliable. One less thing to configure.
     * 
     * @param servletRequest the servlet request input
     * @return the URL as close as possible from what the client used
     * @throws MalformedURLException when an invalid URL was received
     * @since 17.0.0RC1
     */
    @Unstable
    public static URL getSourceBaseURL(HttpServletRequest servletRequest) throws MalformedURLException
    {
        // RFC 7239, section 4: Forwarded
        ForwardedHeader forwarded = new ForwardedHeader(servletRequest.getHeader(HEADER_FORWARDED));

        // Apache stuff, old de-facto standard: X-Forwarded-Proto and X-Forwarded-Host
        String xProto = getFirstHeaderValue(servletRequest, HEADER_X_FORWARDED_PROTO);
        String xHost = getFirstHeaderValue(servletRequest, HEADER_X_FORWARDED_HOST);

        // Ask the application server last, because it's very often wrong or badly configured behind an HTTP proxy...
        Supplier<String> requestScheme = () -> getRequestScheme(servletRequest);
        Supplier<String> requestHost = () -> getRequestHostPort(servletRequest);

        try {
            return toBaseURL(ObjectUtils.getFirstNonNull(forwarded::getProto, () -> xProto, requestScheme),
                ObjectUtils.getFirstNonNull(forwarded::getHost, () -> xHost, requestHost));
        } catch (MalformedURLException e) {
            LOGGER.debug("Failed to resolve the source URL using the Forwarded header", e);
        }

        try {
            return toBaseURL(ObjectUtils.getFirstNonNull(() -> xProto, requestScheme),
                ObjectUtils.getFirstNonNull(() -> xHost, requestHost));
        } catch (MalformedURLException e) {
            LOGGER.debug("Failed to resolve the source URL using the X-Forwarded-* headers", e);
        }

        // Fallback on whatever was directly received
        return toBaseURL(requestScheme.get(), requestHost.get());
    }

    private static URL toBaseURL(String scheme, String hostPort) throws MalformedURLException
    {
        return new URL(scheme + "://" + hostPort);
    }

    private static String getRequestScheme(HttpServletRequest request)
    {
        String scheme = request.getScheme();
        if (HTTP.equalsIgnoreCase(scheme) && request.isSecure()) {
            // This can happen in reverse proxy mode, if the proxy server receives HTTPS requests and forwards them
            // as HTTP to the internal web server running XWiki.
            scheme = HTTPS;
        }

        return scheme != null ? scheme : HTTP;
    }

    private static String getRequestHostPort(HttpServletRequest request)
    {
        StringBuffer buffer = request.getRequestURL();
        if (buffer != null && !buffer.isEmpty()) {
            String requestURLString = buffer.toString();
            try {
                URL requestURL = new URL(requestURLString);

                return toHostPort(requestURL.getHost(), requestURL.getPort());
            } catch (MalformedURLException e) {
                LOGGER.error("The request URL indicated by the application server is wrong: [{}]", requestURLString,
                    e);
            }
        }

        // Ask the application server another way (in which we cannot be sure if the port is explicitly indicated or
        // not)
        return toHostPort(request.getServerName(), request.getServerPort());
    }

    private static String toHostPort(String host, int port)
    {
        return port == -1 ? host : host + ':' + port;
    }

    private static String getFirstHeaderValue(HttpServletRequest request, String key)
    {
        String value = request.getHeader(key);
        if (StringUtils.isNotEmpty(value)) {
            int index = value.indexOf(',');
            if (index != -1) {
                value = value.substring(0, index);
            }
            value = value.trim();

            if (StringUtils.isNotEmpty(value)) {
                return value;
            }
        }

        return null;
    }

    /**
     * @param request the servlet request input
     * @return true if the request explicitly disable getting resources from the cache
     * @since 17.0.0RC1
     */
    @Unstable
    public static boolean isCacheReadAllowed(HttpServletRequest request)
    {
        String headerValue = request.getHeader(HEADER_CACHE_CONTROL);
        if (headerValue != null) {
            BasicHeader cacheControlHeader = new BasicHeader(HEADER_CACHE_CONTROL, headerValue);
            for (HeaderElement element : MessageSupport.parseElements(cacheControlHeader)) {
                // no-cache
                if ("no-cache".equals(element.getName())) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * @param request the request from which to extract the headers
     * @return the headers of the request
     * @since 17.0.0RC1
     */
    @Unstable
    public static Map<String, List<String>> getHeaders(HttpServletRequest request)
    {
        Map<String, List<String>> map = new HashMap<>();
        for (Enumeration<String> eName = request.getHeaderNames(); eName.hasMoreElements();) {
            String headerName = eName.nextElement();

            List<String> headerValues = map.computeIfAbsent(headerName, k -> new ArrayList<>());
            for (Enumeration<String> eValue = request.getHeaders(headerName); eValue.hasMoreElements();) {
                headerValues.add(eValue.nextElement());
            }
        }

        return map;
    }

    /**
     * Returns the original client IP address. Needed because {@link HttpServletRequest#getRemoteAddr()} returns the
     * address of the last requesting host, which can be either the real client, or a proxy. The original method
     * prevents logging in when using a cluster of reverse proxies in front of XWiki, if the authentication cookies are
     * IP-bound (encoded using the client IP address).
     *
     * @param request the servlet request
     * @return the IP of the actual client that made the request
     * @since 17.4.0RC1
     */
    @Unstable
    public static String getClientIP(HttpServletRequest request)
    {
        // TODO: This HTTP header can have multiple values (each proxy is supposed to add a new value) and so the
        // trustworthy value should be determined based on the known (configurable) number of proxies, as per
        // https://developer.mozilla.org/en-US/docs/Web/HTTP/Headers/X-Forwarded-For#selecting_an_ip_address . For
        // instance, if XWiki is not aware of any proxy then it should ignore all values. If XWiki is aware of one proxy
        // then it should use the last value (not the first!). When two proxies are configured then the value before
        // last should be used, and so on.
        String remoteIP = request.getHeader("X-Forwarded-For");
        if (remoteIP == null || "".equals(remoteIP)) {
            remoteIP = request.getRemoteAddr();
        } else if (remoteIP.indexOf(',') != -1) {
            remoteIP = remoteIP.substring(0, remoteIP.indexOf(','));
        }
        return remoteIP;
    }

    // Deprecated

    /**
     * Try to extract from various http headers the URL ({@code <protocol>://<host>[:<port>]/<path>[?<querystring>]}) as
     * close as possible to the one used by the client.
     * <p>
     * In theory HttpServletRequest#getRequestURL() is supposed to take care of all that but depending on the
     * application server and its configuration it's not always reliable. One less thing to configure.
     * 
     * @param servletRequest the servlet request input
     * @return the URL as close as possible from what the client used
     */
    @Deprecated(since = "17.0.0RC1")
    public static URL getSourceURL(javax.servlet.http.HttpServletRequest servletRequest)
    {
        try {
            return getSourceURL(JakartaServletBridge.toJakarta(servletRequest));
        } catch (MalformedURLException e) {
            // Not really supposed to happen
            throw new RuntimeException("XWiki received an invalid URL path or query string", e);
        }
    }

    /**
     * Try to extract from various http headers the base URL ({@code <protocol>://<host>[:<port>]}) as close as possible
     * to the one used by the client.
     * <p>
     * In theory HttpServletRequest#getRequestURL() is supposed to take care of all that but depending on the
     * application server and its configuration it's not always reliable. One less thing to configure.
     * 
     * @param servletRequest the servlet request input
     * @return the URL as close as possible from what the client used
     */
    @Deprecated(since = "17.0.0RC1")
    public static URL getSourceBaseURL(javax.servlet.http.HttpServletRequest servletRequest)
    {
        try {
            return getSourceBaseURL(JakartaServletBridge.toJakarta(servletRequest));
        } catch (MalformedURLException e) {
            throw new RuntimeException("XWiki received an invalid URL", e);
        }
    }

    /**
     * @param request the servlet request input
     * @return true if the request explicitly disable getting resources from the cache
     * @since 11.8RC1
     */
    @Deprecated(since = "17.0.0RC1")
    public static boolean isCacheReadAllowed(javax.servlet.http.HttpServletRequest request)
    {
        return isCacheReadAllowed(JakartaServletBridge.toJakarta(request));
    }
}
