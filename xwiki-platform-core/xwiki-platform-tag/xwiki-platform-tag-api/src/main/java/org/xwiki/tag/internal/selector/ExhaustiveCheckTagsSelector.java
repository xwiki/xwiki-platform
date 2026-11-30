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
package org.xwiki.tag.internal.selector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.tag.internal.TagException;
import org.xwiki.tag.internal.TagsSelector;

import static java.lang.String.CASE_INSENSITIVE_ORDER;
import static org.xwiki.security.authorization.Right.VIEW;

/**
 * Implementation of {@link TagsSelector} where all the elements are checked for view rights before being returned.
 *
 * @version $Id$
 * @since 15.0RC1
 * @since 14.4.8
 * @since 14.10.4
 */
@Component
@Named(ExhaustiveCheckTagsSelector.HINT)
@Singleton
public class ExhaustiveCheckTagsSelector extends AbstractTagsSelector
{
    /**
     * Hint for this component.
     */
    public static final String HINT = "exhaustive";

    /**
     * The maximum number of (tag, document) pairs loaded at once when listing the tags. The batches start small to
     * avoid loading more rows than needed for the requested tags, and grow up to this size to keep the number of
     * queries low when many documents can't be viewed, as each query needs to sort all the tagged documents again.
     */
    private static final int MAX_BATCH_SIZE = 10000;

    // Ordering by the lower case variant first sorts the tags ignoring their case, like String#CASE_INSENSITIVE_ORDER,
    // and it needs to be selected as databases require the ordered expressions to be part of the selected ones in a
    // distinct query.
    private static final String ALL_TAGS_SELECT = "select distinct lower(item), item, doc.fullName "
        + "from XWikiDocument as doc, BaseObject as obj, DBStringListProperty as prop join prop.list item "
        + "where obj.name=doc.fullName "
        + "and obj.className='XWiki.TagClass' "
        + "and obj.id=prop.id.id "
        + "and prop.id.name='tags' ";

    private static final String ALL_TAGS_ORDER = "order by lower(item), item, doc.fullName";

    // Each batch starts after the last row of the previous one. As this row-value comparison can't be written in HQL
    // in a portable way, it is expanded. The documents of the last tag are skipped entirely when it has already been
    // accepted, to avoid loading them just to discard them.
    private static final String AFTER_TAG =
        "and (lower(item) > :lowerTag or (lower(item) = :lowerTag and item > :tag)) ";

    private static final String AFTER_DOCUMENT = "and (lower(item) > :lowerTag or (lower(item) = :lowerTag "
        + "and (item > :tag or (item = :tag and doc.fullName > :fullName)))) ";

    private static final String LOWER_TAG_PARAMETER = "lowerTag";

    private static final String TAG_PARAMETER = "tag";

    private static final String FULL_NAME_PARAMETER = "fullName";

    /**
     * Collects the viewable tags of the rows read in the order of the query, skipping the first {@code offset} ones.
     */
    private final class ViewableTagsCollector
    {
        private final int offset;

        private final int limit;

        private final List<String> tags = new ArrayList<>();

        // The same document usually carries several tags, so remember the result of its right check to avoid
        // performing it again for each of them.
        private final Map<String, Boolean> viewableDocuments = new HashMap<>();

        private int skippedTags;

        private String acceptedTag;

        private Object[] lastRow;

        ViewableTagsCollector(int offset, int limit)
        {
            this.offset = offset;
            this.limit = limit;
        }

        /**
         * @param row the next row of the query, with the lower case tag, the tag and the document
         * @return {@code true} once the requested number of tags has been collected
         */
        boolean add(Object[] row)
        {
            this.lastRow = row;
            String tag = (String) row[1];
            // Since the rows are sorted by tag, once a tag has been found on a viewable document there is no point in
            // checking the rights of the remaining documents carrying it.
            if (Objects.equals(this.acceptedTag, tag) || !isViewable((String) row[2])) {
                return false;
            }

            this.acceptedTag = tag;
            if (this.skippedTags < this.offset) {
                this.skippedTags++;
                return false;
            }

            this.tags.add(tag);
            return this.limit > 0 && this.tags.size() >= this.limit;
        }

        private boolean isViewable(String documentReference)
        {
            return this.viewableDocuments.computeIfAbsent(documentReference,
                reference -> contextualAuthorizationManager.hasAccess(VIEW,
                    stringDocumentReferenceResolver.resolve(reference)));
        }

        Object[] getLastRow()
        {
            return this.lastRow;
        }

        boolean isLastTagAccepted()
        {
            return Objects.equals(this.acceptedTag, this.lastRow[1]);
        }

        List<String> getTags()
        {
            return this.tags;
        }
    }

    @Override
    public List<String> getAllTags() throws TagException
    {
        return getAllTags(0, -1);
    }

    @Override
    public List<String> getAllTags(int offset, int limit) throws TagException
    {
        if (limit == 0 || isViewDeniedToGuest()) {
            return new ArrayList<>();
        }

        // The rows are ordered by tag so that the documents of a tag can be skipped as soon as one of them is
        // viewable, which keeps the number of right checks close to the number of tags instead of the number of
        // tagged documents. They are read in batches so that only the documents up to the last requested tag are
        // loaded and checked instead of all the tagged documents of the wiki.
        ViewableTagsCollector collector = new ViewableTagsCollector(offset, limit);
        int batchSize = getInitialBatchSize(offset, limit);
        boolean lastBatch = false;
        while (!lastBatch) {
            List<Object[]> rows = getBatch(collector, batchSize);
            for (Object[] row : rows) {
                if (collector.add(row)) {
                    return collector.getTags();
                }
            }
            lastBatch = rows.size() < batchSize;
            batchSize = Math.min(batchSize * 2, MAX_BATCH_SIZE);
        }

        return collector.getTags();
    }

    private int getInitialBatchSize(int offset, int limit)
    {
        if (limit < 0) {
            return MAX_BATCH_SIZE;
        }

        // Each requested tag needs at least one row, and some more are loaded as some documents might not be viewable
        // or carry a tag that has already been accepted.
        return (int) Math.min(2L * ((long) offset + limit), MAX_BATCH_SIZE);
    }

    private List<Object[]> getBatch(ViewableTagsCollector collector, int batchSize) throws TagException
    {
        Object[] lastRow = collector.getLastRow();
        String hql = ALL_TAGS_SELECT;
        if (lastRow != null) {
            hql += collector.isLastTagAccepted() ? AFTER_TAG : AFTER_DOCUMENT;
        }
        hql += ALL_TAGS_ORDER;

        try {
            Query query = this.contextProvider.get()
                .getWiki()
                .getStore()
                .getQueryManager()
                .createQuery(hql, Query.HQL)
                .addFilter(this.hiddenDocumentQueryFilter)
                .setLimit(batchSize);
            if (lastRow != null) {
                query.bindValue(LOWER_TAG_PARAMETER, lastRow[0]).bindValue(TAG_PARAMETER, lastRow[1]);
                if (!collector.isLastTagAccepted()) {
                    query.bindValue(FULL_NAME_PARAMETER, lastRow[2]);
                }
            }
            return query.execute();
        } catch (QueryException e) {
            throw new TagException(String.format("Failed to get all tags for query [%s]", hql), e);
        }
    }

    @Override
    public Map<String, Integer> getTagCountForQuery(String fromHql, String whereHql, List<?> parameterValues)
        throws TagException
    {
        return getTagsFromViewableDocuments(fromHql, whereHql, parameterValues);
    }

    @Override
    public Map<String, Integer> getTagCountForQuery(String fromHql, String whereHql, Map<String, ?> parameters)
        throws TagException
    {
        return getTagsFromViewableDocuments(fromHql, whereHql, parameters);
    }

    private Map<String, Integer> getTagsFromViewableDocuments(String fromHql, String whereHql, Object parameters)
        throws TagException
    {
        if (isViewDeniedToGuest()) {
            return new TreeMap<>(CASE_INSENSITIVE_ORDER);
        }

        String from =
            "select distinct doc.fullName as fullName, elements(prop.list) from XWikiDocument as doc, "
                + "BaseObject as tagobject, DBStringListProperty as prop";
        String where = " where tagobject.name=doc.fullName and tagobject.className='XWiki.TagClass' and "
            + "tagobject.id=prop.id.id and prop.id.name='tags' and doc.translation=0";

        // If at least one of the fragments is passed, the query should be matching XWiki documents
        if (!StringUtils.isBlank(fromHql) || !StringUtils.isBlank(whereHql)) {
            from += fromHql;
        }
        if (!StringUtils.isBlank(whereHql)) {
            where += " and " + whereHql;
        }

        String hql = from + where + " order by fullName";

        try {
            Query query = this.contextProvider.get()
                .getWiki()
                .getStore()
                .getQueryManager()
                .createQuery(hql, Query.HQL)
                .addFilter(this.hiddenDocumentQueryFilter);
            if (parameters != null) {
                if (parameters instanceof Map) {
                    query.bindValues((Map) parameters);
                } else {
                    query.bindValues((List) parameters);
                }
            }

            return computeCountsFromQuery(query.execute());
        } catch (QueryException e) {
            throw new TagException(
                String.format("Failed to get tag count for query [%s], with parameters [%s]", hql, parameters), e);
        }
    }

    private Map<String, Integer> computeCountsFromQuery(List<Object[]> results)
    {
        Map<String, Integer> counts = new TreeMap<>(CASE_INSENSITIVE_ORDER);
        String previousDoc = null;
        boolean previousDocViewRight = false;
        for (Object[] cols : results) {
            String documentReferenceStr = (String) cols[0];
            // Since the documents are sorted by their document reference, we know that we have to re-compute the 
            // rights only for the first result, or when we pass to the next document reference.
            if (!Objects.equals(previousDoc, documentReferenceStr)) {
                DocumentReference documentReference =
                    this.stringDocumentReferenceResolver.resolve(documentReferenceStr);
                previousDocViewRight = this.contextualAuthorizationManager.hasAccess(VIEW, documentReference);
                previousDoc = documentReferenceStr;
            }
            if (previousDocViewRight) {
                counts.compute((String) cols[1], (s, count) -> count == null ? 1 : count + 1);
            }
        }
        return counts;
    }
}
