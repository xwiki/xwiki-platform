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

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.xwiki.cache.CacheManager;
import org.xwiki.cache.config.CacheConfiguration;
import org.xwiki.cache.internal.MapCache;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.configuration.internal.WikiPreferencesConfigurationSource;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.EventListener;
import org.xwiki.observation.ObservationManager;
import org.xwiki.observation.event.Event;
import org.xwiki.observation.internal.DefaultObservationManager;
import org.xwiki.properties.ConverterManager;
import org.xwiki.rendering.async.AsyncContext;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;
import org.xwiki.search.solr.SolrIndexVersionContributor;
import org.xwiki.search.solr.internal.version.LocalesSolrIndexVersionContributor;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.event.XObjectEventGeneratorListener;
import com.xpn.xwiki.internal.mandatory.XWikiPreferencesDocumentInitializer;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Verify that {@link SolrIndexAvailableLocalesListener} notifies the change of the index version once the wiki
 * preferences configuration source returns the new locales.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
@ComponentList({
    DefaultObservationManager.class,
    LocalesSolrIndexVersionContributor.class,
    SolrIndexAvailableLocalesListener.class,
    WikiPreferencesConfigurationSource.class,
    XObjectEventGeneratorListener.class
})
class SolrIndexAvailableLocalesListenerPriorityTest
{
    private static final WikiReference WIKI = new WikiReference("wiki");

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    private CacheManager cacheManager;

    @MockComponent
    private ConverterManager converterManager;

    @MockComponent
    private AsyncContext asyncContext;

    @BeforeComponent
    void beforeComponent() throws Exception
    {
        when(this.cacheManager.createNewCache(any(CacheConfiguration.class))).thenAnswer(
            invocation -> new MapCache<>());
        when(this.converterManager.convert(any(Type.class), any())).thenAnswer(
            invocation -> invocation.getArgument(1));
    }

    private void saveLanguages(String languages) throws Exception
    {
        XWikiContext xcontext = this.oldcore.getXWikiContext();
        XWikiDocument document = this.oldcore.getSpyXWiki()
            .getDocument(new DocumentReference(WIKI.getName(), "XWiki", "XWikiPreferences"), xcontext).clone();
        BaseObject preferences =
            document.getXObject(XWikiPreferencesDocumentInitializer.LOCAL_REFERENCE, true, xcontext);
        preferences.setStringValue("languages", languages);
        this.oldcore.getSpyXWiki().saveDocument(document, xcontext);
    }

    @Test
    void notifyAfterConfigurationCacheCleanup() throws Exception
    {
        SolrIndexVersionContributor contributor = this.componentManager.getInstance(SolrIndexVersionContributor.class,
            LocalesSolrIndexVersionContributor.NAME);
        ObservationManager observationManager = this.oldcore.getObservationManager();
        // The configuration source registers its listener when it's initialized.
        this.componentManager.getInstance(ConfigurationSource.class, "wiki");

        // Listeners with the same priority are called in registration order, which isn't defined for components: use
        // the worst case, where the listener that clears the configuration cache is the last one.
        EventListener cacheCleaner = observationManager.getListener("configuration.document.wiki");
        observationManager.removeListener(cacheCleaner.getName());
        observationManager.addListener(cacheCleaner);

        this.oldcore.getXWikiContext().setWikiId(WIKI.getName());
        this.oldcore.notifyDocumentCreatedEvent(true);
        this.oldcore.notifyDocumentUpdatedEvent(true);
        saveLanguages("en");
        // Fill the configuration cache.
        assertEquals("en;en", contributor.getVersion(WIKI));

        List<String> versions = new ArrayList<>();
        observationManager.addListener(new AbstractEventListener("test", new SolrIndexVersionChangedEvent())
        {
            @Override
            public void onEvent(Event event, Object source, Object data)
            {
                versions.add(contributor.getVersion(WIKI));
            }
        });

        saveLanguages("en,fr");

        assertEquals(List.of("en;en,fr"), versions);
    }
}
