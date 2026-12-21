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
package org.xwiki.rest.internal.resources.pages;

import java.net.URI;
import java.util.List;

import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rest.model.jaxb.Tag;
import org.xwiki.rest.model.jaxb.Tags;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import com.xpn.xwiki.XWikiConstant;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.mandatory.TagClassDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.IntegerProperty;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.xwiki.security.authorization.Right.VIEW;

/**
 * Unit tests for {@link PageTagsResourceImpl}.
 *
 * @version $Id$
 */
@OldcoreTest
@ComponentList(TagClassDocumentInitializer.class)
@ReferenceComponentList
class PageTagsResourceImplTest
{
    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("xwiki", "space", "page");

    private static final DocumentReference TAG_CLASS = new DocumentReference("xwiki", "XWiki", "TagClass");

    @InjectMockComponents
    private PageTagsResourceImpl pageTagsResource;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @Mock
    private UriInfo uriInfo;

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.uriInfo.getBaseUri()).thenReturn(new URI("https://test/"));
        FieldUtils.writeField(this.pageTagsResource, "uriInfo", this.uriInfo, true);

        XWikiContext xcontext = this.oldcore.getXWikiContext();
        XWikiDocument document = new XWikiDocument(DOCUMENT_REFERENCE);
        BaseObject tagObject = document.newXObject(TAG_CLASS, xcontext);
        tagObject.setStringListValue(XWikiConstant.TAG_CLASS_PROP_TAGS, List.of("first", "second"));
        this.oldcore.getSpyXWiki().saveDocument(document, xcontext);
    }

    @Test
    void getPageTags() throws Exception
    {
        when(this.oldcore.getMockContextualAuthorizationManager().hasAccess(VIEW, DOCUMENT_REFERENCE))
            .thenReturn(true);

        Tags tags = this.pageTagsResource.getPageTags("xwiki", "space", "page");

        assertEquals(List.of("first", "second"), tags.getTags().stream().map(Tag::getName).toList());
        assertEquals("https://test/wikis/xwiki/tags/first", tags.getTags().get(0).getLinks().get(0).getHref());
    }

    @Test
    void getPageTagsWithoutViewRight()
    {
        when(this.oldcore.getMockContextualAuthorizationManager().hasAccess(VIEW, DOCUMENT_REFERENCE))
            .thenReturn(false);

        WebApplicationException exception = assertThrows(WebApplicationException.class,
            () -> this.pageTagsResource.getPageTags("xwiki", "space", "page"));

        assertEquals(401, exception.getResponse().getStatus());
    }

    @Test
    void getPageTagsWithoutValue() throws Exception
    {
        XWikiContext xcontext = this.oldcore.getXWikiContext();
        XWikiDocument document = this.oldcore.getSpyXWiki().getDocument(DOCUMENT_REFERENCE, xcontext);
        document.getXObject(TAG_CLASS).safeput(XWikiConstant.TAG_CLASS_PROP_TAGS, new IntegerProperty());
        this.oldcore.getSpyXWiki().saveDocument(document, xcontext);
        when(this.oldcore.getMockContextualAuthorizationManager().hasAccess(VIEW, DOCUMENT_REFERENCE))
            .thenReturn(true);

        assertEquals(List.of(), this.pageTagsResource.getPageTags("xwiki", "space", "page").getTags());
    }

    @Test
    void getPageTagsOfMissingPage() throws Exception
    {
        when(this.oldcore.getMockContextualAuthorizationManager()
            .hasAccess(VIEW, new DocumentReference("xwiki", "space", "missing"))).thenReturn(true);

        assertEquals(List.of(), this.pageTagsResource.getPageTags("xwiki", "space", "missing").getTags());
    }
}
