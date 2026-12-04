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
package org.xwiki.annotation.rest.internal;

import java.util.Locale;

import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AnnotationsRESTResource}, and the context set up by {@link AbstractAnnotationRESTResource}.
 *
 * @version $Id$
 */
@ComponentTest
class AnnotationsRESTResourceTest
{
    private static final DocumentReference PAGE_REFERENCE = new DocumentReference("wiki", "Space", "Page");

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @InjectMockComponents
    private AnnotationsRESTResource resource;

    private XWikiContext xcontext;

    private XWiki xwiki;

    private XWikiDocument defaultTranslation;

    @BeforeComponent
    void beforeComponent()
    {
        this.xcontext = new XWikiContext();
        this.xwiki = mock();
        this.xcontext.setWiki(this.xwiki);
        when(this.xcontextProvider.get()).thenReturn(this.xcontext);
    }

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.defaultTranslation = mock();
        when(this.xwiki.getDocument(PAGE_REFERENCE, this.xcontext)).thenReturn(this.defaultTranslation);
    }

    @Test
    void updateContextWithTheLocaleOfTheReference()
    {
        when(this.defaultTranslation.getRealLocale()).thenReturn(Locale.ENGLISH);

        this.resource.updateContext(new DocumentReference(PAGE_REFERENCE, Locale.FRENCH));

        assertEquals("wiki", this.xcontext.getWikiId());
        assertSame(this.defaultTranslation, this.xcontext.getDoc());
        assertEquals(Locale.FRENCH, this.xcontext.getLocale());
    }

    @Test
    void updateContextWithTheLocaleOfTheDefaultTranslation()
    {
        when(this.defaultTranslation.getRealLocale()).thenReturn(Locale.ENGLISH);

        this.resource.updateContext(PAGE_REFERENCE);

        assertSame(this.defaultTranslation, this.xcontext.getDoc());
        assertEquals(Locale.ENGLISH, this.xcontext.getLocale());
    }

    @Test
    void updateContextWithTheDefaultLocaleOfTheWiki()
    {
        when(this.defaultTranslation.getRealLocale()).thenReturn(Locale.ROOT);
        when(this.xwiki.getDefaultLocale(this.xcontext)).thenReturn(Locale.GERMAN);

        this.resource.updateContext(new DocumentReference(PAGE_REFERENCE, Locale.ROOT));

        assertSame(this.defaultTranslation, this.xcontext.getDoc());
        assertEquals(Locale.GERMAN, this.xcontext.getLocale());
    }
}
