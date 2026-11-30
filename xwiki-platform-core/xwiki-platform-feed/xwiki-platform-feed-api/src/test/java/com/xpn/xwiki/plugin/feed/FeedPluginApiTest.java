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
package com.xpn.xwiki.plugin.feed;

import javax.inject.Provider;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.sun.syndication.feed.synd.SyndFeed;
import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.user.api.XWikiRightService;
import com.xpn.xwiki.web.Utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FeedPluginApi}.
 *
 * @version $Id$
 */
@ComponentTest
class FeedPluginApiTest
{
    private static final String URL = "https://www.xwiki.org/feed";

    private static final String SPACE = "Feeds";

    @Mock
    private FeedPlugin plugin;

    @Mock
    private XWikiContext context;

    @Mock
    private XWikiRightService rightService;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    private FeedPluginApi api;

    @BeforeEach
    void setUp() throws Exception
    {
        Provider<XWikiContext> contextProvider =
            this.componentManager.registerMockComponent(XWikiContext.TYPE_PROVIDER);
        when(contextProvider.get()).thenReturn(this.context);
        Utils.setComponentManager(this.componentManager);

        XWiki xwiki = mock();
        when(this.context.getWiki()).thenReturn(xwiki);
        when(xwiki.getRightService()).thenReturn(this.rightService);

        this.api = new FeedPluginApi(this.plugin, this.context);
    }

    @AfterEach
    void tearDown()
    {
        Utils.setComponentManager(null);
    }

    @Test
    void retrievingFeedsWithoutProgrammingRights() throws Exception
    {
        when(this.rightService.hasProgrammingRights(this.context)).thenReturn(false);

        assertNull(this.api.getFeed(URL));
        assertNull(this.api.getFeed(URL, true));
        assertNull(this.api.getFeed(URL, true, true));
        assertNull(this.api.getFeeds(URL));
        assertNull(this.api.getFeeds(URL, true));
        assertNull(this.api.getFeeds(URL, true, true));

        verifyNoInteractions(this.plugin);
    }

    @Test
    void retrievingFeedsWithProgrammingRights() throws Exception
    {
        when(this.rightService.hasProgrammingRights(this.context)).thenReturn(true);
        SyndFeed feed = mock();
        when(this.plugin.getFeed(URL, false, this.context)).thenReturn(feed);
        when(this.plugin.getFeed(URL, true, this.context)).thenReturn(feed);
        when(this.plugin.getFeed(URL, false, true, this.context)).thenReturn(feed);
        when(this.plugin.getFeeds(URL, this.context)).thenReturn(feed);
        when(this.plugin.getFeeds(URL, true, this.context)).thenReturn(feed);
        when(this.plugin.getFeeds(URL, false, true, this.context)).thenReturn(feed);

        assertSame(feed, this.api.getFeed(URL));
        assertSame(feed, this.api.getFeed(URL, true));
        assertSame(feed, this.api.getFeed(URL, false, true));
        assertSame(feed, this.api.getFeeds(URL));
        assertSame(feed, this.api.getFeeds(URL, true));
        assertSame(feed, this.api.getFeeds(URL, false, true));
    }

    @Test
    void updateThreadWithoutProgrammingRights() throws Exception
    {
        when(this.rightService.hasProgrammingRights(this.context)).thenReturn(false);

        assertFalse(this.api.startUpdateFeedsInSpace(SPACE, 60));
        assertFalse(this.api.startUpdateFeedsInSpace(SPACE, true, 60));
        this.api.stopUpdateFeedsInSpace(SPACE);
        assertNull(this.api.getUpdateThread(SPACE));

        verifyNoInteractions(this.plugin);
    }

    @Test
    void updateThreadWithProgrammingRights() throws Exception
    {
        when(this.rightService.hasProgrammingRights(this.context)).thenReturn(true);
        when(this.plugin.startUpdateFeedsInSpace(SPACE, false, 60, this.context)).thenReturn(true);
        when(this.plugin.startUpdateFeedsInSpace(SPACE, true, 60, this.context)).thenReturn(true);
        UpdateThread updateThread = mock();
        when(this.plugin.getUpdateThread(SPACE, this.context)).thenReturn(updateThread);

        assertTrue(this.api.startUpdateFeedsInSpace(SPACE, 60));
        assertTrue(this.api.startUpdateFeedsInSpace(SPACE, true, 60));
        assertSame(updateThread, this.api.getUpdateThread(SPACE));
        this.api.stopUpdateFeedsInSpace(SPACE);

        verify(this.plugin).stopUpdateFeedsInSpace(SPACE, this.context);
    }
}
