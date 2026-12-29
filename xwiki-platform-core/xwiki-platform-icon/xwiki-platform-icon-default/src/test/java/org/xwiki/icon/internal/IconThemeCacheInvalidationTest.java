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
package org.xwiki.icon.internal;

import org.junit.jupiter.api.Test;
import org.xwiki.bridge.event.DocumentDeletedEvent;
import org.xwiki.bridge.event.DocumentUpdatedEvent;
import org.xwiki.cache.CacheFactory;
import org.xwiki.cache.CacheManager;
import org.xwiki.cache.internal.MapCache;
import org.xwiki.icon.IconSet;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Validate that {@link IconThemeListener} keeps {@link DefaultIconSetCache} up to date, with real documents.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
class IconThemeCacheInvalidationTest
{
    private static final DocumentReference THEME_REFERENCE = new DocumentReference("wiki", "Sandbox", "MyIconTheme");

    private static final LocalDocumentReference THEME_CLASS =
        new LocalDocumentReference("IconThemesCode", "IconThemeClass");

    @MockComponent
    private CacheManager cacheManager;

    @InjectMockComponents
    private DefaultIconSetCache iconSetCache;

    @InjectMockComponents
    private IconThemeListener listener;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @BeforeComponent
    void setUpCache() throws Exception
    {
        CacheFactory cacheFactory = mock();
        when(this.cacheManager.getCacheFactory()).thenReturn(cacheFactory);
        when(cacheFactory.newCache(any())).thenReturn(new MapCache<>());
    }

    @Test
    void deletedIconThemeIsNoLongerCachedByName() throws Exception
    {
        XWikiDocument themeDocument = new XWikiDocument(THEME_REFERENCE);
        BaseObject themeObject = themeDocument.newXObject(THEME_CLASS, this.oldcore.getXWikiContext());
        themeObject.setStringValue("name", "MyTheme");
        this.iconSetCache.put("MyTheme", "wiki", new IconSet("MyTheme"));

        // XWiki sends an empty document when a page is deleted. The deleted page is its original document.
        XWikiDocument emptyDocument = new XWikiDocument(THEME_REFERENCE);
        emptyDocument.setOriginalDocument(themeDocument);
        this.listener.onEvent(new DocumentDeletedEvent(THEME_REFERENCE), emptyDocument,
            this.oldcore.getXWikiContext());

        assertNull(this.iconSetCache.get("MyTheme", "wiki"),
            "The icon theme [MyTheme] is still in the cache after its page was deleted.");
    }

    @Test
    void deletedIconThemeIsNoLongerCachedByReference() throws Exception
    {
        this.iconSetCache.put(THEME_REFERENCE, new IconSet("MyTheme"));

        delete(createThemeDocument("MyTheme"));

        assertNull(this.iconSetCache.get(THEME_REFERENCE));
    }

    @Test
    void deletedIconThemeIsNoLongerCachedByAnyOfItsNames() throws Exception
    {
        XWikiDocument themeDocument = createThemeDocument("MyTheme");
        addThemeObject(themeDocument, "OtherName");
        this.iconSetCache.put("OtherName", "wiki", new IconSet("OtherName"));

        delete(themeDocument);

        assertNull(this.iconSetCache.get("OtherName", "wiki"));
    }

    @Test
    void renamedIconThemeIsNoLongerCachedByItsOldName() throws Exception
    {
        XWikiDocument oldDocument = createThemeDocument("MyTheme");
        XWikiDocument newDocument = oldDocument.clone();
        newDocument.getXObject(THEME_CLASS).setStringValue("name", "NewName");
        this.iconSetCache.put("MyTheme", "wiki", new IconSet("MyTheme"));

        update(oldDocument, newDocument);

        assertNull(this.iconSetCache.get("MyTheme", "wiki"));
    }

    @Test
    void iconThemeIsNoLongerCachedWhenItsObjectIsRemoved() throws Exception
    {
        XWikiDocument oldDocument = createThemeDocument("MyTheme");
        XWikiDocument newDocument = oldDocument.clone();
        newDocument.removeXObject(newDocument.getXObject(THEME_CLASS));
        this.iconSetCache.put("MyTheme", "wiki", new IconSet("MyTheme"));

        update(oldDocument, newDocument);

        assertNull(this.iconSetCache.get("MyTheme", "wiki"));
    }

    @Test
    void iconThemeIsNoLongerCachedWhenItsContentIsUpdated() throws Exception
    {
        XWikiDocument oldDocument = createThemeDocument("MyTheme");
        XWikiDocument newDocument = oldDocument.clone();
        newDocument.setContent("home = house");
        this.iconSetCache.put("MyTheme", "wiki", new IconSet("MyTheme"));

        update(oldDocument, newDocument);

        assertNull(this.iconSetCache.get("MyTheme", "wiki"));
    }

    @Test
    void iconThemeIsStillCachedWhenAnotherPageIsDeleted()
    {
        IconSet iconSet = new IconSet("MyTheme");
        this.iconSetCache.put("MyTheme", "wiki", iconSet);

        delete(new XWikiDocument(new DocumentReference("wiki", "Sandbox", "OtherPage")));

        assertSame(iconSet, this.iconSetCache.get("MyTheme", "wiki"));
    }

    private XWikiDocument createThemeDocument(String name) throws Exception
    {
        XWikiDocument document = new XWikiDocument(THEME_REFERENCE);
        addThemeObject(document, name);
        return document;
    }

    private void addThemeObject(XWikiDocument document, String name) throws Exception
    {
        document.newXObject(THEME_CLASS, this.oldcore.getXWikiContext()).setStringValue("name", name);
    }

    private void delete(XWikiDocument document)
    {
        XWikiDocument emptyDocument = new XWikiDocument(document.getDocumentReference());
        emptyDocument.setOriginalDocument(document);
        this.listener.onEvent(new DocumentDeletedEvent(document.getDocumentReference()), emptyDocument,
            this.oldcore.getXWikiContext());
    }

    private void update(XWikiDocument oldDocument, XWikiDocument newDocument)
    {
        newDocument.setOriginalDocument(oldDocument);
        this.listener.onEvent(new DocumentUpdatedEvent(newDocument.getDocumentReference()), newDocument,
            this.oldcore.getXWikiContext());
    }
}
