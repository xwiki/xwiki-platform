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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Named;

import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.InstantiationStrategy;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.QueryManager;
import org.xwiki.search.solr.internal.job.AbstractDocumentIterator.DocumentIteratorEntry;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;
import org.xwiki.wiki.manager.WikiManagerException;

/**
 * Iterates the documents from the XWiki database.
 * 
 * @version $Id$
 * @since 5.4.5
 */
@Component
@InstantiationStrategy(ComponentInstantiationStrategy.PER_LOOKUP)
@Named("database")
public class DatabaseDocumentIterator extends AbstractDocumentIterator<DocumentIteratorEntry>
{
    /**
     * The current index in the list of {@link #results}.
     */
    private int index;

    /**
     * A 'page' of results taken from the database.
     */
    private List<Object[]> results = Collections.emptyList();

    /**
     * Used to get the list of available wikis.
     */
    @Inject
    private WikiDescriptorManager wikiDescriptorManager;

    /**
     * Iterates over the available wikis.
     */
    private Iterator<String> wikisIterator;

    /**
     * The wiki that is currently being iterated.
     */
    private String wiki;

    /**
     * The wikis which could not be read.
     */
    private final Set<WikiReference> unreadableWikis = new HashSet<>();

    @Inject
    private Logger logger;

    /**
     * The offset in the current wiki.
     */
    private int offset;

    /**
     * Used to query the underlying storage.
     */
    @Inject
    private QueryManager queryManager;

    @Inject
    @Named("explicit")
    private EntityReferenceResolver<String> explicitEntityReferenceResolver;

    @Inject
    @Named("local")
    private EntityReferenceSerializer<String> localEntityReferenceSerializer;

    /**
     * The query used to fetch the documents from the database.
     */
    private Query query;

    /**
     * The query used to count the documents from the database.
     */
    private Query countQuery;

    /**
     * The query filter used to count the documents from the database.
     */
    @Inject
    @Named("count")
    private QueryFilter countFilter;

    @Override
    public boolean hasNext()
    {
        return getResults().size() > this.index;
    }

    @Override
    public Pair<DocumentReference, DocumentIteratorEntry> next()
    {
        List<Object[]> currentResults = getResults();

        // Make sure there is indeed a next element
        if (currentResults.size() <= this.index) {
            throw new NoSuchElementException("No more element");
        }

        // Get current element
        Object[] result = currentResults.get(index++);

        String version = (String) result[3];
        long docId = (long) result[4];

        return new ImmutablePair<>(getDocumentReference(result),
            new DocumentIteratorEntry(new WikiReference(this.wiki), docId, version));
    }

    private DocumentReference getDocumentReference(Object[] result)
    {
        try {
            return resolveDocumentReference(result);
        } catch (RuntimeException e) {
            this.logger.warn("Skipping an invalid document in the database of the wiki [{}]"
                + " (space: [{}], name: [{}], locale: [{}], id: [{}]). Root cause is [{}].", this.wiki, result[0],
                result[1], result[2], result[4], ExceptionUtils.getRootCauseMessage(e));

            return null;
        }
    }

    private DocumentReference resolveDocumentReference(Object[] result)
    {
        String localSpaceReference = (String) result[0];
        String name = (String) result[1];
        String locale = (String) result[2];
        SpaceReference spaceReference = new SpaceReference(this.explicitEntityReferenceResolver
            .resolve(localSpaceReference, EntityType.SPACE, new WikiReference(wiki)));
        DocumentReference documentReference = new DocumentReference(name, spaceReference);
        if (!StringUtils.isEmpty(locale)) {
            documentReference = new DocumentReference(documentReference, LocaleUtils.toLocale(locale));
        }

        return documentReference;
    }

    @Override
    public long size()
    {
        long size = 0;

        try {
            getQuery();

            for (String wikiName : getWikis()) {
                size += getSize(wikiName);
            }
        } catch (QueryException e) {
            throw new IllegalStateException("Failed to count the documents.", e);
        }

        return size;
    }

    @Override
    public Set<WikiReference> getUnreadableWikis()
    {
        return Collections.unmodifiableSet(this.unreadableWikis);
    }

    private long getSize(String wikiName) throws QueryException
    {
        try {
            return (long) this.countQuery.setWiki(wikiName).execute().get(0);
        } catch (QueryException e) {
            onUnreadableWiki(wikiName, e);

            return 0;
        }
    }

    /**
     * A wiki which cannot be read should not prevent iterating over the documents of the other wikis.
     */
    private void onUnreadableWiki(String wikiName, QueryException e) throws QueryException
    {
        if (this.rootReference != null) {
            // There is no other wiki.
            throw e;
        }

        this.logger.error("Failed to get the documents of the wiki [{}], skipping it.", wikiName, e);
        this.unreadableWikis.add(new WikiReference(wikiName));
    }

    /**
     * The current 'page' of results. If the current page has been fully iterated then a new page is fetched
     * automatically.
     * 
     * @return the current 'page' of results taken from the database
     */
    private List<Object[]> getResults()
    {
        if (index >= results.size()) {
            if (wiki == null) {
                wiki = getNextWiki();
            }
            while (wiki != null) {
                fetchNextResults();
                if (results.size() > 0) {
                    break;
                }
                wiki = getNextWiki();
                offset = 0;
            }
            index = 0;
        }
        return results;
    }

    /**
     * Fetches the next 'page' of results from the database.
     */
    private void fetchNextResults()
    {
        try {
            // We use basic pagination (absolute offset) because we don't expect the database to change too much while
            // the synchronization takes place. Also, the database is used as the reference store, meaning that we
            // update the Solr index to match the database, not the other way around.
            results = getDocuments(getQuery());
            offset += getLimit();
        } catch (QueryException e) {
            throw new IllegalStateException("Failed to query the database.", e);
        }
    }

    private List<Object[]> getDocuments(Query documentQuery) throws QueryException
    {
        try {
            return documentQuery.setWiki(wiki).setOffset(offset).execute();
        } catch (QueryException e) {
            onUnreadableWiki(wiki, e);

            // Move to the next wiki.
            return Collections.emptyList();
        }
    }

    /**
     * @return the query used to fetch the documents from the database
     * @throws QueryException if creating the query fails
     */
    private Query getQuery() throws QueryException
    {
        if (query == null) {
            String select = "select doc.space, doc.name, doc.language, doc.version, doc.id from XWikiDocument doc";
            // This iterator must have the same order as the SolrDocumentIterator, otherwise the synchronization fails.
            String orderBy = " order by doc.id asc";

            EntityReference spaceReference = null;
            EntityReference documentReference = null;
            if (rootReference != null) {
                spaceReference = rootReference.extractReference(EntityType.SPACE);
                documentReference = rootReference.extractReference(EntityType.DOCUMENT);
            }

            String whereClause = "";
            if (spaceReference != null) {
                whereClause += " where doc.space = :space";
                if (documentReference != null) {
                    whereClause += " and doc.name = :name";
                }
            }

            query = queryManager.createQuery(select + whereClause + orderBy, Query.HQL).setLimit(getLimit());
            countQuery = queryManager.createQuery(whereClause, Query.HQL).addFilter(countFilter);

            if (spaceReference != null) {
                bindValue("space", this.localEntityReferenceSerializer.serialize(spaceReference));
                if (documentReference != null) {
                    bindValue("name", documentReference.getName());
                }
            }
        }
        return query;
    }

    /**
     * The two queries have the same where clause, so they need the same values.
     */
    private void bindValue(String name, String value)
    {
        this.query.bindValue(name, value);
        this.countQuery.bindValue(name, value);
    }

    /**
     * @return the next wiki, in alphabetical order
     */
    private String getNextWiki()
    {
        if (wikisIterator == null) {
            List<String> wikis = getWikis();
            wikis.removeIf(wikiName -> this.unreadableWikis.contains(new WikiReference(wikiName)));
            Collections.sort(wikis);
            wikisIterator = wikis.iterator();
        }
        return wikisIterator.hasNext() ? wikisIterator.next() : null;
    }

    /**
     * If the root entity is not specified then all the available wikis are returned. Otherwise only the wiki
     * corresponding to the root entity is returned.
     * 
     * @return the list of wikis to iterate
     */
    private List<String> getWikis()
    {
        if (rootReference == null) {
            List<String> wikis;
            try {
                wikis = new ArrayList<>(wikiDescriptorManager.getAllIds());
            } catch (WikiManagerException e) {
                throw new IllegalStateException("Failed to get the list of available wikis.", e);
            }

            return wikis;
        } else {
            return new ArrayList<>(List.of(rootReference.extractReference(EntityType.WIKI).getName()));
        }
    }
}
