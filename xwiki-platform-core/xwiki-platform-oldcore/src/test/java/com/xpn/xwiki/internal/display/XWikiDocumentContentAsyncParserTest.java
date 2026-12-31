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
package com.xpn.xwiki.internal.display;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.async.internal.AsyncProperties;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.mandatory.AbstractAsyncClassDocumentInitializer;
import com.xpn.xwiki.internal.mandatory.DocumentAsyncClassDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

/**
 * Unit tests for {@link XWikiDocumentContentAsyncParser}.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
class XWikiDocumentContentAsyncParserTest
{
    private static final DocumentReference REFERENCE = new DocumentReference("wiki", "Space", "Page");

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @InjectMockComponents
    private XWikiDocumentContentAsyncParser parser;

    @Test
    void getAsyncPropertiesOfTranslation() throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();

        XWikiDocument defaultDocument = new XWikiDocument(REFERENCE);
        defaultDocument.setDefaultLocale(Locale.ENGLISH);
        BaseObject asyncObject =
            defaultDocument.newXObject(DocumentAsyncClassDocumentInitializer.CLASS_REFERENCE, context);
        asyncObject.setIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_ENABLED, 1);
        asyncObject.setIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_CACHED, 1);
        asyncObject.setStringListValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_CONTEXT,
            List.of("doc.reference", "user"));
        this.oldcore.getSpyXWiki().saveDocument(defaultDocument, context);

        XWikiDocument frenchDocument = new XWikiDocument(REFERENCE, Locale.FRENCH);
        frenchDocument.setDefaultLocale(Locale.ENGLISH);
        this.oldcore.getSpyXWiki().saveDocument(frenchDocument, context);

        assertAsyncProperties("default translation",
            this.oldcore.getSpyXWiki().getDocument(REFERENCE, context));
        assertAsyncProperties("French translation",
            this.oldcore.getSpyXWiki().getDocument(new DocumentReference(REFERENCE, Locale.FRENCH), context));
    }

    @Test
    void getAsyncPropertiesOfTranslationWithoutConfiguration() throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();
        this.oldcore.getSpyXWiki().saveDocument(new XWikiDocument(REFERENCE), context);

        XWikiDocument frenchDocument = new XWikiDocument(REFERENCE, Locale.FRENCH);
        frenchDocument.setContentDirty(false);
        frenchDocument.setMetaDataDirty(false);

        AsyncProperties properties = this.parser.getAsyncProperties(frenchDocument);

        assertFalse(properties.isCacheAllowed());
        assertFalse(properties.isAsyncAllowed());
    }

    @Test
    void getAsyncPropertiesOfTranslationWhenTheDefaultTranslationCannotBeLoaded() throws Exception
    {
        XWikiDocument frenchDocument = new XWikiDocument(REFERENCE, Locale.FRENCH);
        frenchDocument.setContentDirty(false);
        frenchDocument.setMetaDataDirty(false);
        doThrow(new XWikiException("Database error", null)).when(this.oldcore.getSpyXWiki())
            .getDocument(eq(REFERENCE), any(XWikiContext.class));

        AsyncProperties properties = this.parser.getAsyncProperties(frenchDocument);

        assertFalse(properties.isCacheAllowed());
        assertFalse(properties.isAsyncAllowed());
        assertEquals("Failed to load the default translation of [wiki:Space.Page(fr)] to get its asynchronous"
            + " rendering configuration, rendering it synchronously and without cache. Root cause is"
            + " [XWikiException: Error number 0 in 0: Database error].", this.logCapture.getMessage(0));
    }

    @Test
    void getAsyncPropertiesOfUnsavedChanges() throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();
        XWikiDocument defaultDocument = new XWikiDocument(REFERENCE);
        defaultDocument.newXObject(DocumentAsyncClassDocumentInitializer.CLASS_REFERENCE, context)
            .setIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_CACHED, 1);
        this.oldcore.getSpyXWiki().saveDocument(defaultDocument, context);
        this.oldcore.getSpyXWiki().saveDocument(new XWikiDocument(REFERENCE, Locale.FRENCH), context);

        XWikiDocument savedDocument = this.oldcore.getSpyXWiki().getDocument(REFERENCE, context);
        assertCacheOnlyAllowedWhenSaved(savedDocument);
        assertCacheOnlyAllowedWhenSaved(
            this.oldcore.getSpyXWiki().getDocument(new DocumentReference(REFERENCE, Locale.FRENCH), context));

        // Changing only an object does not modify the content.
        XWikiDocument otherObject = savedDocument.clone();
        otherObject.getXObject(DocumentAsyncClassDocumentInitializer.CLASS_REFERENCE)
            .setIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_ENABLED, 1);
        assertFalse(this.parser.getAsyncProperties(otherObject).isCacheAllowed());
    }

    private void assertCacheOnlyAllowedWhenSaved(XWikiDocument savedDocument)
    {
        assertTrue(this.parser.getAsyncProperties(savedDocument).isCacheAllowed());

        XWikiDocument otherTitle = savedDocument.clone();
        otherTitle.setTitle("unsaved");
        assertFalse(this.parser.getAsyncProperties(otherTitle).isCacheAllowed());

        XWikiDocument otherContent = savedDocument.clone();
        otherContent.setContent("unsaved");
        assertFalse(this.parser.getAsyncProperties(otherContent).isCacheAllowed());
    }

    private void assertAsyncProperties(String label, XWikiDocument document)
    {
        AsyncProperties properties = this.parser.getAsyncProperties(document);

        assertTrue(properties.isCacheAllowed(),
            "The page enables the cache, but it is disabled for its " + label);
        assertTrue(properties.isAsyncAllowed(),
            "The page enables the asynchronous rendering, but it is disabled for its " + label);
        assertEquals(Set.of("doc.reference", "user"), properties.getContextElements(),
            "Wrong context elements for the " + label);
    }
}
