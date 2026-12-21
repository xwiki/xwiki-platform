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
package org.xwiki.realtime.wysiwyg.test.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.ckeditor.test.ui.AbstractCKEditorIT;
import org.xwiki.test.docker.junit5.MultiUserTestUtils;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Base class for real-time WYSIWYG editor tests.
 * 
 * @version $Id$
 * @since 15.5.4
 * @since 15.9
 */
@ExtendWith(RealtimeTestDebugger.class)
abstract class AbstractRealtimeWYSIWYGEditorIT extends AbstractCKEditorIT
{
    /**
     * Another host used to access the first XWiki instance, so that a different user can be authenticated in another
     * browser tab when the tests run against a single XWiki instance.
     */
    public static final String XWIKI_ALIAS = "xwiki-alias";

    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        // Test with a simple user.
        setup.createUserAndLogin("John", "pass", "editor", "Wysiwyg");
    }

    @AfterEach
    void afterEach(TestUtils setup, MultiUserTestUtils multiUserSetup)
    {
        // Handle the edit mode leave confirmation modal (when there are unsaved changes).
        setup.getDriver().getWindowHandles().forEach(handle -> {
            multiUserSetup.switchToBrowserTab(handle);
            setup.maybeLeaveEditMode();
        });

        multiUserSetup.closeTabs();
    }

    protected void loginAsJohn(TestUtils setup)
    {
        setup.login("John", "pass");
    }

    protected void loginAsBob(TestUtils setup)
    {
        setup.createUserAndLogin("Bob", "pass", "editor", "Wysiwyg");
    }

    /**
     * Opens a new browser tab where John is logged in. When the tests run against a cluster, the new tab targets
     * another cluster member than the current tab, so that we verify that the real-time session is shared by all the
     * cluster members, and John is logged in on it. Otherwise the new tab shares the authentication cookies with the
     * current tab, where John is expected to be logged in.
     *
     * @param setup the test setup
     * @param multiUserSetup the utility used to manage the browser tabs
     * @return the handle of the new tab
     */
    protected String openNewTabAsJohn(TestUtils setup, MultiUserTestUtils multiUserSetup)
    {
        String tabHandle = multiUserSetup.openNewBrowserTabOnInstance(getNextInstanceIndex(setup, multiUserSetup));
        if (multiUserSetup.getInstanceCount() > 1) {
            loginAsJohn(setup);
        }
        return tabHandle;
    }

    /**
     * Opens a new browser tab where a different user than the one authenticated on the current tab can log in. When
     * the tests run against a cluster, the new tab targets another cluster member than the current tab. Otherwise it
     * uses a different host ({@link #XWIKI_ALIAS}) to access the XWiki instance, so that the authentication cookies
     * are not shared with the current tab.
     *
     * @param setup the test setup
     * @param multiUserSetup the utility used to manage the browser tabs
     * @return the handle of the new tab
     */
    protected String openNewTabForAnotherUser(TestUtils setup, MultiUserTestUtils multiUserSetup)
    {
        if (multiUserSetup.getInstanceCount() > 1) {
            return multiUserSetup.openNewBrowserTabOnInstance(getNextInstanceIndex(setup, multiUserSetup));
        } else {
            return multiUserSetup.openNewBrowserTab(XWIKI_ALIAS);
        }
    }

    /**
     * Skips the current test when it runs against a cluster. This is meant for the tests using a single browser tab,
     * which don't verify anything more against a cluster than against a single XWiki instance.
     *
     * @param setup the test setup
     */
    protected void assumeSingleInstance(TestUtils setup)
    {
        assumeSingleInstance(setup,
            "This test uses a single browser tab so running it against a cluster doesn't bring anything.");
    }

    /**
     * Skips the current test when it runs against a cluster.
     *
     * @param setup the test setup
     * @param reason why the test is skipped against a cluster, displayed in the test report
     */
    protected void assumeSingleInstance(TestUtils setup, String reason)
    {
        assumeTrue(setup.getExecutors().size() <= 1, reason);
    }

    private int getNextInstanceIndex(TestUtils setup, MultiUserTestUtils multiUserSetup)
    {
        return (setup.getCurrentExecutor().getIndex() + 1) % multiUserSetup.getInstanceCount();
    }
}
