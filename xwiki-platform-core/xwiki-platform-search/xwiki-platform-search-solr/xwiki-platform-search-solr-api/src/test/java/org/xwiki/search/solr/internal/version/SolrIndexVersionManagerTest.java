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

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.component.internal.multi.ComponentManagerManager;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.SolrIndexVersionContributor;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SolrIndexVersionManager}.
 *
 * @version $Id$
 */
@ComponentTest
class SolrIndexVersionManagerTest
{
    private static final String WIKI = "wiki";

    private static final WikiReference WIKI_REFERENCE = new WikiReference(WIKI);

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    private ComponentManagerManager componentManagerManager;

    @InjectMockComponents
    private SolrIndexVersionManager manager;

    @RegisterExtension
    private LogCaptureExtension logCapture =
        new LogCaptureExtension(LogLevel.WARN, SolrIndexVersionManager.class.getName());

    private SolrIndexVersionContributor register(String name) throws Exception
    {
        return this.componentManager.registerMockComponent(SolrIndexVersionContributor.class, name);
    }

    @Test
    void getIndexVersion() throws Exception
    {
        when(register("locales").getVersion(WIKI_REFERENCE)).thenReturn("en;de,en");
        when(register("core").getVersion(WIKI_REFERENCE)).thenReturn("1");
        when(register("special&name").getVersion(WIKI_REFERENCE)).thenReturn("a=b%c");
        // A contributor can leave out a wiki.
        register("other");

        assertEquals("core=1&locales=en;de,en&special%26name=a%3Db%25c", this.manager.getIndexVersion(WIKI));
    }

    @Test
    void getIndexVersionWithoutContributor()
    {
        assertEquals("", this.manager.getIndexVersion(WIKI));
    }

    @Test
    void getIndexVersionIsCachedUntilForgotten() throws Exception
    {
        SolrIndexVersionContributor contributor = register("core");
        when(contributor.getVersion(WIKI_REFERENCE)).thenReturn("1");
        assertEquals("core=1", this.manager.getIndexVersion(WIKI));

        when(contributor.getVersion(WIKI_REFERENCE)).thenReturn("2");
        assertEquals("core=1", this.manager.getIndexVersion(WIKI));

        this.manager.forget(WIKI);
        assertEquals("core=2", this.manager.getIndexVersion(WIKI));

        when(contributor.getVersion(WIKI_REFERENCE)).thenReturn("3");
        this.manager.forgetAll();
        assertEquals("core=3", this.manager.getIndexVersion(WIKI));
    }

    @Test
    void getIndexVersionWhenContributorFails() throws Exception
    {
        when(register("core").getVersion(WIKI_REFERENCE)).thenReturn("1");
        when(register("failing").getVersion(WIKI_REFERENCE)).thenThrow(new RuntimeException("error")).thenReturn("2");

        assertNull(this.manager.getIndexVersion(WIKI));
        assertEquals("Failed to get the part [failing] of the Solr index version of wiki [wiki]:"
            + " RuntimeException: error", this.logCapture.getMessage(0));

        // The failure isn't cached.
        assertEquals("core=1&failing=2", this.manager.getIndexVersion(WIKI));
    }

    @Test
    void getIndexVersionWithWikiComponents() throws Exception
    {
        ComponentManager wikiComponentManager = mock();
        when(this.componentManagerManager.getComponentManager("wiki:wiki", false)).thenReturn(wikiComponentManager);
        SolrIndexVersionContributor contributor = mock();
        when(contributor.getVersion(WIKI_REFERENCE)).thenReturn("2");
        when(wikiComponentManager.<SolrIndexVersionContributor>getInstanceMap(SolrIndexVersionContributor.class))
            .thenReturn(Map.of("extension", contributor));

        assertEquals("extension=2", this.manager.getIndexVersion(WIKI));
    }

    @Test
    void getIndexVersionWhenLookupFails() throws Exception
    {
        ComponentManager wikiComponentManager = mock();
        when(this.componentManagerManager.getComponentManager("wiki:wiki", false)).thenReturn(wikiComponentManager);
        when(wikiComponentManager.getInstanceMap(SolrIndexVersionContributor.class))
            .thenThrow(new ComponentLookupException("error")).thenReturn(Map.of());

        assertNull(this.manager.getIndexVersion(WIKI));
        assertEquals("Failed to get the parts of the Solr index version of wiki [wiki]",
            this.logCapture.getMessage(0));

        // The failure isn't cached.
        assertEquals("", this.manager.getIndexVersion(WIKI));
    }
}
