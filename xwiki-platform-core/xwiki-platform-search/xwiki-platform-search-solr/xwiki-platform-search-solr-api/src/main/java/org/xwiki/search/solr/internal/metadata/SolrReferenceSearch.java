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
package org.xwiki.search.solr.internal.metadata;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.params.CursorMarkParams;
import org.xwiki.search.solr.internal.api.FieldUtils;

/**
 * Search the references of all the entities matching a query of the search core, without loading all the results of
 * the query at once.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
final class SolrReferenceSearch
{
    /**
     * The number of results to load per query.
     */
    static final int ROWS = 1000;

    /**
     * Executes a query on the search core.
     */
    @FunctionalInterface
    interface QueryExecutor
    {
        /**
         * @param query the query to execute
         * @return the response of the query
         * @throws SolrServerException when failing to execute the query
         * @throws IOException when failing to communicate with Solr
         */
        QueryResponse query(SolrQuery query) throws SolrServerException, IOException;
    }

    private SolrReferenceSearch()
    {
        // Utility class.
    }

    /**
     * @param query the query matching the entities
     * @param executor executes the queries on the search core
     * @return the serialized references (with parameters) of the matching entities
     * @throws SolrServerException when failing to execute a query
     * @throws IOException when failing to communicate with Solr
     */
    static List<String> searchReferences(String query, QueryExecutor executor) throws SolrServerException, IOException
    {
        SolrQuery solrQuery = new SolrQuery(query);

        solrQuery.setRows(ROWS);
        // Set sorting based on the ID for cursor-based pagination to work.
        solrQuery.addSort(FieldUtils.ID, SolrQuery.ORDER.asc);
        solrQuery.set(CursorMarkParams.CURSOR_MARK_PARAM, CursorMarkParams.CURSOR_MARK_START);

        // Load only the field we need
        solrQuery.setFields(FieldUtils.REFERENCE);

        List<String> references = new ArrayList<>();
        QueryResponse response;
        do {
            response = executor.query(solrQuery);

            for (SolrDocument solrDocument : response.getResults()) {
                String reference = (String) solrDocument.getFieldValue(FieldUtils.REFERENCE);

                if (reference != null) {
                    references.add(reference);
                }
            }

            solrQuery.set(CursorMarkParams.CURSOR_MARK_PARAM, response.getNextCursorMark());
        } while (response.getResults().size() == ROWS);

        return references;
    }
}
