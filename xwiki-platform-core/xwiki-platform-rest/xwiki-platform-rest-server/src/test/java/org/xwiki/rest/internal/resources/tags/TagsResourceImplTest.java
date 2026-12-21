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
package org.xwiki.rest.internal.resources.tags;

import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.rest.model.jaxb.Tag;
import org.xwiki.rest.model.jaxb.Tags;
import org.xwiki.security.SecurityConfiguration;
import org.xwiki.tag.internal.TagsSelector;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TagsResourceImpl}.
 *
 * @version $Id$
 */
@OldcoreTest
class TagsResourceImplTest
{
    @InjectMockComponents
    private TagsResourceImpl tagsResource;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private TagsSelector tagsSelector;

    @MockComponent
    private SecurityConfiguration securityConfiguration;

    @Mock
    private UriInfo uriInfo;

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.uriInfo.getBaseUri()).thenReturn(new URI("https://test/"));
        FieldUtils.writeField(this.tagsResource, "uriInfo", this.uriInfo, true);
        when(this.securityConfiguration.getQueryItemsLimit()).thenReturn(100);
    }

    @Test
    void getTags() throws Exception
    {
        AtomicReference<String> wikiId = new AtomicReference<>();
        when(this.tagsSelector.getAllTags(0, 100)).then(invocation -> {
            wikiId.set(this.oldcore.getXWikiContext().getWikiId());
            return List.of("first", "second");
        });

        Tags tags = this.tagsResource.getTags("subwiki", 0, null);

        assertEquals(List.of("first", "second"), tags.getTags().stream().map(Tag::getName).toList());
        assertEquals("https://test/wikis/subwiki/tags/first", tags.getTags().get(0).getLinks().get(0).getHref());
        // The tags are selected in the requested wiki, and the context wiki is restored afterwards.
        assertEquals("subwiki", wikiId.get());
        assertEquals("xwiki", this.oldcore.getXWikiContext().getWikiId());
    }

    @Test
    void getTagsWithPagination() throws Exception
    {
        when(this.tagsSelector.getAllTags(20, 10)).thenReturn(List.of("tag"));

        Tags tags = this.tagsResource.getTags("xwiki", 20, 10);

        assertEquals(List.of("tag"), tags.getTags().stream().map(Tag::getName).toList());
    }

    @Test
    void getTagsWithTooHighLimit()
    {
        WebApplicationException exception =
            assertThrows(WebApplicationException.class, () -> this.tagsResource.getTags("xwiki", 0, 101));

        assertEquals(400, exception.getResponse().getStatus());
        verifyNoInteractions(this.tagsSelector);
    }

    @Test
    void getTagsWithoutLimitConfigured() throws Exception
    {
        when(this.securityConfiguration.getQueryItemsLimit()).thenReturn(-1);
        when(this.tagsSelector.getAllTags(0, -1)).thenReturn(List.of("tag"));

        assertEquals(1, this.tagsResource.getTags("xwiki", null, null).getTags().size());
    }
}
