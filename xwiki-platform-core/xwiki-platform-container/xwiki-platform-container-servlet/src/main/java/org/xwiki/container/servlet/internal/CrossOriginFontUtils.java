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

import java.util.Locale;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

/**
 * Decides which responses may be read by pages of any origin. Browsers load a font referenced from a style sheet only
 * if its response allows the origin of the page, and a style sheet served by one wiki of a farm can reference fonts
 * served by another wiki on another domain. Only font files need this permission.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 * @since 16.10.20
 */
public final class CrossOriginFontUtils
{
    /**
     * The name of the HTTP header that lists the origins allowed to read the response.
     */
    public static final String ALLOW_ORIGIN_HEADER = "Access-Control-Allow-Origin";

    /**
     * The value of {@link #ALLOW_ORIGIN_HEADER} that allows every origin.
     */
    public static final String ANY_ORIGIN = "*";

    private static final Set<String> FONT_EXTENSIONS = Set.of("woff", "woff2", "ttf", "otf", "eot");

    private CrossOriginFontUtils()
    {
        // Utility class.
    }

    /**
     * Browsers don't use the content type to recognize a font (and several font formats are commonly served as
     * {@code application/octet-stream}), so the file name is the only reliable indication.
     *
     * @param fileName the name (or path) of the file that is sent
     * @return {@code true} if the file name has the extension of a font format
     */
    public static boolean isFont(String fileName)
    {
        String extension = StringUtils.lowerCase(StringUtils.substringAfterLast(fileName, '.'), Locale.ROOT);
        return extension != null && FONT_EXTENSIONS.contains(extension);
    }
}
