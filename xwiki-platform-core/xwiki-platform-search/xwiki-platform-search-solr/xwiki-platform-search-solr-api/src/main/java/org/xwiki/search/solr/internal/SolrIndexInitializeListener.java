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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.bridge.event.ApplicationReadyEvent;
import org.xwiki.bridge.event.WikiReadyEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.observation.EventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrIndexerException;
import org.xwiki.search.solr.internal.job.IndexVersionJobStarter;
import org.xwiki.search.solr.internal.job.IndexerRequest;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;
import org.xwiki.wiki.manager.WikiManagerException;

/**
 * Automatically start synchronization at startup.
 * 
 * @version $Id$
 * @since 5.1RC1
 */
@Component
@Named("solr.initializer")
@Singleton
public class SolrIndexInitializeListener implements EventListener
{
    /**
     * The events to listen to that trigger the index update.
     */
    private static final List<Event> EVENTS = Arrays.<Event> asList(new ApplicationReadyEvent(), new WikiReadyEvent());

    private static final List<String> REQUEST_DEFAULT_ID = Arrays.asList("solr", "indexer");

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

    /**
     * Lazily initialized to not initialize the job executor too early.
     */
    @Inject
    private Provider<IndexVersionJobStarter> indexVersionJobStarter;

    @Inject
    private SolrConfiguration configuration;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    private WikiDescriptorManager wikiDescriptorManager;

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
        SolrConfiguration.SynchronizeAtStartupMode startupMode = this.configuration.synchronizeAtStartupMode();

        try {
            WikiReference wikiReference = null;
            if (event instanceof ApplicationReadyEvent) {
                if (startupMode == SolrConfiguration.SynchronizeAtStartupMode.WIKI) {
                    // Startup of the application: start with the main wiki.
                    wikiReference = this.wikiDescriptorManager.getMainWikiDescriptor().getReference();
                }
            } else if (startupMode == SolrConfiguration.SynchronizeAtStartupMode.WIKI
                && event instanceof WikiReadyEvent wikiReadyEvent) {
                wikiReference = new WikiReference(wikiReadyEvent.getWikiId());
            } else {
                // The whole farm has already been handled at startup.
                return;
            }

            if (this.configuration.synchronizeAtStartup()) {
                synchronize(wikiReference);
            }

            // Update the entries indexed with an outdated index version, after the synchronization (same job group) so
            // that the documents modified while XWiki was stopped are indexed first. Unlike the synchronization, this
            // can't be disabled: it is how XWiki updates the index after a change of what it indexes, and it only
            // costs a query when there is nothing to update.
            this.indexVersionJobStarter.get().start(wikiReference != null ? wikiReference.getName() : null);
        } catch (SolrIndexerException | WikiManagerException e) {
            this.logger.error("Failed to start initial Solr index synchronization", e);
        }
    }

    private void synchronize(WikiReference wikiReference) throws SolrIndexerException
    {
        IndexerRequest request = new IndexerRequest();
        List<String> requestId = new ArrayList<>(REQUEST_DEFAULT_ID);
        if (wikiReference != null) {
            request.setRootReference(wikiReference);
            requestId.add(this.entityReferenceSerializer.serialize(wikiReference));
        }
        request.setId(requestId);

        // Remove invalid entries after the synchronization
        request.setCleanInvalid(true);

        this.solrIndexer.get().startIndex(request);
    }
}
