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
package org.xwiki.search.solr.internal.version;

import jakarta.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.InOrder;
import org.xwiki.bridge.event.ApplicationReadyEvent;
import org.xwiki.bridge.event.WikiDeletedEvent;
import org.xwiki.component.event.ComponentDescriptorAddedEvent;
import org.xwiki.search.solr.SolrIndexVersionChangedEvent;
import org.xwiki.search.solr.SolrIndexVersionContributor;
import org.xwiki.search.solr.internal.api.SolrIndexerException;
import org.xwiki.search.solr.internal.job.IndexVersionJobStarter;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SolrIndexVersionListener}.
 *
 * @version $Id$
 */
@ComponentTest
class SolrIndexVersionListenerTest
{
    @MockComponent
    private SolrIndexVersionManager versionManager;

    @MockComponent
    private Provider<IndexVersionJobStarter> jobStarterProvider;

    @MockComponent
    private IndexVersionJobStarter jobStarter;

    @InjectMockComponents
    private SolrIndexVersionListener listener;

    @RegisterExtension
    private LogCaptureExtension logCapture =
        new LogCaptureExtension(LogLevel.WARN, SolrIndexVersionListener.class.getName());

    @BeforeEach
    void setUp()
    {
        when(this.jobStarterProvider.get()).thenReturn(this.jobStarter);
    }

    @Test
    void onlyForgetBeforeApplicationReady()
    {
        this.listener.onEvent(new SolrIndexVersionChangedEvent("wiki"), null, null);
        this.listener.onEvent(new ComponentDescriptorAddedEvent(SolrIndexVersionContributor.class), null, null);

        // The indexer may already have computed the index version for the documents saved during the initialization.
        verify(this.versionManager).forget("wiki");
        verify(this.versionManager).forgetAll();
        // The entries are updated at startup.
        verifyNoInteractions(this.jobStarter);
    }

    @Test
    void changedEventForWiki() throws Exception
    {
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);

        this.listener.onEvent(new SolrIndexVersionChangedEvent("wiki"), null, null);

        // The cached index version may already be the new one, so the entries are always checked.
        InOrder inOrder = inOrder(this.versionManager, this.jobStarter);
        inOrder.verify(this.versionManager).forget("wiki");
        inOrder.verify(this.jobStarter).start("wiki");
    }

    @Test
    void changedEventForAllWikis() throws Exception
    {
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);

        this.listener.onEvent(new SolrIndexVersionChangedEvent(), null, null);

        InOrder inOrder = inOrder(this.versionManager, this.jobStarter);
        inOrder.verify(this.versionManager).forgetAll();
        inOrder.verify(this.jobStarter).start(null);
    }

    @Test
    void contributorAdded() throws Exception
    {
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);

        this.listener.onEvent(new ComponentDescriptorAddedEvent(SolrIndexVersionContributor.class), null, null);

        verify(this.versionManager).forgetAll();
        verify(this.jobStarter).start(null);
    }

    @Test
    void wikiDeleted()
    {
        this.listener.onEvent(new WikiDeletedEvent("wiki"), null, null);

        verify(this.versionManager).forget("wiki");
    }

    @Test
    void startFailure() throws Exception
    {
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);
        when(this.jobStarter.start(any())).thenThrow(new SolrIndexerException("error"));

        this.listener.onEvent(new SolrIndexVersionChangedEvent("wiki"), null, null);

        assertEquals("Failed to update the Solr index after a change of the index version",
            this.logCapture.getMessage(0));
    }
}
