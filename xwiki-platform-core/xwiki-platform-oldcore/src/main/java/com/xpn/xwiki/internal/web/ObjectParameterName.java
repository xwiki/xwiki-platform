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
package com.xpn.xwiki.internal.web;

import java.util.Optional;

/**
 * The name of a request parameter targeting an xobject ({@code <class>_<number>}) or an xobject property
 * ({@code <class>_<number>_<property>}), such as {@code XWiki.XWikiRights_0} and {@code XWiki.XWikiRights_0_users}.
 * <p>
 * The class is a serialized reference. The name is cut at the first {@code _<number>_} found in the page name of the
 * class, so an underscore of the class that would be wrongly taken for that separator has to be escaped with a
 * backslash: {@code Space.My\_42_Class_0_title} is the property {@code title} of the object {@code 0} of the class
 * {@code Space.My_42_Class}. Other underscores can be escaped too, but don't need to be. The property is never escaped.
 *
 * @param className the serialized reference of the class, in which underscores are not escaped
 * @param number the digits of the object number, which might not fit in an integer
 * @param propertyName the name of the property, or {@code null} when the name targets an object
 * @version $Id$
 * @since 19.0.0RC1
 */
public record ObjectParameterName(String className, String number, String propertyName)
{
    private static final char SEPARATOR = '_';

    private static final char ESCAPE = '\\';

    private static final char REFERENCE_SEPARATOR = '.';

    private static final String ESCAPED_SEPARATOR = "\\_";

    /**
     * @param name the name of a request parameter
     * @return {@code true} if the name contains the escape sequence of an underscore
     */
    public static boolean isEscaped(String name)
    {
        return name.contains(ESCAPED_SEPARATOR);
    }

    /**
     * @param name a name with the format {@code <class>_<number>_<property>}
     * @return the parsed name, or empty if it doesn't follow the format
     */
    public static Optional<ObjectParameterName> parseProperty(String name)
    {
        // The separator is searched in the page name first, since the names of the spaces might contain something that
        // looks like a separator. The previous segments are only used when a dot is actually part of the property name.
        int searchEnd = name.length();
        int dot = name.lastIndexOf(REFERENCE_SEPARATOR);
        while (dot > 0) {
            int separator = findSeparator(name, dot + 1, searchEnd);
            if (separator != -1) {
                int numberEnd = skipDigits(name, separator + 1);
                return Optional.of(new ObjectParameterName(unescape(name.substring(0, separator)),
                    name.substring(separator + 1, numberEnd), name.substring(numberEnd + 1)));
            }
            // The next segments have already been searched, except for a separator located right after the dot.
            searchEnd = Math.min(name.length(), dot + 2);
            dot = name.lastIndexOf(REFERENCE_SEPARATOR, dot - 1);
        }
        return Optional.empty();
    }

    /**
     * @param name a name with the format {@code <class>_<number>}
     * @return the parsed name, or empty if it doesn't follow the format
     */
    public static Optional<ObjectParameterName> parseObject(String name)
    {
        int separator = name.lastIndexOf(SEPARATOR);
        boolean valid = separator != -1 && separator + 1 < name.length()
            && skipDigits(name, separator + 1) == name.length() && !isEscapedAt(name, separator);
        // The class needs a space and a page.
        int dot = valid ? name.lastIndexOf(REFERENCE_SEPARATOR, separator - 2) : -1;
        if (dot <= 0) {
            return Optional.empty();
        }
        return Optional.of(new ObjectParameterName(unescape(name.substring(0, separator)),
            name.substring(separator + 1), null));
    }

    /**
     * Serialize the name of an object, escaping only the underscores of the class that would be taken for a separator.
     *
     * @param className the serialized reference of the class
     * @param number the number of the object
     * @return the name of the object, to which {@code _<property>} can be appended to target a property
     */
    public static String serializeObject(String className, int number)
    {
        StringBuilder result = new StringBuilder();
        int pageStart = className.lastIndexOf(REFERENCE_SEPARATOR) + 1;
        int index = 0;
        while (index < className.length()) {
            char character = className.charAt(index);
            if (character == ESCAPE && index + 1 < className.length()) {
                result.append(character);
                index++;
            } else if (character == SEPARATOR && index > pageStart) {
                int numberEnd = skipDigits(className, index + 1);
                if (numberEnd > index + 1
                    && (numberEnd == className.length() || className.charAt(numberEnd) == SEPARATOR)) {
                    result.append(ESCAPE);
                }
            }
            result.append(className.charAt(index));
            index++;
        }
        return result.append(SEPARATOR).append(number).toString();
    }

    /**
     * @return the index of the first underscore between the given indexes that starts a {@code _<number>_} separator
     *     preceded by a non-empty page name and followed by a non-empty property, or {@code -1}
     */
    private static int findSeparator(String name, int start, int end)
    {
        int index = start;
        while (index < end) {
            char character = name.charAt(index);
            if (character == ESCAPE) {
                index++;
            } else if (character == SEPARATOR && index > start) {
                int numberEnd = skipDigits(name, index + 1);
                if (numberEnd > index + 1 && numberEnd + 1 < name.length() && name.charAt(numberEnd) == SEPARATOR) {
                    return index;
                }
            }
            index++;
        }
        return -1;
    }

    private static int skipDigits(String name, int start)
    {
        int index = start;
        while (index < name.length() && name.charAt(index) >= '0' && name.charAt(index) <= '9') {
            index++;
        }
        return index;
    }

    private static boolean isEscapedAt(String name, int index)
    {
        int start = index;
        while (start > 0 && name.charAt(start - 1) == ESCAPE) {
            start--;
        }
        return (index - start) % 2 == 1;
    }

    /**
     * Remove the escaping of the underscores only: the other escape sequences belong to the syntax of the reference.
     */
    private static String unescape(String className)
    {
        StringBuilder result = new StringBuilder();
        int index = 0;
        while (index < className.length()) {
            char character = className.charAt(index);
            if (character == ESCAPE && index + 1 < className.length()) {
                index++;
                if (className.charAt(index) != SEPARATOR) {
                    result.append(character);
                }
            }
            result.append(className.charAt(index));
            index++;
        }
        return result.toString();
    }
}
