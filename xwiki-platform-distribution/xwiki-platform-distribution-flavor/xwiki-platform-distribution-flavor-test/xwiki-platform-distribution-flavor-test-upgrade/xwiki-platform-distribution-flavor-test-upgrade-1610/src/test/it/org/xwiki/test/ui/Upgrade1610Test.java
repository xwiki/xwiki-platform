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
package org.xwiki.test.ui;

import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Execute upgrade tests.
 * 
 * @version $Id$
 */
class Upgrade1610Test extends UpgradeTest
{
    @Override
    protected void postUpdateValidate(TestUtils setup) throws Exception
    {
        // Make sure the Solr migration went as planned
        assertSolrMigration(setup);
    }

    private void assertSolrMigration(TestUtils setup) throws Exception
    {
        // We expect the default Sandbox home page which id was generated based on the default locale to be removed
        String result = setup.executeWikiPlain("""
{{velocity}}
  #if ($services.component.getInstance('org.xwiki.search.solr.internal.api.SolrInstance').get('xwiki:Sandbox.WebHome_en'))true#{else}false#end

  #if ($services.component.getInstance('org.xwiki.search.solr.internal.api.SolrInstance').get('xwiki:Sandbox.WebHome_'))true#{else}false#end
{{/velocity}}
            """, Syntax.XWIKI_2_1);

        assertEquals("false\ntrue", result.trim());
    }

    @Override
    protected void setupLogs(LogCaptureConfiguration logCaptureConfiguration)
    {
        logCaptureConfiguration.registerExpected(
            // We don't ignore anymore property values related to missing xclass fields when reading a XAR file,
            // so when reading the XAR file of AdminSection we find configureGlobally property which is not present
            // in DB since when we imported the file back then we were ignoring those values, hence the warning.
            "Object property [Home » CKEditor » AdminSection] already removed",
            // The Netflux implementation (xwiki-commons-netflux) installed by the previous version uses the
            // javax.websocket API without declaring it as a dependency: it gets it only when the javax.websocket-api
            // extension (installed as a dependency of other extensions) is initialized before it, which depends on the
            // initialization order of the installed extensions. Otherwise, it and the Netflux and realtime extensions
            // depending on it cannot be initialized until they are upgraded.
            "Failed to initialize local extension [org.xwiki.commons:xwiki-commons-netflux/16.10.0]",
            "Failed to initialize local extension [org.xwiki.platform:xwiki-platform-realtime-",
            "Failed to initialize local extension [org.xwiki.platform:xwiki-platform-netflux-"
        );
    }
}
