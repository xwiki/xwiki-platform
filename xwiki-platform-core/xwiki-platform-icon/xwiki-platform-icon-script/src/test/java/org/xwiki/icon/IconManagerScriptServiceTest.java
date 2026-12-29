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
package org.xwiki.icon;

import org.junit.jupiter.api.Test;
import org.xwiki.rendering.internal.util.XWikiSyntaxEscaper;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit test for {@link IconManagerScriptService}.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(XWikiSyntaxEscaper.class)
class IconManagerScriptServiceTest
{
    private static final String ICON_NAME = "a\"/}}b";

    private static final String ICON_SET_NAME = "c\"/}}d";

    private static final String MESSAGE = "The parameter values must be escaped to stay inside the displayIcon macro";

    @InjectMockComponents
    private IconManagerScriptService iconManagerScriptService;

    @Test
    void renderEscapesIconName()
    {
        assertEquals("{{displayIcon name=\"~a~\"~/~}~}~b\"/}}", this.iconManagerScriptService.render(ICON_NAME),
            MESSAGE);
    }

    @Test
    void renderWithIconSetEscapesNames()
    {
        assertEquals("{{displayIcon name=\"~a~\"~/~}~}~b\" iconSet=\"~c~\"~/~}~}~d\"/}}",
            this.iconManagerScriptService.render(ICON_NAME, ICON_SET_NAME), MESSAGE);
    }

    @Test
    void renderWithIconSetAndFallbackEscapesNames()
    {
        assertEquals("{{displayIcon name=\"~a~\"~/~}~}~b\" iconSet=\"~c~\"~/~}~}~d\" fallback=\"false\"/}}",
            this.iconManagerScriptService.render(ICON_NAME, ICON_SET_NAME, false), MESSAGE);
    }
}
