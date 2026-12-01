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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.cache.CacheManager;
import org.xwiki.query.hql.internal.HQLStatementValidator;
import org.xwiki.query.hql.internal.StandardHQLCompleteStatementValidator;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.sun.syndication.feed.synd.SyndFeed;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.store.XWikiStoreInterface;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.web.XWikiRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FeedPluginApi}.
 *
 * @version $Id$
 */
@OldcoreTest
class FeedPluginApiTest
{
    private static final String URL = "https://www.xwiki.org/feed";

    private static final String SPACE = "Feeds";

    private static final String UNSAFE_QUERY = ", XWikiUser as user where user.password like 'a%'";

    /**
     * Feed metadata given explicitly, so that building the feed does not need a current document or request.
     */
    private static final Map<String, Object> METADATA =
        Map.of("url", "http://localhost", "copyright", "", "encoding", "UTF-8", "language", "en");

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private HQLStatementValidator hqlValidator;

    @MockComponent
    private CacheManager cacheManager;

    private XWikiRequest request;

    private FeedPluginApi feedPluginApi;

    private FeedPlugin mockedPlugin;

    /**
     * An API on a mocked plugin, for the methods that only forward the call to the plugin.
     */
    private FeedPluginApi apiWithMockedPlugin;

    @BeforeEach
    void setUp()
    {
        this.request = mock();
        this.oldcore.getXWikiContext().setRequest(this.request);

        FeedPlugin feedPlugin = new FeedPlugin("feed", FeedPlugin.class.getName(), this.oldcore.getXWikiContext());
        this.feedPluginApi = new FeedPluginApi(feedPlugin, this.oldcore.getXWikiContext());

        this.mockedPlugin = mock();
        this.apiWithMockedPlugin = new FeedPluginApi(this.mockedPlugin, this.oldcore.getXWikiContext());
    }

    @Test
    void retrievingFeedsWithoutProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);

        assertNull(this.apiWithMockedPlugin.getFeed(URL));
        assertNull(this.apiWithMockedPlugin.getFeed(URL, true));
        assertNull(this.apiWithMockedPlugin.getFeed(URL, true, true));
        assertNull(this.apiWithMockedPlugin.getFeeds(URL));
        assertNull(this.apiWithMockedPlugin.getFeeds(URL, true));
        assertNull(this.apiWithMockedPlugin.getFeeds(URL, true, true));

        verifyNoInteractions(this.mockedPlugin);
    }

    @Test
    void retrievingFeedsWithProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(true);
        XWikiContext context = this.oldcore.getXWikiContext();
        SyndFeed feed = mock();
        when(this.mockedPlugin.getFeed(URL, false, context)).thenReturn(feed);
        when(this.mockedPlugin.getFeed(URL, true, context)).thenReturn(feed);
        when(this.mockedPlugin.getFeed(URL, false, true, context)).thenReturn(feed);
        when(this.mockedPlugin.getFeeds(URL, context)).thenReturn(feed);
        when(this.mockedPlugin.getFeeds(URL, true, context)).thenReturn(feed);
        when(this.mockedPlugin.getFeeds(URL, false, true, context)).thenReturn(feed);

        assertSame(feed, this.apiWithMockedPlugin.getFeed(URL));
        assertSame(feed, this.apiWithMockedPlugin.getFeed(URL, true));
        assertSame(feed, this.apiWithMockedPlugin.getFeed(URL, false, true));
        assertSame(feed, this.apiWithMockedPlugin.getFeeds(URL));
        assertSame(feed, this.apiWithMockedPlugin.getFeeds(URL, true));
        assertSame(feed, this.apiWithMockedPlugin.getFeeds(URL, false, true));
    }

    @Test
    void updateThreadWithoutProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);

        assertFalse(this.apiWithMockedPlugin.startUpdateFeedsInSpace(SPACE, 60));
        assertFalse(this.apiWithMockedPlugin.startUpdateFeedsInSpace(SPACE, true, 60));
        this.apiWithMockedPlugin.stopUpdateFeedsInSpace(SPACE);
        assertNull(this.apiWithMockedPlugin.getUpdateThread(SPACE));

        verifyNoInteractions(this.mockedPlugin);
    }

    @Test
    void updateThreadWithProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(true);
        XWikiContext context = this.oldcore.getXWikiContext();
        when(this.mockedPlugin.startUpdateFeedsInSpace(SPACE, false, 60, context)).thenReturn(true);
        when(this.mockedPlugin.startUpdateFeedsInSpace(SPACE, true, 60, context)).thenReturn(true);
        UpdateThread updateThread = mock();
        when(this.mockedPlugin.getUpdateThread(SPACE, context)).thenReturn(updateThread);

        assertTrue(this.apiWithMockedPlugin.startUpdateFeedsInSpace(SPACE, 60));
        assertTrue(this.apiWithMockedPlugin.startUpdateFeedsInSpace(SPACE, true, 60));
        assertSame(updateThread, this.apiWithMockedPlugin.getUpdateThread(SPACE));
        this.apiWithMockedPlugin.stopUpdateFeedsInSpace(SPACE);

        verify(this.mockedPlugin).stopUpdateFeedsInSpace(SPACE, context);
    }

    /**
     * The {@code category} request parameter must be bound as a query parameter instead of being concatenated into the
     * HQL statement, since anyone viewing a page calling {@code getBlogFeed(null, ...)} controls it.
     */
    @Test
    void getBlogFeedBindsTheCategoryRequestParameter() throws XWikiException
    {
        String category = "foo' or '1'='1";
        when(this.request.getParameter("category")).thenReturn(category);
        // The blog feed gets the skin logo as its image.
        doReturn("logo.png").when(this.oldcore.getSpyXWiki()).getSkinPreference(eq("logo"), anyString(), any());
        doReturn("/skins/logo.png").when(this.oldcore.getSpyXWiki()).getSkinFile(eq("logo.png"), any());
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getBlogFeed(null, 10, 0, METADATA);

        assertNotNull(feed);
        verify(store).searchDocumentsNames(argThat(query -> !query.contains(category)), eq(10), eq(0),
            eq(List.of(category)), any());
        verify(store, never()).searchDocumentsNames(anyString(), anyInt(), anyInt(), any());
    }

    @Test
    void getDocumentFeedRejectsUnsafeQueryWithoutProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        when(this.hqlValidator.isSafe(anyString())).thenReturn(false);
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getDocumentFeed(UNSAFE_QUERY, 10, 0, Map.of(), METADATA);

        assertNull(feed);
        XWikiException exception = assertInstanceOf(XWikiException.class,
            this.oldcore.getXWikiContext().get(FeedPluginApi.FEED_PLUGIN_EXCEPTION));
        assertEquals(XWikiException.ERROR_XWIKI_ACCESS_DENIED, exception.getCode());
        verify(store, never()).searchDocumentsNames(anyString(), anyInt(), anyInt(), any());
    }

    @Test
    void getDocumentFeedOutputRejectsUnsafeQueryWithoutProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        when(this.hqlValidator.isSafe(anyString())).thenReturn(false);
        XWikiStoreInterface store = this.oldcore.getMockStore();

        String output = this.feedPluginApi.getDocumentFeedOutput(UNSAFE_QUERY, 10, 0, Map.of(), METADATA, "rss_2.0");

        assertNull(output);
        assertInstanceOf(XWikiException.class, this.oldcore.getXWikiContext().get(FeedPluginApi.FEED_PLUGIN_EXCEPTION));
        verify(store, never()).searchDocumentsNames(anyString(), anyInt(), anyInt(), any());
    }

    /**
     * The default query of the web feed contains no input from the caller, so it doesn't need to be validated.
     */
    @Test
    void getWebFeedWithoutQueryDoesNotNeedProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        when(this.hqlValidator.isSafe(anyString())).thenReturn(false);
        doReturn("logo.png").when(this.oldcore.getSpyXWiki()).getSkinPreference(eq("logo"), anyString(), any());
        doReturn("/skins/logo.png").when(this.oldcore.getSpyXWiki()).getSkinFile(eq("logo.png"), any());
        XWikiStoreInterface store = this.oldcore.getMockStore();

        // The web feed adds its default meta data to the given map.
        SyndFeed feed = this.feedPluginApi.getWebFeed(null, 10, 0, new HashMap<>(METADATA));

        assertNotNull(feed);
        verify(store).searchDocumentsNames("where 1=1 order by doc.date desc", 10, 0, this.oldcore.getXWikiContext());
    }

    /**
     * The store also selects the columns of the {@code order by} clause, but they never reach the caller, so ordering
     * by a value that can't be selected is accepted, as by the query script service.
     */
    @Test
    void getBlogFeedAcceptsQueryOrderedByPropertyValueWithoutProgrammingRights() throws Exception
    {
        String query = ", BaseObject as obj, DateProperty publishDate where obj.name = doc.fullName"
            + " and obj.className = 'Blog.BlogPostClass' and publishDate.id.id = obj.id"
            + " and publishDate.id.name = 'publishDate' order by publishDate.value desc";
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        useStandardQueryValidation();
        doReturn("logo.png").when(this.oldcore.getSpyXWiki()).getSkinPreference(eq("logo"), anyString(), any());
        doReturn("/skins/logo.png").when(this.oldcore.getSpyXWiki()).getSkinFile(eq("logo.png"), any());
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getBlogFeed(query, 10, 0, METADATA);

        assertNotNull(feed);
        verify(store).searchDocumentsNames(query, 10, 0, this.oldcore.getXWikiContext());
    }

    /**
     * Leaving the added columns out of the validated statement must not leave out the {@code order by} clause.
     */
    @Test
    void getDocumentFeedRejectsUnsafeOrderByWithoutProgrammingRights() throws Exception
    {
        String query = "where 1=1 order by (select prop.value from StringProperty prop where prop.id.id = 1) desc";
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        useStandardQueryValidation();
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getDocumentFeed(query, 10, 0, Map.of(), METADATA);

        assertNull(feed);
        assertInstanceOf(XWikiException.class, this.oldcore.getXWikiContext().get(FeedPluginApi.FEED_PLUGIN_EXCEPTION));
        verify(store, never()).searchDocumentsNames(anyString(), anyInt(), anyInt(), any());
    }

    @Test
    void getDocumentFeedAcceptsSafeQueryWithoutProgrammingRights() throws Exception
    {
        String safeQuery = "where doc.space = 'Main' order by doc.date desc";
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(false);
        when(this.hqlValidator.isSafe(anyString())).thenReturn(false);
        when(this.hqlValidator.isSafe(argThat(statement -> statement.endsWith(safeQuery)))).thenReturn(true);
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getDocumentFeed(safeQuery, 10, 0, Map.of(), METADATA);

        assertNotNull(feed);
        verify(store).searchDocumentsNames(safeQuery, 10, 0, this.oldcore.getXWikiContext());
    }

    @Test
    void getDocumentFeedAcceptsAnyQueryWithProgrammingRights() throws Exception
    {
        when(this.oldcore.getMockRightService().hasProgrammingRights(any())).thenReturn(true);
        when(this.hqlValidator.isSafe(anyString())).thenReturn(false);
        XWikiStoreInterface store = this.oldcore.getMockStore();

        SyndFeed feed = this.feedPluginApi.getDocumentFeed(UNSAFE_QUERY, 10, 0, Map.of(), METADATA);

        assertNotNull(feed);
        assertNull(this.oldcore.getXWikiContext().get(FeedPluginApi.FEED_PLUGIN_EXCEPTION));
        verify(store).searchDocumentsNames(UNSAFE_QUERY, 10, 0, this.oldcore.getXWikiContext());
    }

    /**
     * Validates the queries with the rules of the standard validator instead of the mocked ones.
     */
    private void useStandardQueryValidation() throws Exception
    {
        StandardHQLCompleteStatementValidator standardValidator = new StandardHQLCompleteStatementValidator();
        when(this.hqlValidator.isSafe(anyString()))
            .thenAnswer(invocation -> standardValidator.isSafe(invocation.getArgument(0)).orElse(false));
    }
}
