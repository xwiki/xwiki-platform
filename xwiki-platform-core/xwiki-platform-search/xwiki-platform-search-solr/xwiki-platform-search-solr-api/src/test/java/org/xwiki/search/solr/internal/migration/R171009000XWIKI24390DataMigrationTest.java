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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.store.migration.XWikiDBVersion;
import com.xpn.xwiki.store.migration.hibernate.HibernateDataMigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Validate {@link R171009000XWIKI24390DataMigration}.
 *
 * @version $Id$
 */
@ComponentTest
class R171009000XWIKI24390DataMigrationTest
{
    @InjectMockComponents(role = HibernateDataMigration.class)
    private R171009000XWIKI24390DataMigration dataMigration;

    @MockComponent
    private Execution execution;

    @MockComponent
    private SolrInstance solrInstance;

    private final XWikiContext context = mock(XWikiContext.class);

    @BeforeEach
    void setup()
    {
        ExecutionContext executionContext = new ExecutionContext();
        executionContext.setProperty("xwikicontext", this.context);
        when(this.execution.getContext()).thenReturn(executionContext);
        when(this.context.isMainWiki()).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({
        "161017000, true",
        "161018000, false",
        "161021000, false",
        "170000000, true",
        "171008000, true",
        "171009000, false",
        "171016000, false",
        "180000000, true",
        "180403000, true",
        "180404000, false",
        "180500000, false"
    })
    void shouldExecute(int startupVersion, boolean expected)
    {
        assertEquals(expected, this.dataMigration.shouldExecute(new XWikiDBVersion(startupVersion)));
    }

    @Test
    void shouldExecuteOnSubwiki()
    {
        when(this.context.isMainWiki()).thenReturn(false);

        assertFalse(this.dataMigration.shouldExecute(new XWikiDBVersion(161017000)));
    }
}
