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
package org.xwiki.test.docker.junit5;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WindowType;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.ui.TestUtils;

/**
 * Utility methods for multi-user tests using multiple tabs of a single browser instance.
 * <p>
 * Each browser tab is associated with an XWiki instance and with the host used to access it. Switching between tabs
 * using {@link #switchToBrowserTab(String)} makes {@link TestUtils} target the XWiki instance and the host of the tab
 * we switch to. When the test runs against a cluster (see {@link UITest#xwikiInstances()}), the tabs can be opened on
 * different cluster members with {@link #openNewBrowserTabOnInstance(int)}.
 *
 * @version $Id$
 * @since 15.10.12
 * @since 16.4.1
 * @since 16.6.0RC1
 */
public class MultiUserTestUtils
{
    private final TestUtils setup;

    private final String firstTabHandle;

    /**
     * The host used by default to access each XWiki instance from the browser, indexed by the instance index. We need
     * to remember them because the browser host of an instance is modified when switching to a tab that uses a
     * different host (alias) to access that instance.
     */
    private final List<String> instanceHosts;

    private final Map<String, Integer> instanceByTab = new HashMap<>();

    private final Map<String, String> hostByTab = new HashMap<>();

    private final Map<String, String> secretTokenByTab = new HashMap<>();

    /**
     * Creates a new instance wrapping the given test configuration and test setup.
     * 
     * @param setup the test setup
     * @since 18.3.0RC1
     */
    public MultiUserTestUtils(TestUtils setup)
    {
        this.setup = setup;

        // Store the ID of the current browser tab because we're going to open new tabs which will have to be closed
        // after each test, and we need this to avoid closing all tabs.
        this.firstTabHandle = setup.getDriver().getWindowHandle();

        this.instanceHosts = setup.getExecutors().stream().map(XWikiExecutor::getBrowserHost).toList();
    }

    /**
     * @return the handle that can be used to switch to the first browser tab
     */
    public String getFirstTabHandle()
    {
        return this.firstTabHandle;
    }

    /**
     * Returns the number of XWiki instances that the browser tabs can target, more than one when the test runs against
     * a cluster.
     *
     * @return the number of XWiki instances available to the test, at least {@code 1}
     * @see #openNewBrowserTabOnInstance(int)
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public int getInstanceCount()
    {
        return Math.max(1, this.instanceHosts.size());
    }

    /**
     * Open a new browser tab and associate a base URL with it. By using different base URLs on different browser tabs
     * we can authenticate multiple XWiki users at the same time (in different tabs). The new tab targets the same XWiki
     * instance as the current tab.
     *
     * @param host the host used to access XWiki on the newly created tab
     * @return the handle of the new tab
     * @see TestConfiguration#getServletEngineNetworkAliases()
     */
    public String openNewBrowserTab(String host)
    {
        int instanceIndex = this.setup.getCurrentExecutor().getIndex();

        return openNewBrowserTab(instanceIndex, host);
    }

    /**
     * Open a new browser tab targeting the specified XWiki instance, using the host associated with that instance by
     * the test framework. When the test runs against a cluster, this allows to check that the actions performed on one
     * cluster member are propagated to the other cluster members. Since each XWiki instance is accessed using a
     * different host, the tabs targeting different XWiki instances don't share the authentication cookies, so you need
     * to log in on the new tab (possibly as the same user as on the other tabs).
     * <p>
     * Calling this method with the index of the XWiki instance targeted by the current tab is equivalent to opening a
     * new browser tab that shares the authentication cookies with the current tab (unless the current tab uses a
     * different host to access that instance, see {@link #openNewBrowserTab(String)}).
     *
     * @param instanceIndex the 0-based index of the XWiki instance to target from the new tab, lower than
     *     {@link #getInstanceCount()}
     * @return the handle of the new tab
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public String openNewBrowserTabOnInstance(int instanceIndex)
    {
        return openNewBrowserTab(instanceIndex, this.instanceHosts.get(instanceIndex));
    }

    private String openNewBrowserTab(int instanceIndex, String host)
    {
        beforeTabSwitch();

        XWikiExecutor currentExecutor = this.setup.getCurrentExecutor();
        boolean sharesCookies =
            instanceIndex == currentExecutor.getIndex() && host.equals(currentExecutor.getBrowserHost());
        String currentSecretToken = this.setup.getSecretToken();

        String tabHandle = this.setup.getDriver().switchTo().newWindow(WindowType.TAB).getWindowHandle();

        this.instanceByTab.put(tabHandle, instanceIndex);
        this.hostByTab.put(tabHandle, host);
        if (sharesCookies) {
            // The new tab shares the authentication cookies (thus the session) of the current tab, so it uses the same
            // secret token, which spares us a page load to find it.
            this.secretTokenByTab.put(tabHandle, currentSecretToken);
        }
        afterTabSwitch();

        return tabHandle;
    }

    /**
     * Switch to another (existing) browser tab, restoring the XWiki instance and the XWiki URL prefix associated with
     * that tab on {@link TestUtils}. By using different XWiki URL prefixes on different browser tabs we can authenticate
     * multiple XWiki users at the same time (in different tabs).
     *
     * @param tabHandle the tab to switch to
     */
    public void switchToBrowserTab(String tabHandle)
    {
        if (!tabHandle.equals(this.setup.getDriver().getWindowHandle())) {
            beforeTabSwitch();
            this.setup.getDriver().switchTo().window(tabHandle);
            afterTabSwitch();
        }
    }

    /**
     * Close the current browser tab and switch to another (existing) browser tab, restoring the XWiki instance and the
     * XWiki URL prefix associated with that tab on {@link TestUtils}. Before calling this method, make sure that
     * closing the current browser tab doesn't trigger an alert (for example the one shown when leaving the edit mode
     * with unsaved changes).
     *
     * @param tabHandle the tab to switch to after closing the current tab; it must not be the current tab
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public void closeCurrentBrowserTab(String tabHandle)
    {
        WebDriver driver = this.setup.getDriver();
        String currentTabHandle = driver.getWindowHandle();
        if (tabHandle.equals(currentTabHandle)) {
            throw new IllegalArgumentException("Cannot switch to the browser tab that is being closed.");
        }

        driver.close();
        forgetTab(currentTabHandle);

        driver.switchTo().window(tabHandle);
        afterTabSwitch();
    }

    /**
     * Close all browser tabs except the first one. Before calling this method, make sure that closing the browser tabs
     * doesn't trigger an alert (e.g. like the one shown when leaving the edit mode with unsaved changes).
     */
    public void closeTabs()
    {
        // Close all tabs except the first one.
        this.setup.getDriver().getWindowHandles().stream().filter(handle -> !handle.equals(this.firstTabHandle))
            .forEach(handle -> {
                this.setup.getDriver().switchTo().window(handle).close();
                // Clean up the state associated with the closed tab.
                forgetTab(handle);
            });

        // Restore the default host of all the XWiki instances, since some of the closed tabs may have used a different
        // host (alias) to access them.
        List<XWikiExecutor> executors = this.setup.getExecutors();
        for (int i = 0; i < executors.size() && i < this.instanceHosts.size(); i++) {
            executors.get(i).setBrowserHost(this.instanceHosts.get(i));
        }

        // Switch back to the first tab.
        this.setup.getDriver().switchTo().window(this.firstTabHandle);
        afterTabSwitch();

        // Clean up the state associated with the first tab.
        forgetTab(this.firstTabHandle);
    }

    private void forgetTab(String tabHandle)
    {
        this.instanceByTab.remove(tabHandle);
        this.hostByTab.remove(tabHandle);
        this.secretTokenByTab.remove(tabHandle);
    }

    private void beforeTabSwitch()
    {
        WebDriver driver = this.setup.getDriver();
        String currentTabHandle = driver.getWindowHandle();
        XWikiExecutor currentExecutor = this.setup.getCurrentExecutor();
        this.instanceByTab.put(currentTabHandle, currentExecutor.getIndex());
        this.hostByTab.put(currentTabHandle, currentExecutor.getBrowserHost());
        this.secretTokenByTab.put(currentTabHandle, this.setup.getSecretToken());
    }

    private void afterTabSwitch()
    {
        WebDriver driver = this.setup.getDriver();
        String currentTabHandle = driver.getWindowHandle();
        if (this.instanceByTab.containsKey(currentTabHandle)) {
            // Target the XWiki instance associated with the current tab.
            this.setup.switchExecutor(this.instanceByTab.get(currentTabHandle));
        }
        if (this.hostByTab.containsKey(currentTabHandle)) {
            this.setup.getCurrentExecutor().setBrowserHost(this.hostByTab.get(currentTabHandle));
            // The secret token is cached in the test setup so we need to make sure the new tab (that uses a different
            // domain to access XWiki) doesn't use the secret token that was cached for the previous tab.
            if (this.secretTokenByTab.containsKey(currentTabHandle)) {
                // Restore the secret token associated with the current tab.
                this.setup.setSecretToken(this.secretTokenByTab.get(currentTabHandle));
            } else {
                // Find what the secret token is and cache it for the current tab.
                this.setup.recacheSecretToken();
            }
        }
    }
}
