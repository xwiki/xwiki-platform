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
package org.xwiki.search.solr.internal.version;

import java.util.Collection;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.bridge.event.ApplicationReadyEvent;
import org.xwiki.bridge.event.WikiDeletedEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.event.ComponentDescriptorAddedEvent;
import org.xwiki.component.event.ComponentDescriptorRemovedEvent;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;
import org.xwiki.search.solr.SolrIndexVersionContributor;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrIndexerException;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;
import org.xwiki.wiki.manager.WikiManagerException;

/**
 * Computes the index version again when it may have changed, and starts the update of the entries indexed with a
 * different index version when it did.
 * <p>
 * The entries are also updated at startup, after the synchronization of the index with the database (see
 * {@code SolrIndexInitializeListener}), so the changes before the application is ready are ignored.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(SolrIndexVersionListener.NAME)
@Singleton
public class SolrIndexVersionListener extends AbstractEventListener
{
    /**
     * The name of the listener.
     */
    public static final String NAME = "solr.indexversion";

    @Inject
    private SolrIndexVersionManager versionManager;

    /**
     * Lazily initialize the {@link SolrIndexer} to not initialize it too early.
     */
    @Inject
    private Provider<SolrIndexer> solrIndexer;

    @Inject
    private WikiDescriptorManager wikiDescriptorManager;

    @Inject
    private Logger logger;

    private volatile boolean ready;

    /**
     * Default constructor.
     */
    public SolrIndexVersionListener()
    {
        super(NAME, new ApplicationReadyEvent(), new SolrIndexVersionChangedEvent(), new WikiDeletedEvent(),
            new ComponentDescriptorAddedEvent(SolrIndexVersionContributor.class),
            new ComponentDescriptorRemovedEvent(SolrIndexVersionContributor.class));
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        if (event instanceof ApplicationReadyEvent) {
            this.ready = true;
        } else if (event instanceof WikiDeletedEvent wikiDeletedEvent) {
            this.versionManager.forget(wikiDeletedEvent.getWikiId());
        } else if (this.ready) {
            String wiki = event instanceof SolrIndexVersionChangedEvent versionEvent ? versionEvent.getWiki() : null;

            try {
                for (String changedWiki : wiki != null ? List.of(wiki) : getWikis()) {
                    if (this.versionManager.refresh(changedWiki)) {
                        this.solrIndexer.get().startIndexVersionUpdate(changedWiki);
                    }
                }
            } catch (SolrIndexerException | WikiManagerException e) {
                this.logger.error("Failed to update the Solr index after a change of the index version", e);
            }
        }
    }

    private Collection<String> getWikis() throws WikiManagerException
    {
        return this.wikiDescriptorManager.getAllIds();
    }
}
