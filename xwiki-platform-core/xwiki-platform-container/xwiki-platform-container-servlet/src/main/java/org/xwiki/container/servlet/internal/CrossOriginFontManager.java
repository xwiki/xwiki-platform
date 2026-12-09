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
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.configuration.ConfigurationSource;

/**
 * Decides which responses may be read by pages of any origin. Browsers load a font referenced from a style sheet only
 * if its response allows the origin of the page, and a style sheet served by one wiki of a farm can reference fonts
 * served by another wiki on another domain. Only font files need this permission.
 * <p>
 * The font file extensions are configured with the {@value #CONFIGURATION_KEY} property of {@code xwiki.properties};
 * an empty list disables the header for all fonts.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 * @since 16.10.20
 */
@Component(roles = CrossOriginFontManager.class)
@Singleton
public class CrossOriginFontManager
{
    /**
     * The name of the HTTP header that lists the origins allowed to read the response.
     */
    public static final String ALLOW_ORIGIN_HEADER = "Access-Control-Allow-Origin";

    /**
     * The value of {@link #ALLOW_ORIGIN_HEADER} that allows every origin.
     */
    public static final String ANY_ORIGIN = "*";

    /**
     * The configuration property listing the extensions of the font files that pages of any origin may load.
     */
    public static final String CONFIGURATION_KEY = "container.crossOriginFontExtensions";

    private static final List<String> DEFAULT_FONT_EXTENSIONS = List.of("woff", "woff2", "ttf", "otf", "eot");

    @Inject
    @Named("xwikiproperties")
    private ConfigurationSource configuration;

    // The set is immutable and only ever replaced as a whole, so volatile is exactly what is needed to publish it
    // safely to the other threads.
    @SuppressWarnings("java:S3077")
    private volatile Set<String> fontExtensions;

    /**
     * Browsers don't use the content type to recognize a font (and several font formats are commonly served as
     * {@code application/octet-stream}), so the file name is the only reliable indication.
     *
     * @param fileName the name (or path) of the file that is sent, for example {@code fontawesome-webfont.woff2}
     * @return {@code true} if the file name has one of the configured font extensions (compared ignoring case),
     *     {@code false} otherwise, and when {@code fileName} is {@code null} or has no extension
     */
    public boolean isFont(String fileName)
    {
        String extension = StringUtils.lowerCase(StringUtils.substringAfterLast(fileName, '.'), Locale.ROOT);
        return StringUtils.isNotEmpty(extension) && getFontExtensions().contains(extension);
    }

    private Set<String> getFontExtensions()
    {
        // The configuration is read once: xwiki.properties is only loaded when XWiki starts.
        Set<String> extensions = this.fontExtensions;
        if (extensions == null) {
            // An empty value gives a list without any extension (and not the default list).
            List<?> values = this.configuration.getProperty(CONFIGURATION_KEY, DEFAULT_FONT_EXTENSIONS);
            extensions = values.stream().map(String::valueOf).map(StringUtils::trim).filter(StringUtils::isNotEmpty)
                .map(extension -> extension.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
            this.fontExtensions = extensions;
        }
        return extensions;
    }
}
