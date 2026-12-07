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
package org.xwiki.extension.test.docker;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Functional tests for the Distribution Wizard.
 *
 * @version $Id$
 */
@UITest(
    // The Distribution Wizard isn't part of the minimal WAR used by the tests, and must be in WEB-INF/lib, as in a real
    // distribution.
    extraJARs = {
        "org.xwiki.platform:xwiki-platform-extension-distribution"
    },
    // Already the default values in the tests, set here because the test depends on them.
    properties = {
        "xwikiPropertiesAutomaticStartOnMainWiki=false",
        "xwikiPropertiesAutomaticStartOnWiki=false"
    }
)
class DistributionWizardIT
{
    private static final LocalDocumentReference HOME_PAGE = new LocalDocumentReference("Main", "WebHome");

    /**
     * Verifies that the Distribution Wizard doesn't start on an instance without a flavor when its automatic start is
     * disabled in {@code xwiki.properties}.
     * <ol>
     * <li>Set {@code distribution.automaticStartOnMainWiki} and {@code distribution.automaticStartOnWiki} to
     * {@code false} in {@code xwiki.properties}.</li>
     * <li>Start XWiki without any flavor installed (otherwise the Distribution Wizard would have nothing to ask, and
     * thus would never be displayed).</li>
     * <li>Log in as an administrator, since once the wiki has users only administrators are redirected to the
     * Distribution Wizard.</li>
     * <li>View the home page and check that there's no redirection to the Distribution Wizard.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Upgrade%20tests/Disable%20Distribution%20Wizard">Manual
     *     test: Disable Distribution Wizard</a>
     */
    @Test
    @Order(1)
    void distributionWizardDoesNotStartWhenDisabled(TestUtils setup)
    {
        setup.loginAs(StandardUser.ADMIN);

        ViewPage homePage = setup.gotoPage(HOME_PAGE);

        assertEquals(setup.getURL(HOME_PAGE), homePage.getPageURL());
    }
}
