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
package org.xwiki.search.solr.internal.migration;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.store.migration.DataMigrationException;
import com.xpn.xwiki.store.migration.XWikiDBVersion;
import com.xpn.xwiki.store.migration.hibernate.HibernateDataMigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link R190000000XWIKI17933DataMigration}.
 *
 * @version $Id$
 */
@ComponentTest
class R190000000XWIKI17933DataMigrationTest
{
    @InjectMockComponents(role = HibernateDataMigration.class)
    private R190000000XWIKI17933DataMigration migration;

    @MockComponent
    private SolrInstance solrInstance;

    @MockComponent
    private Execution execution;

    private XWikiContext xcontext;

    @BeforeEach
    void beforeEach()
    {
        this.xcontext = mock();
        ExecutionContext executionContext = new ExecutionContext();
        executionContext.setProperty(XWikiContext.EXECUTIONCONTEXT_KEY, this.xcontext);
        when(this.execution.getContext()).thenReturn(executionContext);
    }

    @Test
    void getVersion()
    {
        assertEquals(0, new XWikiDBVersion(190000000).compareTo(this.migration.getVersion()));
    }

    @Test
    void shouldExecute()
    {
        XWikiDBVersion startupVersion = new XWikiDBVersion(181000000);

        // The search core is shared between all the wikis.
        when(this.xcontext.isMainWiki()).thenReturn(true);
        assertTrue(this.migration.shouldExecute(startupVersion));

        when(this.xcontext.isMainWiki()).thenReturn(false);
        assertFalse(this.migration.shouldExecute(startupVersion));
    }

    @Test
    void migrate() throws Exception
    {
        this.migration.migrate();

        // Remove the documents with links, so that the synchronization with the database indexes them again.
        verify(this.solrInstance).deleteByQuery("links:[* TO *]");
        verify(this.solrInstance).commit();
    }

    @Test
    void migrateWhenSolrFails() throws Exception
    {
        IOException cause = new IOException("Solr failure");
        doThrow(cause).when(this.solrInstance).deleteByQuery("links:[* TO *]");

        DataMigrationException exception = assertThrows(DataMigrationException.class, this.migration::migrate);

        assertEquals("Error while performing Solr query to remove the documents with links", exception.getMessage());
        assertSame(cause, exception.getCause());
    }
}
