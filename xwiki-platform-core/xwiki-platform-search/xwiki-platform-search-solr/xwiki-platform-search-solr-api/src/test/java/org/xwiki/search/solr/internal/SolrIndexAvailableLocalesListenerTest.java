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
import org.xwiki.bridge.event.DocumentUpdatedEvent;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.ObservationManager;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.mockito.Mockito.verify;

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

    @Test
    void onPreferencesUpdated()
    {
        XWikiDocument preferences = new XWikiDocument(new DocumentReference("wiki", "XWiki", "XWikiPreferences"));

        this.listener.onEvent(new DocumentUpdatedEvent(), preferences, null);

        verify(this.observationManager).notify(new SolrIndexVersionChangedEvent("wiki"), null);
    }
}
