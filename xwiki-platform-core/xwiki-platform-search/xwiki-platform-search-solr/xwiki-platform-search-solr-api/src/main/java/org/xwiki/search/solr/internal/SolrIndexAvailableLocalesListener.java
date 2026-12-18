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

import java.util.List;
import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.bridge.event.DocumentCreatedEvent;
import org.xwiki.bridge.event.DocumentDeletedEvent;
import org.xwiki.bridge.event.DocumentUpdatedEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.EventListener;
import org.xwiki.observation.ObservationManager;
import org.xwiki.observation.event.Event;
import org.xwiki.observation.event.filter.RegexEventFilter;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.mandatory.XWikiPreferencesDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;

/**
 * Update the indexed entries when the locales of a wiki change.
 * <p>
 * The locales are part of the index version (see {@code LocalesSolrIndexVersionContributor}), so this listener only
 * notifies that the index version of the wiki changed when its locale preferences change: the entries are then indexed
 * again in the background.
 * 
 * @version $Id$
 * @since 5.1RC1
 */
@Component
@Named("solr.availablelocales")
@Singleton
public class SolrIndexAvailableLocalesListener implements EventListener
{
    /**
     * The regex used to match preferences documents.
     */
    private static final String PREFERENCEDOCUMENT_REGEX = ".*:XWiki.XWikiPreferences";

    /**
     * The events to listen to that trigger the index update.
     */
    private static final List<Event> EVENTS = List.of(
        new DocumentUpdatedEvent(new RegexEventFilter(PREFERENCEDOCUMENT_REGEX)),
        new DocumentCreatedEvent(new RegexEventFilter(PREFERENCEDOCUMENT_REGEX)),
        new DocumentDeletedEvent(new RegexEventFilter(PREFERENCEDOCUMENT_REGEX))
    );

    /**
     * The preferences that {@link XWiki#getDefaultLocale(com.xpn.xwiki.XWikiContext)} and
     * {@link XWiki#getAvailableLocales(com.xpn.xwiki.XWikiContext)} read.
     */
    private static final List<String> LOCALE_PROPERTIES = List.of("default_language", "languages");

    @Inject
    private ObservationManager observationManager;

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
        XWikiDocument document = (XWikiDocument) source;

        if (localesChanged(document, document.getOriginalDocument())) {
            DocumentReference documentReference = document.getDocumentReference();
            this.observationManager.notify(
                new SolrIndexVersionChangedEvent(documentReference.getWikiReference().getName()), null);
        }
    }

    private boolean localesChanged(XWikiDocument document, XWikiDocument originalDocument)
    {
        return LOCALE_PROPERTIES.stream().anyMatch(
            property -> !Objects.equals(getPreference(document, property), getPreference(originalDocument, property)));
    }

    private String getPreference(XWikiDocument document, String property)
    {
        BaseObject preferences =
            document != null ? document.getXObject(XWikiPreferencesDocumentInitializer.LOCAL_REFERENCE) : null;

        return preferences != null ? preferences.getStringValue(property) : null;
    }
}
