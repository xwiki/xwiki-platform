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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrDocumentList;
import org.apache.solr.common.params.CommonParams;
import org.apache.solr.common.params.CursorMarkParams;
import org.junit.jupiter.api.Test;
import org.xwiki.search.solr.internal.api.FieldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SolrReferenceSearch}.
 *
 * @version $Id$
 */
class SolrReferenceSearchTest
{
    private QueryResponse response(int start, int size, String nextCursorMark)
    {
        SolrDocumentList results = new SolrDocumentList();
        for (int i = start; i < start + size; i++) {
            SolrDocument solrDocument = new SolrDocument();
            solrDocument.setField(FieldUtils.REFERENCE, "document:wiki:Space.Page" + i);
            results.add(solrDocument);
        }
        // A result without reference is ignored.
        results.add(new SolrDocument());

        QueryResponse response = mock();
        when(response.getResults()).thenReturn(results);
        when(response.getNextCursorMark()).thenReturn(nextCursorMark);

        return response;
    }

    @Test
    void searchReferences() throws Exception
    {
        // A full page, then a last one with less results.
        Iterator<QueryResponse> responses =
            List.of(response(0, SolrReferenceSearch.ROWS - 1, "cursor1"), response(SolrReferenceSearch.ROWS - 1, 2,
                "cursor2")).iterator();
        List<String> queries = new ArrayList<>();
        List<String> cursorMarks = new ArrayList<>();

        List<String> references = SolrReferenceSearch.searchReferences("links:value", query -> {
            queries.add(query.get(CommonParams.Q));
            cursorMarks.add(query.get(CursorMarkParams.CURSOR_MARK_PARAM));
            assertEquals(FieldUtils.REFERENCE, query.getFields());
            return responses.next();
        });

        assertEquals(SolrReferenceSearch.ROWS + 1, references.size());
        assertEquals("document:wiki:Space.Page0", references.get(0));
        assertEquals("document:wiki:Space.Page" + SolrReferenceSearch.ROWS, references.get(SolrReferenceSearch.ROWS));
        assertEquals(List.of("links:value", "links:value"), queries);
        // The second page starts where the first one ended.
        assertEquals(List.of(CursorMarkParams.CURSOR_MARK_START, "cursor1"), cursorMarks);
    }
}
