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

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;

/**
 * Filter that allows pages of any origin to load the font files of the web application, for example the style sheet of
 * a wiki of a farm served on its own domain that uses a font of the main wiki. The fonts are recognized from the
 * extension of the requested path, with {@link CrossOriginFontManager#isFont(String)}, so only map this filter to paths
 * that serve the file at the requested path (such as the static files of the web application): other servlets can
 * ignore the end of the path.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 * @since 16.10.20
 */
public class CrossOriginFontFilter implements Filter
{
    private CrossOriginFontManager crossOriginFontManager;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException
    {
        // Get the Component Manager which has been initialized first in a Servlet Context Listener.
        ComponentManager rootComponentManager =
            (ComponentManager) filterConfig.getServletContext().getAttribute(ComponentManager.class.getName());

        try {
            this.crossOriginFontManager = rootComponentManager.getInstance(CrossOriginFontManager.class);
        } catch (ComponentLookupException e) {
            throw new ServletException("Failed to get the cross-origin font manager", e);
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
        throws IOException, ServletException
    {
        if (request instanceof HttpServletRequest httpRequest && response instanceof HttpServletResponse httpResponse
            && isFont(httpRequest))
        {
            allowCrossOriginAccess(httpResponse);
        }

        chain.doFilter(request, response);
    }

    private boolean isFont(HttpServletRequest request)
    {
        // The path inside the web application, without the query string and the path parameters.
        String path = request.getServletPath() + StringUtils.defaultString(request.getPathInfo());
        return this.crossOriginFontManager.isFont(StringUtils.substringAfterLast(path, '/'));
    }

    // Only called for font files, which style sheets of other domains, for example of another wiki of a farm, need to
    // load.
    @SuppressWarnings("java:S5122")
    private void allowCrossOriginAccess(HttpServletResponse response)
    {
        response.setHeader(CrossOriginFontManager.ALLOW_ORIGIN_HEADER, CrossOriginFontManager.ANY_ORIGIN);
    }
}
