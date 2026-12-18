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
package org.xwiki.search.solr.internal.search;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.xwiki.search.solr.SolrUtils;
import org.xwiki.search.solr.XWikiSolrCore;
import org.xwiki.search.solr.internal.SolrSchemaUtils;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link V190000000SearchCoreMigration}.
 *
 * @version $Id$
 */
@ComponentTest
class V190000000SearchCoreMigrationTest
{
    @InjectMockComponents
    private V190000000SearchCoreMigration migration;

    @MockComponent
    private SolrSchemaUtils solrSchema;

    @MockComponent
    private SolrUtils solrUtils;

    @Test
    void getVersion()
    {
        assertEquals(190000000, this.migration.getVersion());
    }

    @Test
    void migrate() throws Exception
    {
        XWikiSolrCore core = mock();
        when(this.solrSchema.getFields(core, false)).thenReturn(Map.of());

        this.migration.migrate(core);

        verify(this.solrSchema).setField(core, FieldUtils.LINKS_EXISTENCE, "string", false, "indexed", true, "stored",
            false, "multiValued", true);
    }

    @Test
    void migrateWhenFieldExists() throws Exception
    {
        XWikiSolrCore core = mock();
        when(this.solrSchema.getFields(core, false)).thenReturn(Map.of(FieldUtils.LINKS_EXISTENCE, Map.of()));

        this.migration.migrate(core);

        verify(this.solrSchema, never()).setField(any(), anyString(), anyString(), anyBoolean(), any(Object[].class));
    }
}
