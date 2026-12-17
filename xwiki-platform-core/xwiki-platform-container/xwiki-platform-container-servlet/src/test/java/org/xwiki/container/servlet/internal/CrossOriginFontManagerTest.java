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

import java.util.List;

import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CrossOriginFontManager}.
 *
 * @version $Id$
 */
@ComponentTest
class CrossOriginFontManagerTest
{
    @InjectMockComponents
    private CrossOriginFontManager manager;

    @MockComponent
    @Named("xwikiproperties")
    private ConfigurationSource configuration;

    @BeforeComponent
    void configure()
    {
        // Return the default value, as when xwiki.properties doesn't set the property.
        when(this.configuration.getProperty(eq(CrossOriginFontManager.CONFIGURATION_KEY), anyList()))
            .thenAnswer(invocation -> invocation.getArgument(1));
    }

    @ParameterizedTest
    @ValueSource(strings = { "font.woff", "font.woff2", "font.ttf", "font.otf", "font.eot", "FONT.WOFF2",
        "fonts/font.woff2" })
    void isFontWithDefaultExtensions(String fileName)
    {
        assertTrue(this.manager.isFont(fileName));
    }

    @ParameterizedTest
    @ValueSource(strings = { "style.css", "font.woff2.html", "woff2", "font.", "font.ttc", "" })
    void isNotFontWithDefaultExtensions(String fileName)
    {
        assertFalse(this.manager.isFont(fileName));
    }

    @Test
    void isFontWithNull()
    {
        assertFalse(this.manager.isFont(null));
    }

    @Test
    void isFontWithConfiguredExtensions()
    {
        when(this.configuration.getProperty(eq(CrossOriginFontManager.CONFIGURATION_KEY), anyList()))
            .thenReturn(List.of(" woff2 ", "TTC", ""));
        this.manager.initialize();

        assertTrue(this.manager.isFont("font.woff2"));
        assertTrue(this.manager.isFont("collection.ttc"));
        assertFalse(this.manager.isFont("font.woff"));
        assertFalse(this.manager.isFont("font."));
    }

    @Test
    void isFontWithEmptyConfiguration()
    {
        // An empty value of the property in xwiki.properties.
        when(this.configuration.getProperty(eq(CrossOriginFontManager.CONFIGURATION_KEY), anyList()))
            .thenReturn(List.of(""));
        this.manager.initialize();

        assertFalse(this.manager.isFont("font.woff2"));
        assertFalse(this.manager.isFont("font."));
    }

    @Test
    void allowCrossOriginAccess()
    {
        HttpServletResponse response = mock();

        this.manager.allowCrossOriginAccess(response);

        verify(response).setHeader("Access-Control-Allow-Origin", "*");
    }
}
