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
package org.xwiki.edit.internal;

import org.junit.jupiter.api.Test;
import org.xwiki.edit.EditorDescriptor;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultEditorDescriptorBuilder}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultEditorDescriptorBuilderTest
{
    @InjectMockComponents
    private DefaultEditorDescriptorBuilder builder;

    @MockComponent
    private ContextualLocalizationManager localization;

    @Test
    void buildFollowsTheCurrentLocale()
    {
        when(this.localization.getTranslationPlain("edit.editor.test.name")).thenReturn("Name", "Nom");
        when(this.localization.getTranslationPlain("edit.editor.test.description")).thenReturn("Text", "Texte");
        this.builder.setId("test").setIcon("pencil").setCategory("wysiwyg");

        EditorDescriptor english = this.builder.build();
        EditorDescriptor french = this.builder.build();

        assertEquals("Name", english.getName());
        assertEquals("Text", english.getDescription());
        assertEquals("Nom", french.getName());
        assertEquals("Texte", french.getDescription());
        assertEquals("test", french.getId());
        assertEquals("pencil", french.getIcon());
        assertEquals("wysiwyg", french.getCategory());
    }

    @Test
    void buildWithExplicitNameAndDescription()
    {
        when(this.localization.getTranslationPlain("edit.editor.test.name")).thenReturn("Translated");

        EditorDescriptor descriptor = this.builder.setId("test").setName("Test").setDescription("").build();

        assertEquals("Test", descriptor.getName());
        assertEquals("", descriptor.getDescription());
    }

    @Test
    void buildFallsBackOnTheIdWhenThereIsNoTranslation()
    {
        assertEquals("test", this.builder.setId("test").build().getName());
    }

    @Test
    void buildWithoutId()
    {
        assertEquals("The editor id is mandatory.",
            assertThrows(RuntimeException.class, () -> this.builder.build()).getMessage());
    }
}
