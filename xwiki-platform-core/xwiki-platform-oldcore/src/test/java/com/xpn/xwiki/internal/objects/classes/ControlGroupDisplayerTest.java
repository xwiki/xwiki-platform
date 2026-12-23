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
package com.xpn.xwiki.internal.objects.classes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link ControlGroupDisplayer}.
 *
 * @version $Id$
 */
class ControlGroupDisplayerTest
{
    @Test
    void displayWrapsTheContentInANamedGroup()
    {
        assertEquals("<div role='group' aria-label='Categories'><input type=\"radio\"/></div>",
            ControlGroupDisplayer.display("<input type=\"radio\"/>", "Categories"));
    }

    @Test
    void displayEscapesTheLabel()
    {
        assertEquals("<div role='group' aria-label='a&#34;b&#60;c'>content</div>",
            ControlGroupDisplayer.display("content", "a\"b<c"));
    }
}
