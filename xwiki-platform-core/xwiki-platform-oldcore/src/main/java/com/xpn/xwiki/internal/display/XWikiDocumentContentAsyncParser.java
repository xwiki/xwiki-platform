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

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.bridge.DocumentModelBridge;
import org.xwiki.component.annotation.Component;
import org.xwiki.display.internal.DocumentContentAsyncParser;
import org.xwiki.rendering.async.internal.AsyncProperties;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.mandatory.AbstractAsyncClassDocumentInitializer;
import com.xpn.xwiki.internal.mandatory.DocumentAsyncClassDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;

/**
 * Implementation of {@link DocumentContentAsyncParser} for {@link XWikiDocument} instances.
 * 
 * @version $Id$
 * @since 11.8RC1
 */
@Component
@Singleton
public class XWikiDocumentContentAsyncParser implements DocumentContentAsyncParser
{
    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private Logger logger;

    @Override
    public AsyncProperties getAsyncProperties(DocumentModelBridge document)
    {
        // The result of unsaved changes, such as a preview, must not be cached for the readers of the saved document,
        // nor replaced by its cached result.
        if (document instanceof XWikiDocument xdocument && !xdocument.isContentDirty()
            && !xdocument.isMetaDataDirty()) {
            BaseObject asyncObject = getAsyncObject(xdocument);
            if (asyncObject != null) {
                boolean asyncAllowed =
                    asyncObject.getIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_ENABLED) == 1;
                boolean cacheAllowed =
                    asyncObject.getIntValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_CACHED) == 1;

                Set<String> contextElements;
                if (asyncAllowed || cacheAllowed) {
                    contextElements = new HashSet<>(
                        asyncObject.getListValue(AbstractAsyncClassDocumentInitializer.XPROPERTY_ASYNC_CONTEXT));
                } else {
                    contextElements = null;
                }

                return new AsyncProperties(asyncAllowed, cacheAllowed, contextElements);
            }
        }

        return new AsyncProperties();
    }

    private BaseObject getAsyncObject(XWikiDocument document)
    {
        XWikiDocument defaultDocument = document;

        // The objects of a page are only stored in its default translation.
        if (!Locale.ROOT.equals(document.getLocale())) {
            XWikiContext xcontext = this.xcontextProvider.get();
            try {
                defaultDocument = xcontext.getWiki().getDocument(document.getDocumentReference(), xcontext);
            } catch (XWikiException e) {
                this.logger.warn("Failed to load the default translation of [{}] to get its asynchronous rendering"
                    + " configuration, rendering it synchronously and without cache. Root cause is [{}].",
                    document.getDocumentReferenceWithLocale(), ExceptionUtils.getRootCauseMessage(e));
            }
        }

        return defaultDocument.getXObject(DocumentAsyncClassDocumentInitializer.CLASS_REFERENCE);
    }
}
