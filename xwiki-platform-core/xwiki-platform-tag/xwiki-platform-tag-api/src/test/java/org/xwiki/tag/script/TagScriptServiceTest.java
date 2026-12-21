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
package org.xwiki.tag.script;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.properties.ConverterManager;
import org.xwiki.query.Query;
import org.xwiki.query.QueryManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.plugin.XWikiPluginInterface;
import com.xpn.xwiki.plugin.tag.TagPlugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TagScriptService}.
 *
 * @version $Id$
 */
@ComponentTest
class TagScriptServiceTest
{
    private static final SpaceReference SANDBOX = new SpaceReference("xwiki", "Sandbox");

    private static final SpaceReference APOSTROPHE = new SpaceReference("xwiki", "O'Brien");

    @InjectMockComponents
    private TagScriptService tagScriptService;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    @MockComponent
    @Named("local")
    private EntityReferenceSerializer<String> localSerializer;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    @Named("tag")
    private Provider<XWikiPluginInterface> tagPluginProvider;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private ConverterManager converterManager;

    private final XWikiContext context = mock(XWikiContext.class);

    private final Query query = mock(Query.class);

    private final TagPlugin tagPlugin = mock(TagPlugin.class);

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.contextProvider.get()).thenReturn(this.context);
        when(this.context.getWikiId()).thenReturn("xwiki");
        when(this.tagPluginProvider.get()).thenReturn(this.tagPlugin);
        when(this.authorization.hasAccess(same(Right.VIEW), any())).thenReturn(true);
        when(this.localSerializer.serialize(SANDBOX)).thenReturn("Sandbox");
        when(this.localSerializer.serialize(APOSTROPHE)).thenReturn("O'Brien");
        when(this.queryManager.createQuery("select space.reference from XWikiSpace space where space.reference = :space",
            Query.HQL)).thenReturn(this.query);
    }

    @Test
    void getTagCount() throws Exception
    {
        Map<String, Integer> tagCount = Map.of("tag1", 2);
        when(this.tagPlugin.getTagCountForSpaces("'Sandbox','O''Brien'", this.context))
            .thenReturn(tagCount);

        assertEquals(tagCount, this.tagScriptService.getTagCount(List.of(SANDBOX, APOSTROPHE)));
    }

    @Test
    void getTagCountWithoutLocation() throws Exception
    {
        Map<String, Integer> tagCount = Map.of("tag1", 3);
        when(this.tagPlugin.getTagCountForSpaces("", this.context)).thenReturn(tagCount);

        assertEquals(tagCount, this.tagScriptService.getTagCount(List.of()));
    }

    @Test
    void getTagCountWithNullLocations() throws Exception
    {
        Map<String, Integer> tagCount = Map.of("tag1", 3);
        when(this.tagPlugin.getTagCountForSpaces("", this.context)).thenReturn(tagCount);

        assertEquals(tagCount, this.tagScriptService.getTagCount(null));
    }

    @Test
    void getTagCountWithNullLocation() throws Exception
    {
        Map<String, Integer> tagCount = Map.of("tag1", 2);
        when(this.tagPlugin.getTagCountForSpaces("'Sandbox'", this.context)).thenReturn(tagCount);

        assertEquals(tagCount, this.tagScriptService.getTagCount(Arrays.asList(SANDBOX, null)));
    }

    @Test
    void getTagCountWithLocationOfAnotherWiki() throws Exception
    {
        Map<String, Integer> tagCount = Map.of("tag1", 2);
        when(this.tagPlugin.getTagCountForSpaces("'Sandbox'", this.context)).thenReturn(tagCount);

        assertEquals(tagCount,
            this.tagScriptService.getTagCount(List.of(SANDBOX, new SpaceReference("subwiki", "Sandbox"))));
    }

    @Test
    void getTagCountWithOnlyLocationsOfAnotherWiki() throws Exception
    {
        assertEquals(Map.of(), this.tagScriptService.getTagCount(List.of(new SpaceReference("subwiki", "Sandbox"))));
        verify(this.tagPlugin, never()).getTagCountForSpaces(any(), any());
    }

    @Test
    void exists() throws Exception
    {
        when(this.query.execute()).thenReturn(List.of("O'Brien"));

        assertTrue(this.tagScriptService.exists(APOSTROPHE));
        verify(this.query).bindValue("space", "O'Brien");
        verify(this.query).setLimit(1);
    }

    @Test
    void existsInAnotherWiki() throws Exception
    {
        assertFalse(this.tagScriptService.exists(new SpaceReference("subwiki", "Sandbox")));
        verify(this.queryManager, never()).createQuery(any(), any());
    }

    @Test
    void existsWithoutViewRight() throws Exception
    {
        when(this.authorization.hasAccess(Right.VIEW, SANDBOX)).thenReturn(false);

        assertFalse(this.tagScriptService.exists(SANDBOX));
        verify(this.queryManager, never()).createQuery(any(), any());
    }

    @Test
    void existsWithNullLocation() throws Exception
    {
        assertFalse(this.tagScriptService.exists(null));
        verify(this.queryManager, never()).createQuery(any(), any());
    }

    @Test
    void serializeLocations()
    {
        List<SpaceReference> locations = List.of(SANDBOX, APOSTROPHE);
        when(this.converterManager.convert(String.class, locations)).thenReturn("xwiki:Sandbox,\"xwiki:O\\'Brien\"");

        assertEquals("xwiki:Sandbox,\"xwiki:O\\'Brien\"", this.tagScriptService.serializeLocations(locations));
    }

    @Test
    void existsWhenMissing() throws Exception
    {
        when(this.query.execute()).thenReturn(List.of());

        assertFalse(this.tagScriptService.exists(new SpaceReference("Missing", new WikiReference("xwiki"))));
    }
}
