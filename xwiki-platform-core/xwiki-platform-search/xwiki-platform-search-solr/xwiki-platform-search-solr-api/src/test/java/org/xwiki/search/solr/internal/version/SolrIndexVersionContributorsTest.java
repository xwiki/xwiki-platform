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

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.SolrIndexVersionContributor;
import org.xwiki.test.annotation.ComponentList;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LocalesSolrIndexVersionContributor} and {@link CoreSolrIndexVersionContributor}.
 *
 * @version $Id$
 */
@OldcoreTest
@ComponentList(LocalesSolrIndexVersionContributor.class)
class SolrIndexVersionContributorsTest
{
    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @Test
    void localesVersion() throws Exception
    {
        SolrIndexVersionContributor contributor = this.oldcore.getMocker()
            .getInstance(SolrIndexVersionContributor.class, LocalesSolrIndexVersionContributor.NAME);
        XWikiContext xcontext = this.oldcore.getXWikiContext();
        XWiki xwiki = this.oldcore.getSpyXWiki();
        xcontext.setWikiId("current");

        // The locales are read from the requested wiki.
        when(xwiki.getAvailableLocales(xcontext)).thenAnswer(invocation -> "wiki".equals(xcontext.getWikiId())
            ? List.of(Locale.FRENCH, Locale.GERMAN, Locale.ENGLISH, Locale.FRENCH) : List.of());
        when(xwiki.getDefaultLocale(xcontext))
            .thenAnswer(invocation -> "wiki".equals(xcontext.getWikiId()) ? Locale.FRENCH : Locale.ENGLISH);

        assertEquals("fr;de,en,fr", contributor.getVersion(new WikiReference("wiki")));
        assertEquals("current", xcontext.getWikiId());
    }

    @Test
    void coreVersion()
    {
        assertEquals(CoreSolrIndexVersionContributor.VERSION,
            new CoreSolrIndexVersionContributor().getVersion(new WikiReference("wiki")));
    }
}
