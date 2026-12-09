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
package org.xwiki.container.servlet.filters.internal;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;

/**
 * Filter that set the desired header of the HTTP response to the desired value.
 * <p>
 * Init parameters:
 * <ul>
 * <li>{@code name}: the name of the header</li>
 * <li>{@code value}: the value of the header</li>
 * <li>{@code fileExtensions} (optional, since 19.0.0RC1, 18.10.1, 18.4.10, 17.10.16, 16.10.20): a comma-separated list
 * of file extensions (for example {@code woff,woff2}), compared ignoring case; when set, the header is only added if
 * the requested path ends with one of them. Only use it for paths that serve the file at the requested path (such as
 * the static files of the web application): other servlets can ignore the end of the path.</li>
 * </ul>
 * <p>
 * While the class is much older, the since annotation was moved to 17.0.0RC1 because it implement a completely
 * different API from Java point of view.
 *
 * @version $Id$
 * @since 17.0.0RC1
 */
public class SetHTTPHeaderFilter implements Filter
{
    private String httpHeaderName;

    private String httpHeaderValue;

    private Set<String> fileExtensions;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException
    {
        httpHeaderName = filterConfig.getInitParameter("name");
        httpHeaderValue = filterConfig.getInitParameter("value");

        String extensions = filterConfig.getInitParameter("fileExtensions");
        if (StringUtils.isNotBlank(extensions)) {
            this.fileExtensions = Arrays.stream(StringUtils.split(extensions, ',')).map(StringUtils::trim)
                .filter(StringUtils::isNotEmpty).map(extension -> extension.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
        throws IOException, ServletException
    {
        // If the response is an HTTP response
        if (response instanceof HttpServletResponse httpResponse && isRequestedFileAccepted(request)) {
            // Set the attribute
            httpResponse.addHeader(httpHeaderName, httpHeaderValue);
        }

        // Pass control on to the next filter
        chain.doFilter(request, response);
    }

    private boolean isRequestedFileAccepted(ServletRequest request)
    {
        if (this.fileExtensions == null) {
            return true;
        }

        if (request instanceof HttpServletRequest httpRequest) {
            // The path inside the web application, without the query string and the path parameters.
            String path = httpRequest.getServletPath() + StringUtils.defaultString(httpRequest.getPathInfo());
            String fileName = StringUtils.substringAfterLast(path, '/');
            String extension = StringUtils.substringAfterLast(fileName, '.');
            return this.fileExtensions.contains(extension.toLowerCase(Locale.ROOT));
        }

        return false;
    }

    @Override
    public void destroy()
    {
        // Nothing to do
    }
}
