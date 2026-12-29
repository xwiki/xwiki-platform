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
package org.xwiki.search.solr.internal;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.bridge.event.DocumentCreatedEvent;
import org.xwiki.bridge.event.DocumentDeletedEvent;
import org.xwiki.bridge.event.DocumentUpdatedEvent;
import org.xwiki.bridge.event.WikiDeletedEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.mail.GeneralMailConfigurationUpdatedEvent;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.observation.EventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.search.solr.internal.api.SolrIndexer;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.event.AbstractAttachmentEvent;
import com.xpn.xwiki.internal.event.AttachmentAddedEvent;
import com.xpn.xwiki.internal.event.AttachmentDeletedEvent;
import com.xpn.xwiki.internal.event.AttachmentUpdatedEvent;
import com.xpn.xwiki.internal.event.EntityEvent;
import com.xpn.xwiki.internal.event.XObjectAddedEvent;
import com.xpn.xwiki.internal.event.XObjectDeletedEvent;
import com.xpn.xwiki.internal.event.XObjectPropertyAddedEvent;
import com.xpn.xwiki.internal.event.XObjectPropertyDeletedEvent;
import com.xpn.xwiki.internal.event.XObjectPropertyUpdatedEvent;
import com.xpn.xwiki.internal.event.XObjectUpdatedEvent;

/**
 * Event listener that monitors changes in the wiki and updates the Solr index accordingly.
 * 
 * @version $Id$
 * @since 5.1M2
 */
@Component
@Named("solr.update")
@Singleton
public class SolrIndexEventListener implements EventListener
{
    /**
     * The events to listen to that trigger the index update.
     */
    private static final List<Event> EVENTS = Arrays.<Event> asList(new DocumentUpdatedEvent(),
        new DocumentCreatedEvent(), new DocumentDeletedEvent(), new AttachmentAddedEvent(),
        new AttachmentDeletedEvent(), new AttachmentUpdatedEvent(), new XObjectAddedEvent(), new XObjectDeletedEvent(),
        new XObjectUpdatedEvent(), new XObjectPropertyAddedEvent(), new XObjectPropertyDeletedEvent(),
        new XObjectPropertyUpdatedEvent(), new WikiDeletedEvent(), new GeneralMailConfigurationUpdatedEvent());

    /**
     * Logging framework.
     */
    @Inject
    protected Logger logger;

    /**
     * The solr index.
     * <p>
     * Lazily initialize the {@link SolrIndexer} to not initialize it too early.
     */
    @Inject
    private Provider<SolrIndexer> solrIndexer;

    @Inject
    private StartupSynchronizationStatus startupSynchronizationStatus;

    @Override
    public List<Event> getEvents()
    {
        return EVENTS;
    }

    @Override
    public String getName()
    {
        return this.getClass().getName();
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        try {
            if (event instanceof DocumentUpdatedEvent) {
                XWikiDocument document = (XWikiDocument) source;
                if (Locale.ROOT.equals(document.getLocale())) {
                    // Index all the translations of a document when its default translation has been updated because
                    // the default translation holds meta data shared by all translations (attachments, objects).
                    indexTranslations(document, (XWikiContext) data);
                } else {
                    // Index only the updated translation.
                    this.solrIndexer.get().index(document.getDocumentReferenceWithLocale(), false);
                }
            } else if (event instanceof DocumentCreatedEvent) {
                XWikiDocument document = (XWikiDocument) source;

                // Always re-index all the translations of a document when a document is created.
                // If a new translation is added to a document, we need to re-index the parent locales. This could be
                // optimized a bit by reindexing only the parent locales, but that would always include objects and
                // attachments anyway.
                // When the default translation is created, then there could also be existing translations that need
                // to be re-indexed as indexing operations before that failed due to the missing default translation.
                // This second case can happen during extension installations.
                indexTranslations(document, (XWikiContext) data);
            } else if (event instanceof DocumentDeletedEvent) {
                XWikiDocument document = ((XWikiDocument) source).getOriginalDocument();

                this.solrIndexer.get().delete(document.getDocumentReferenceWithLocale(), false);
            } else if (event instanceof AttachmentUpdatedEvent || event instanceof AttachmentAddedEvent) {
                XWikiDocument document = (XWikiDocument) source;
                String fileName = ((AbstractAttachmentEvent) event).getName();
                XWikiAttachment attachment = document.getAttachment(fileName);

                this.solrIndexer.get().index(attachment.getReference(), false);
            } else if (event instanceof AttachmentDeletedEvent) {
                XWikiDocument document = ((XWikiDocument) source).getOriginalDocument();
                String fileName = ((AbstractAttachmentEvent) event).getName();
                XWikiAttachment attachment = document.getAttachment(fileName);

                this.solrIndexer.get().delete(attachment.getReference(), false);
            } else if (event instanceof XObjectUpdatedEvent || event instanceof XObjectAddedEvent) {
                EntityEvent entityEvent = (EntityEvent) event;

                this.solrIndexer.get().index(entityEvent.getReference(), false);
            } else if (event instanceof XObjectDeletedEvent) {
                EntityEvent entityEvent = (EntityEvent) event;

                this.solrIndexer.get().delete(entityEvent.getReference(), false);
            } else if (event instanceof XObjectPropertyUpdatedEvent || event instanceof XObjectPropertyAddedEvent) {
                EntityEvent entityEvent = (EntityEvent) event;

                this.solrIndexer.get().index(entityEvent.getReference(), false);
            } else if (event instanceof XObjectPropertyDeletedEvent) {
                EntityEvent entityEvent = (EntityEvent) event;

                this.solrIndexer.get().delete(entityEvent.getReference(), false);
            } else if (event instanceof WikiDeletedEvent) {
                String wikiName = (String) source;
                WikiReference wikiReference = new WikiReference(wikiName);

                this.solrIndexer.get().delete(wikiReference, false);
            } else if (event instanceof GeneralMailConfigurationUpdatedEvent) {
                // Refresh the index when the mail configuration is changed because the mail configuration is used to
                // decide if emails shall be indexed or not.
                if (source instanceof String sourceString) {
                    this.solrIndexer.get().index(new WikiReference(sourceString), true);
                } else {
                    this.solrIndexer.get().index(null, true);
                }
            }
        } catch (Exception e) {
            // Build the String on purpose: log arguments are kept as objects in the captured LogEvent and
            // XStream-serialized into the job log (see SafeMessageConverter in xwiki-commons), and the source is
            // an arbitrary object whose graph would be written out and read back as null if it cannot be resolved.
            this.logger.error("Failed to handle event [{}] with source [{}]", event, String.valueOf(source), e);
        }
    }

    /**
     * Helper method to index all the translations of a document. We don't rely on the {@code recurse} parameter of the
     * {@link SolrIndexer#index(org.xwiki.model.reference.EntityReference, boolean)} because we want to update only the
     * {@code type=DOCUMENT} rows from the Solr index. The attachment and object rows are updated separately when the
     * corresponding events are fired. The exception is when the document is still going to be compared with the index by
     * the synchronization executed at startup.
     * 
     * @param document the document whose translations need to be indexed
     * @param xcontext the XWiki context
     */
    private void indexTranslations(XWikiDocument document, XWikiContext xcontext)
    {
        SolrIndexer indexer = this.solrIndexer.get();

        DocumentReference documentReferenceWithoutLocale = document.getDocumentReference();

        if (this.startupSynchronizationStatus.isPending(documentReferenceWithoutLocale.getWikiReference())) {
            // The synchronization will skip this document if it's already in the index with the right version, so it
            // must be fully indexed: some of its attachments and objects might be missing from the index, and those
            // which are not modified don't trigger any event.
            this.solrIndexer.get().index(documentReferenceWithoutLocale, true);

            return;
        }

        // Index the default translation.
        indexer.index(documentReferenceWithoutLocale, false);

        try {
            // Index the rest of the available translations.
            document.getTranslationLocales(xcontext)
                .forEach(locale -> indexer.index(new DocumentReference(documentReferenceWithoutLocale, locale), false));
        } catch (XWikiException e) {
            this.logger.warn("Failed to index the translations of [{}]. Root cause is [{}].",
                documentReferenceWithoutLocale, ExceptionUtils.getRootCauseMessage(e));
        }
    }
}
