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

import org.junit.jupiter.api.Test;
import org.xwiki.link.LinkException;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.PageReference;
import org.xwiki.search.solr.Solr;
import org.xwiki.search.solr.internal.SolrClientInstance;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultLinkStore}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultLinkStoreTest
{
    @InjectMockComponents
    private DefaultLinkStore linkStore;

    @MockComponent
    private Solr solr;

    @Test
    void resolveLinkedEntitiesWhenSearchCoreIsMissing() throws Exception
    {
        when(this.solr.getCore(SolrClientInstance.CORE_NAME)).thenReturn(null);

        DocumentReference reference = new DocumentReference("wiki", "Space", "Page");
        LinkException exception =
            assertThrows(LinkException.class, () -> this.linkStore.resolveLinkedEntities(reference));

        assertEquals("Failed to load the Solr document for the reference [wiki:Space.Page] (id [null])",
            exception.getMessage());
        assertEquals("The Solr search core is not available", exception.getCause().getMessage());
    }

    @Test
    void resolveBackLinkedEntitiesWhenSearchCoreIsMissing() throws Exception
    {
        when(this.solr.getCore(SolrClientInstance.CORE_NAME)).thenReturn(null);

        PageReference reference = new PageReference("wiki", "Space", "Page");
        LinkException exception =
            assertThrows(LinkException.class, () -> this.linkStore.resolveBackLinkedEntities(reference));

        assertEquals("Failed to search Solr for the backlinks of an entity", exception.getMessage());
        assertEquals("The Solr search core is not available", exception.getCause().getMessage());
    }
}
