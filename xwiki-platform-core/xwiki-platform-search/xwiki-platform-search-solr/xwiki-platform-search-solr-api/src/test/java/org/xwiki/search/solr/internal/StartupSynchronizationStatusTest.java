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
package org.xwiki.search.solr.internal;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.api.SolrConfiguration.SynchronizeAtStartupMode;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link StartupSynchronizationStatus}.
 *
 * @version $Id$
 */
@ComponentTest
class StartupSynchronizationStatusTest
{
    private static final WikiReference WIKI1 = new WikiReference("wiki1");

    private static final WikiReference WIKI2 = new WikiReference("wiki2");

    @MockComponent
    private SolrConfiguration configuration;

    @InjectMockComponents
    private StartupSynchronizationStatus status;

    @BeforeEach
    void beforeEach()
    {
        when(this.configuration.synchronizeAtStartup()).thenReturn(true);
        when(this.configuration.synchronizeAtStartupMode()).thenReturn(SynchronizeAtStartupMode.FARM);
    }

    @Test
    void isPendingWhenNoStartupSynchronization()
    {
        when(this.configuration.synchronizeAtStartup()).thenReturn(false);

        assertFalse(this.status.isPending(WIKI1));
    }

    @Test
    void isPendingInFarmMode()
    {
        assertTrue(this.status.isPending(WIKI1));

        // A single wiki synchronized manually is going to be compared again with the rest of the farm.
        this.status.onCompared(WIKI1, Set.of());
        assertTrue(this.status.isPending(WIKI1));

        this.status.onCompared(null, Set.of());
        assertFalse(this.status.isPending(WIKI1));
    }

    @Test
    void isPendingInWikiMode()
    {
        when(this.configuration.synchronizeAtStartupMode()).thenReturn(SynchronizeAtStartupMode.WIKI);

        this.status.onCompared(new SpaceReference("space", WIKI1), Set.of());
        assertTrue(this.status.isPending(WIKI1));

        this.status.onCompared(WIKI1, Set.of());
        assertFalse(this.status.isPending(WIKI1));
        assertTrue(this.status.isPending(WIKI2));

        this.status.onCompared(null, Set.of());
        assertFalse(this.status.isPending(WIKI2));
    }

    @Test
    void isPendingInFarmModeWhenWikiSkipped()
    {
        this.status.onCompared(null, Set.of(WIKI1));
        assertTrue(this.status.isPending(WIKI1));
        assertFalse(this.status.isPending(WIKI2));

        this.status.onCompared(null, Set.of());
        assertFalse(this.status.isPending(WIKI1));
    }

    @Test
    void isPendingInWikiModeWhenWikiSkipped()
    {
        when(this.configuration.synchronizeAtStartupMode()).thenReturn(SynchronizeAtStartupMode.WIKI);

        this.status.onCompared(WIKI1, Set.of(WIKI1));
        assertTrue(this.status.isPending(WIKI1));

        this.status.onCompared(WIKI1, Set.of());
        assertFalse(this.status.isPending(WIKI1));
    }
}
