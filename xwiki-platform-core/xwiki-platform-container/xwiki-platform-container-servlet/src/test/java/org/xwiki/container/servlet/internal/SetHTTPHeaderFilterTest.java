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
package org.xwiki.container.servlet.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.container.servlet.filters.internal.SetHTTPHeaderFilter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Validate {@link SetHTTPHeaderFilter}.
 *
 * @version $Id$
 */
class SetHTTPHeaderFilterTest
{
    private static final String HEADER = "Access-Control-Allow-Origin";

    private final HttpServletRequest request = mock();

    private final HttpServletResponse response = mock();

    private final FilterChain chain = mock();

    private SetHTTPHeaderFilter createFilter(String fileExtensions) throws Exception
    {
        FilterConfig config = mock();
        when(config.getInitParameter("name")).thenReturn(HEADER);
        when(config.getInitParameter("value")).thenReturn("*");
        when(config.getInitParameter("fileExtensions")).thenReturn(fileExtensions);

        SetHTTPHeaderFilter filter = new SetHTTPHeaderFilter();
        filter.init(config);
        return filter;
    }

    @Test
    void doFilterWithoutFileExtensions() throws Exception
    {
        createFilter(null).doFilter(this.request, this.response, this.chain);

        verify(this.response).addHeader(HEADER, "*");
        verify(this.chain).doFilter(this.request, this.response);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "/resources/fonts/font.woff2 | | true",
        "/skins | /myskin/FONT.TTF | true",
        "/resources/icons/xwiki/favicon16.png | | false",
        "/resources/font.woff2.html | | false",
        "/resources/font.woff2/file | | false",
        "/resources/woff2 | | false",
        "/skins | /myskin.woff2/style.css | false"
    })
    void doFilterWithFileExtensions(String servletPath, String pathInfo, boolean expected) throws Exception
    {
        when(this.request.getServletPath()).thenReturn(servletPath);
        when(this.request.getPathInfo()).thenReturn(pathInfo);

        createFilter(" woff2 , ttf,").doFilter(this.request, this.response, this.chain);

        verify(this.response, times(expected ? 1 : 0)).addHeader(HEADER, "*");
        verify(this.chain).doFilter(this.request, this.response);
    }

    @Test
    void doFilterWithFileExtensionsAndNonHTTPRequest() throws Exception
    {
        ServletRequest servletRequest = mock();

        createFilter("woff2").doFilter(servletRequest, this.response, this.chain);

        verify(this.response, never()).addHeader(HEADER, "*");
        verify(this.chain).doFilter(servletRequest, this.response);
    }
}
