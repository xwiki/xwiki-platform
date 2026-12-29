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

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link IndexVersionRequest}.
 *
 * @version $Id$
 */
class IndexVersionRequestTest
{
    @Test
    void wiki()
    {
        IndexVersionRequest request = new IndexVersionRequest("wiki");

        assertEquals("wiki", request.getWiki());
        assertEquals(List.of("solr", "indexversion", "wiki"), request.getId());
    }

    @Test
    void allWikis()
    {
        IndexVersionRequest request = new IndexVersionRequest((String) null);

        assertNull(request.getWiki());
        assertEquals(List.of("solr", "indexversion"), request.getId());
    }

    @Test
    void copy()
    {
        IndexVersionRequest request = new IndexVersionRequest("wiki");

        IndexVersionRequest copy = new IndexVersionRequest(request);

        assertEquals("wiki", copy.getWiki());
        assertEquals(request, copy);
        assertEquals(new IndexVersionRequest("wiki"), request);
    }
}
