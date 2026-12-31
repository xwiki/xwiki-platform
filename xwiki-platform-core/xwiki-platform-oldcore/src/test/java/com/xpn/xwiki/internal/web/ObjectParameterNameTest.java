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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ObjectParameterName}.
 *
 * @version $Id$
 */
class ObjectParameterNameTest
{
    @ParameterizedTest
    @CsvSource({
        "XWiki.XWikiRights_0_users, XWiki.XWikiRights, 0, users",
        "Space.My_Class_0_my_1_prop, Space.My_Class, 0, my_1_prop",
        "Space_1_x.WebHome_0_prop, Space_1_x.WebHome, 0, prop",
        "Space.Class_9999999999_prop, Space.Class, 9999999999, prop",
        // Without escaping, the first separator wins.
        "Space.My_42_Class_0_prop, Space.My, 42, Class_0_prop",
        // Only the underscore preceding the number needs to be escaped, but the others can be.
        "Space.My\\_42_Class_0_prop, Space.My_42_Class, 0, prop",
        "Space.My_42\\_Class_0_prop, Space.My_42_Class, 0, prop",
        "Space.My\\_42\\_Class_0_prop, Space.My_42_Class, 0, prop",
        "Space.Class\\_42_0_prop, Space.Class_42, 0, prop",
        // The escaping of the reference is preserved.
        "Space.A\\.B_0_prop, Space.A\\.B, 0, prop",
        "Space.A_1_b\\.c_0_prop, Space.A_1_b\\.c, 0, prop",
        "Space.Class\\\\_0_prop, Space.Class\\\\, 0, prop",
        "Space.A\\\\\\_1_b_0_prop, Space.A\\\\_1_b, 0, prop",
        // The property is not escaped and might contain dots.
        "Space.Class_0_a\\_b, Space.Class, 0, a\\_b",
        "Space.Class_0_a.b, Space.Class, 0, a.b",
        "Space.Page._0_prop, Space.Page., 0, prop"
    })
    void parseProperty(String name, String className, String number, String propertyName)
    {
        assertEquals(Optional.of(new ObjectParameterName(className, number, propertyName)),
            ObjectParameterName.parseProperty(name));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "title", "Class_0_prop", ".Class_0_prop", "Space.Class", "Space.Class_0",
        "Space.Class_0_", "Space.Class__prop", "Space.Class_a_prop", "Space._0_prop", "Space.Class\\_0_prop",
        "Space.Class\\" })
    void parsePropertyWhenInvalid(String name)
    {
        assertEquals(Optional.empty(), ObjectParameterName.parseProperty(name));
    }

    @ParameterizedTest
    @CsvSource({
        "XWiki.XWikiRights_0, XWiki.XWikiRights, 0",
        "Space.My_42_Class_18, Space.My_42_Class, 18",
        "Space.My\\_42_Class_18, Space.My_42_Class, 18",
        "Space.Class\\_42_0, Space.Class_42, 0",
        "Space.Class\\\\_0, Space.Class\\\\, 0"
    })
    void parseObject(String name, String className, String number)
    {
        assertEquals(Optional.of(new ObjectParameterName(className, number, null)),
            ObjectParameterName.parseObject(name));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "_29", "Class_0", ".Class_0", "Space.Class", "Space.Class_", "Space.Class_a",
        "Space._0", "Space.Class\\_0" })
    void parseObjectWhenInvalid(String name)
    {
        assertEquals(Optional.empty(), ObjectParameterName.parseObject(name));
    }

    @ParameterizedTest
    @CsvSource({
        "XWiki.XWikiRights, XWiki.XWikiRights_3",
        "Space.My_Class, Space.My_Class_3",
        "Space.My_4x_Class, Space.My_4x_Class_3",
        "Space_1_x.WebHome, Space_1_x.WebHome_3",
        "Space.My_42_Class, Space.My\\_42_Class_3",
        "Space.Class_42, Space.Class\\_42_3",
        "Space.A_1_2, Space.A\\_1\\_2_3",
        "Space._1, Space._1_3",
        "Space.A_1_b\\.c, Space.A_1_b\\.c_3",
        "Space.A\\\\_1, Space.A\\\\\\_1_3"
    })
    void serializeObject(String className, String expected)
    {
        String name = ObjectParameterName.serializeObject(className, 3);
        assertEquals(expected, name);

        // What is serialized is parsed back to the same class.
        assertEquals(Optional.of(new ObjectParameterName(className, "3", null)),
            ObjectParameterName.parseObject(name));
        assertEquals(Optional.of(new ObjectParameterName(className, "3", "my_1_prop")),
            ObjectParameterName.parseProperty(name + "_my_1_prop"));
    }

    @Test
    void serializeObjectWhenAlreadyEscaped()
    {
        assertEquals("Space.My\\_42_Class_3", ObjectParameterName.serializeObject("Space.My\\_42_Class", 3));
    }

    @Test
    void isEscaped()
    {
        assertTrue(ObjectParameterName.isEscaped("Space.My\\_42_Class_0_prop"));
        assertFalse(ObjectParameterName.isEscaped("Space.My_42_Class_0_prop"));
    }
}
