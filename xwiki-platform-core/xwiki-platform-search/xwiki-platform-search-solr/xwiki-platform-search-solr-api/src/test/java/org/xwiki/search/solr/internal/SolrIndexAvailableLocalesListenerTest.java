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

import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.event.XObjectAddedEvent;
import com.xpn.xwiki.internal.event.XObjectDeletedEvent;
import com.xpn.xwiki.internal.event.XObjectUpdatedEvent;
import com.xpn.xwiki.internal.mandatory.XWikiPreferencesDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SolrIndexAvailableLocalesListener}.
 *
 * @version $Id$
 */
@ComponentTest
class SolrIndexAvailableLocalesListenerTest
{
    @MockComponent
    private ObservationManager observationManager;

    @InjectMockComponents
    private SolrIndexAvailableLocalesListener listener;

    private static final DocumentReference PREFERENCES_REFERENCE =
        new DocumentReference("wiki", "XWiki", "XWikiPreferences");

    private boolean isListeningTo(DocumentReference document, String className)
    {
        ObjectReference object = new ObjectReference("wiki:XWiki." + className + "[0]", document);

        return this.listener.getEvents().stream().anyMatch(event -> event.matches(new XObjectUpdatedEvent(object)));
    }

    @Test
    void listenOnlyToWikiPreferences()
    {
        assertTrue(isListeningTo(PREFERENCES_REFERENCE, "XWikiPreferences"));
        assertFalse(isListeningTo(PREFERENCES_REFERENCE, "XWikiRights"));
        // The preferences of a space use the same class.
        assertFalse(isListeningTo(new DocumentReference("wiki", "XWiki", "WebPreferences"), "XWikiPreferences"));
        assertFalse(isListeningTo(new DocumentReference("wiki", "Space", "XWikiPreferences"), "XWikiPreferences"));
    }

    @Test
    void onLocalesUpdated()
    {
        XWikiDocument original = mockPreferences(null, "en", "en");
        XWikiDocument document = mockPreferences(original, "en", "en,fr");

        this.listener.onEvent(new XObjectUpdatedEvent(), document, null);

        verify(this.observationManager).notify(new SolrIndexVersionChangedEvent("wiki"), null);
    }

    @Test
    void onDefaultLocaleUpdated()
    {
        XWikiDocument original = mockPreferences(null, "en", "en,fr");
        XWikiDocument document = mockPreferences(original, "fr", "en,fr");

        this.listener.onEvent(new XObjectUpdatedEvent(), document, null);

        verify(this.observationManager).notify(new SolrIndexVersionChangedEvent("wiki"), null);
    }

    @Test
    void onOtherPreferenceUpdated()
    {
        XWikiDocument original = mockPreferences(null, "en", "en,fr");
        XWikiDocument document = mockPreferences(original, "en", "en,fr");

        this.listener.onEvent(new XObjectUpdatedEvent(), document, null);

        verifyNoInteractions(this.observationManager);
    }

    @Test
    void onPreferencesCreated()
    {
        XWikiDocument original = mock();
        XWikiDocument document = mockPreferences(original, "en", "en,fr");

        this.listener.onEvent(new XObjectAddedEvent(), document, null);

        verify(this.observationManager).notify(new SolrIndexVersionChangedEvent("wiki"), null);
    }

    @Test
    void onPreferencesDeleted()
    {
        XWikiDocument original = mockPreferences(null, "en", "en,fr");
        XWikiDocument document = mock();
        when(document.getDocumentReference()).thenReturn(PREFERENCES_REFERENCE);
        when(document.getOriginalDocument()).thenReturn(original);

        this.listener.onEvent(new XObjectDeletedEvent(), document, null);

        verify(this.observationManager).notify(new SolrIndexVersionChangedEvent("wiki"), null);
    }

    private XWikiDocument mockPreferences(XWikiDocument original, String defaultLanguage, String languages)
    {
        BaseObject preferences = mock();
        when(preferences.getStringValue("default_language")).thenReturn(defaultLanguage);
        when(preferences.getStringValue("languages")).thenReturn(languages);

        XWikiDocument document = mock();
        when(document.getDocumentReference()).thenReturn(PREFERENCES_REFERENCE);
        when(document.getXObject(XWikiPreferencesDocumentInitializer.LOCAL_REFERENCE)).thenReturn(preferences);
        when(document.getOriginalDocument()).thenReturn(original);

        return document;
    }
}
