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
package org.xwiki.search.solr.internal.api;

import org.xwiki.component.annotation.Role;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.search.solr.internal.job.IndexVersionJob;
import org.xwiki.search.solr.internal.job.IndexerJob;
import org.xwiki.search.solr.internal.job.IndexerRequest;
import org.xwiki.store.ReadyIndicator;

/**
 * Component that accepts XWiki {@link EntityReference}s to be indexed or deleted from the index if they exist. The
 * references are expanded hierarchically, in the sense that all references beneath it will be processed as well. This
 * is done to try to ensure consistency of the index.
 * 
 * @version $Id$
 * @since 5.1M2
 */
@Role
public interface SolrIndexer
{
    /**
     * Add an entity to the queue of entities to index.
     * <p>
     * Null reference means the whole farm.
     * 
     * @param reference the entity's reference.
     * @param recurse indicate if children entities should be indexed too
     */
    void index(EntityReference reference, boolean recurse);

    /**
     * Add an entity to the queue of entities to delete.
     * <p>
     * Null reference means the whole farm.
     * 
     * @param reference the entity's reference.
     * @param recurse indicate if children entities should be removed too
     */
    void delete(EntityReference reference, boolean recurse);

    /**
     * Add an index entry to the queue of entries to index again: its entity is indexed again (without its children) if
     * it still exists, otherwise the entry is deleted.
     *
     * @param reference the reference of the entity of the entry
     * @param id the identifier of the entry, deleted when the entity doesn't exist anymore or when it is now indexed
     *            under another identifier
     * @since 19.0.0RC1
     */
    void refresh(EntityReference reference, String id);

    /**
     * @return the number of element in the index/delete queue
     */
    int getQueueSize();

    /**
     * Start an indexing with specific criteria.
     * 
     * @param request the request to configure the indexing
     * @return the created job to follow the progress
     * @throws SolrIndexerException when failing to create the job
     */
    IndexerJob startIndex(IndexerRequest request) throws SolrIndexerException;

    /**
     * Start the update of the entries whose index version differs from the current one of their wiki.
     * <p>
     * No job is created when a job that also covers the wiki is still waiting to run, since it reads the index versions
     * only once it runs.
     *
     * @param wiki the identifier of the wiki whose entries to update, {@code null} for all wikis
     * @return the job to follow the progress, created or still waiting to run
     * @throws SolrIndexerException when failing to create the job
     * @since 19.0.0RC1
     */
    IndexVersionJob startIndexVersionUpdate(String wiki) throws SolrIndexerException;

    /**
     * @return a ready indicator that indicates if all requests that have been submitted before it have been completed
     * @since 16.9.0RC1
     */
    ReadyIndicator waitReady();
}
