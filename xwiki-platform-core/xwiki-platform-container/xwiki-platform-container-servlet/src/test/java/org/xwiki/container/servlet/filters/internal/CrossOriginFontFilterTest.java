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

import jakarta.inject.Named;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Validate {@link CrossOriginFontFilter}.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(CrossOriginFontManager.class)
class CrossOriginFontFilterTest
{
    private static final String HEADER = "Access-Control-Allow-Origin";

    private final HttpServletRequest request = mock();

    private final HttpServletResponse response = mock();

    private final FilterChain chain = mock();

    private final CrossOriginFontFilter filter = new CrossOriginFontFilter();

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    @Named("xwikiproperties")
    private ConfigurationSource configuration;

    @BeforeEach
    void beforeEach() throws Exception
    {
        // The default font extensions.
        when(this.configuration.getProperty(eq(CrossOriginFontManager.CONFIGURATION_KEY), anyList()))
            .thenAnswer(invocation -> invocation.getArgument(1));

        this.filter.init(mockFilterConfig(this.componentManager));
    }

    private static FilterConfig mockFilterConfig(ComponentManager componentManager)
    {
        ServletContext servletContext = mock();
        when(servletContext.getAttribute(ComponentManager.class.getName())).thenReturn(componentManager);
        FilterConfig filterConfig = mock();
        when(filterConfig.getServletContext()).thenReturn(servletContext);
        return filterConfig;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "/resources/fonts/font.woff2 | | true",
        "/resources/fonts/font.woff | | true",
        "/resources/fonts/font.otf | | true",
        "/resources/fonts/font.eot | | true",
        "/skins | /myskin/FONT.TTF | true",
        "/resources/icons/xwiki/favicon16.png | | false",
        "/resources/font.woff2.html | | false",
        "/resources/font.woff2/file | | false",
        "/resources/woff2 | | false",
        "/skins | /myskin.woff2/style.css | false"
    })
    void doFilter(String servletPath, String pathInfo, boolean expected) throws Exception
    {
        when(this.request.getServletPath()).thenReturn(servletPath);
        when(this.request.getPathInfo()).thenReturn(pathInfo);

        this.filter.doFilter(this.request, this.response, this.chain);

        verify(this.response, times(expected ? 1 : 0)).setHeader(HEADER, "*");
        verify(this.chain).doFilter(this.request, this.response);
    }

    @Test
    void doFilterWithNonHTTPRequest() throws Exception
    {
        ServletRequest servletRequest = mock();

        this.filter.doFilter(servletRequest, this.response, this.chain);

        verify(this.response, never()).setHeader(any(), any());
        verify(this.chain).doFilter(servletRequest, this.response);
    }

    @Test
    void doFilterWithNonHTTPResponse() throws Exception
    {
        when(this.request.getServletPath()).thenReturn("/resources/fonts/font.woff2");
        ServletResponse servletResponse = mock();

        this.filter.doFilter(this.request, servletResponse, this.chain);

        verify(this.chain).doFilter(this.request, servletResponse);
    }

    @Test
    void initWithoutComponent()
    {
        CrossOriginFontFilter otherFilter = new CrossOriginFontFilter();
        FilterConfig filterConfig = mockFilterConfig(new MockitoComponentManager());

        assertThrows(ServletException.class, () -> otherFilter.init(filterConfig));
    }
}
