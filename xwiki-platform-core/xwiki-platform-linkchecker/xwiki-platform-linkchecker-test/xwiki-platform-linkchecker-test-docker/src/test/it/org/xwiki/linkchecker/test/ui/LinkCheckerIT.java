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
package org.xwiki.linkchecker.test.ui;

import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.linkchecker.test.po.LinkCheckerAllDocsPage;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * UI tests for the Link Checker feature.
 *
 * @version $Id$
 * @since 18.7.0RC1
 */
@UITest(
    // StubHTTPChecker (this module's src/main component, shipped in WEB-INF/classes) is parsed by the component
    // annotation loader at WAR startup, so the HTTPChecker role it implements must already be in WEB-INF/lib at that
    // point. The linkchecker transformation isn't in the minimal WAR and is normally installed as a runtime
    // extension (too late for startup parsing), hence it must be added as an extra JAR.
    extraJARs = {
        "org.xwiki.rendering:xwiki-rendering-transformation-linkchecker"
    },
    // Activate the linkchecker rendering transformation (in addition to the defaults macro + icon) so that link states
    // are computed and surfaced in the AllDocs "External Links" livetable.
    properties = {
        "xwikiPropertiesAdditionalProperties=rendering.transformations=macro,icon,linkchecker"
    }
)
class LinkCheckerIT
{
    private static final String NOT_EXISTING_LINK = "http://www.google.com/notExistingLink";

    private static final String WORKING_LINK = "http://www.xwiki.org";

    private static final String INVALID_LINK = "http://invalidLink";

    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        setup.createAdminUser();
        setup.loginAsAdmin();
    }

    /**
     * Verifies that the External Links tab of the Page Index lists each external link of a page with its own state.
     * <ol>
     * <li>Log in as an admin, with the linkchecker transformation enabled.</li>
     * <li>Create a page with a link to a page that doesn't exist, a working link and a link to an invalid host.</li>
     * <li>Navigate to the Page Index and click on the "External Links" tab.</li>
     * <li>Check that each link is listed with its own state: 404 for the page that doesn't exist, 200 for the working
     * link and 0 for the host that can't be reached.</li>
     * </ol>
     * The link states are answered by {@code StubHTTPChecker}, so that the test doesn't depend on the Internet access
     * and on the availability of external sites.
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Other%20Tests/Display%20the%20State%20of%20External%20Links">
     *     Manual test: Display the State of External Links</a>
     */
    @Test
    @Order(1)
    void linkChecker(TestUtils setup, LogCaptureConfiguration logCaptureConfiguration)
    {
        // The linkchecker transformation is enabled in xwiki.properties by the @UITest configuration.
        setup.deletePage("LinkCheckerIT", "linkChecker");
        String content = "[[Not Existing Link>>url:" + NOT_EXISTING_LINK + "]]\n"
            + "[[Working Link>>url:" + WORKING_LINK + "]]\n"
            + "[[Invalid Link>>url:" + INVALID_LINK + "]]";
        setup.createPage("LinkCheckerIT", "linkChecker", content, "LinkCheckerIT");

        LinkCheckerAllDocsPage page = LinkCheckerAllDocsPage.gotoPage();

        Map<String, String> linkStates =
            page.getLinkStates("xwiki:LinkCheckerIT.linkChecker", NOT_EXISTING_LINK, WORKING_LINK, INVALID_LINK);
        assertEquals("404", linkStates.get(NOT_EXISTING_LINK));
        assertEquals("200", linkStates.get(WORKING_LINK));
        assertEquals("0", linkStates.get(INVALID_LINK));

        logCaptureConfiguration.registerExcludes(
            "Link checker Thread was stopped due to some problem",
            "org.infinispan.IllegalLifecycleStateException: ISPN000323: Cache 'configuration.document.space' is in "
                + "'TERMINATED' state");
    }
}
