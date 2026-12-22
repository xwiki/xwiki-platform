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
package org.xwiki.search.solr.internal.job;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutionException;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.client.solrj.util.ClientUtils;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrDocumentList;
import org.apache.solr.common.params.CursorMarkParams;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.InstantiationStrategy;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.job.AbstractJob;
import org.xwiki.job.DefaultJobStatus;
import org.xwiki.job.GroupedJob;
import org.xwiki.job.JobGroupPath;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.search.solr.internal.version.SolrIndexVersionManager;
import org.xwiki.store.StoreStoppedException;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;

/**
 * Indexes again the entries whose index version differs from the current index version of their wiki, or deletes them
 * when their entity doesn't exist anymore.
 * <p>
 * An entry only gets the current index version when it's indexed again, so the entries that are left when the job is
 * interrupted (e.g., because XWiki is stopped) are found again by the next execution.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@InstantiationStrategy(ComponentInstantiationStrategy.PER_LOOKUP)
@Named(IndexVersionJob.JOBTYPE)
public class IndexVersionJob extends AbstractJob<IndexVersionRequest, DefaultJobStatus<IndexVersionRequest>>
    implements GroupedJob
{
    /**
     * The id of the job.
     */
    public static final String JOBTYPE = "solr.indexversion";

    /**
     * The number of entries to queue before waiting for the indexer to process them.
     */
    static final int PAGE_SIZE = 1000;

    /**
     * Same group as {@link IndexerJob}, so the two never run at the same time.
     */
    private static final JobGroupPath GROUP = new JobGroupPath(List.of("solr", "indexer"));

    /**
     * The fields needed to resolve the reference of the entity of an entry.
     */
    private static final String[] FIELDS = {FieldUtils.ID, FieldUtils.TYPE, FieldUtils.WIKI, FieldUtils.SPACES,
        FieldUtils.NAME, FieldUtils.DOCUMENT_LOCALE, FieldUtils.FILENAME, FieldUtils.CLASS, FieldUtils.NUMBER,
        FieldUtils.PROPERTY_NAME};

    @Inject
    private SolrIndexer indexer;

    @Inject
    private SolrInstance solrInstance;

    @Inject
    private SolrIndexVersionManager versionManager;

    @Inject
    private EntityReferenceResolver<SolrDocument> solrEntityReferenceResolver;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    private WikiDescriptorManager wikiDescriptorManager;

    @Override
    public String getType()
    {
        return JOBTYPE;
    }

    @Override
    public JobGroupPath getGroupPath()
    {
        String wiki = getRequest().getWiki();
        if (wiki == null) {
            return GROUP;
        } else {
            // Same group as the synchronization of the wiki.
            return new JobGroupPath(this.entityReferenceSerializer.serialize(new WikiReference(wiki)), GROUP);
        }
    }

    @Override
    protected void runInternal() throws Exception
    {
        String requestedWiki = getRequest().getWiki();
        Collection<String> wikis =
            requestedWiki != null ? List.of(requestedWiki) : this.wikiDescriptorManager.getAllIds();

        this.progressManager.pushLevelProgress(wikis.size(), this);

        try {
            for (String wiki : wikis) {
                this.progressManager.startStep(this);
                boolean completed = updateWiki(wiki, this.versionManager.getIndexVersion(wiki));
                this.progressManager.endStep(this);

                if (!completed) {
                    break;
                }
            }
        } finally {
            this.progressManager.popLevelProgress(this);
        }
    }

    private boolean updateWiki(String wiki, String indexVersion)
        throws SolrServerException, IOException, InterruptedException, ExecutionException
    {
        if (indexVersion == null) {
            // Without the index version, there is no way to know which entries are outdated.
            this.logger.warn("The index version of wiki [{}] is unknown, its outdated Solr index entries will be "
                + "updated after the next change of the index version or restart.", wiki);

            return true;
        }

        return updateOutdatedEntries(wiki, indexVersion);
    }

    private boolean updateOutdatedEntries(String wiki, String indexVersion)
        throws SolrServerException, IOException, InterruptedException, ExecutionException
    {
        SolrQuery query = createQuery(wiki, indexVersion);

        String cursorMark = CursorMarkParams.CURSOR_MARK_START;
        long queued = 0;
        boolean hasMore = true;
        boolean indexerStopped = false;

        while (hasMore && !indexerStopped) {
            query.set(CursorMarkParams.CURSOR_MARK_PARAM, cursorMark);
            QueryResponse response = this.solrInstance.query(query);
            SolrDocumentList entries = response.getResults();

            if (cursorMark.equals(CursorMarkParams.CURSOR_MARK_START) && entries.getNumFound() > 0) {
                this.logger.info("Updating [{}] Solr index entries of wiki [{}] to the index version [{}].",
                    entries.getNumFound(), wiki, indexVersion);
            }

            int pageQueued = queue(entries);
            queued += pageQueued;

            // Don't fill the memory with the queued entries of a large wiki, and don't let the next wiki or the end of
            // the job overtake their indexing.
            if (pageQueued > 0) {
                indexerStopped = !waitForIndexing();
            }

            String nextCursorMark = response.getNextCursorMark();
            hasMore = !entries.isEmpty() && !nextCursorMark.equals(cursorMark) && !indexerStopped
                && !isIndexVersionChanged(wiki, indexVersion);
            cursorMark = nextCursorMark;
        }

        if (queued > 0) {
            this.logger.info("[{}] Solr index entries of wiki [{}] have been queued for update.", queued, wiki);
        }

        return !indexerStopped;
    }

    private boolean isIndexVersionChanged(String wiki, String indexVersion)
    {
        // The entries indexed in the meantime (e.g., by a full re-index) have the new index version, which the query
        // would match. The change of the index version started another job, which updates them for the new one.
        if (!indexVersion.equals(this.versionManager.getIndexVersion(wiki))) {
            this.logger.info("The index version of wiki [{}] changed, leaving the update of its Solr index entries to "
                + "the next job.", wiki);

            return true;
        }

        return false;
    }

    private SolrQuery createQuery(String wiki, String indexVersion)
    {
        SolrQuery query = new SolrQuery("*:*");
        query.addFilterQuery(FieldUtils.WIKI + ':' + ClientUtils.escapeQueryChars(wiki));
        if (indexVersion.isEmpty()) {
            // Without any part, entries don't get an index version.
            query.addFilterQuery(FieldUtils.INDEX_VERSION + ":*");
        } else {
            // Entries without index version (indexed before it was introduced) match too.
            query.addFilterQuery('-' + FieldUtils.INDEX_VERSION + ':' + ClientUtils.escapeQueryChars(indexVersion));
        }
        query.setFields(FIELDS);
        query.setRows(PAGE_SIZE);
        // A cursor needs a sort on the unique key. Since it continues after the last returned id, the entries that
        // get the current index version in the meantime don't make it skip other entries.
        query.setSort(FieldUtils.ID, SolrQuery.ORDER.asc);

        return query;
    }

    private int queue(SolrDocumentList entries)
    {
        int queued = 0;
        for (SolrDocument entry : entries) {
            if (queue(entry)) {
                queued++;
            }
        }

        return queued;
    }

    private boolean queue(SolrDocument entry)
    {
        String id = (String) entry.getFieldValue(FieldUtils.ID);

        EntityReference reference;
        try {
            reference = this.solrEntityReferenceResolver.resolve(entry, EntityType.DOCUMENT);
        } catch (Exception e) {
            // Keep the entry: an entry is only deleted when its entity is known not to exist.
            this.logger.warn("Failed to resolve the entity of the Solr index entry [{}]", id, e);

            return false;
        }

        this.indexer.refresh(reference, id);

        return true;
    }

    /**
     * @return {@code true} if the queued entries were processed, {@code false} if the indexer was stopped before
     */
    private boolean waitForIndexing() throws InterruptedException, ExecutionException
    {
        try {
            this.indexer.waitReady().get();

            return true;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof StoreStoppedException) {
                // XWiki is stopping: the remaining entries are found again at the next start.
                this.logger.info("The update of the Solr index entries was interrupted because the indexer stopped.");

                return false;
            }

            throw e;
        }
    }
}
