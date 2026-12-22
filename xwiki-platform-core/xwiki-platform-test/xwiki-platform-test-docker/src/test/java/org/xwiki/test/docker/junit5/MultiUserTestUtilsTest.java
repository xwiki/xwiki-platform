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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WindowType;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.XWikiWebDriver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MultiUserTestUtils}.
 *
 * @version $Id$
 */
class MultiUserTestUtilsTest
{
    private static final String FIRST_TAB = "tab0";

    private static final String ALIAS = "alias";

    private final Set<String> tabs = new LinkedHashSet<>();

    private final List<XWikiExecutor> executors = List.of(new XWikiExecutor(0, "xwikiweb-0", 8080, "xwikiweb-0", 8080,
        "localhost", 1000), new XWikiExecutor(1, "xwikiweb-1", 8080, "xwikiweb-1", 8080, "localhost", 1001));

    private String currentTab;

    private int currentExecutorIndex;

    private String secretToken;

    private TestUtils setup;

    @BeforeEach
    void beforeEach()
    {
        // Simulate a browser with a single tab.
        this.tabs.add(FIRST_TAB);
        this.currentTab = FIRST_TAB;

        XWikiWebDriver driver = mock();
        WebDriver.TargetLocator targetLocator = mock();
        when(driver.switchTo()).thenReturn(targetLocator);
        when(driver.getWindowHandle()).thenAnswer(invocation -> this.currentTab);
        when(driver.getWindowHandles()).thenAnswer(invocation -> new LinkedHashSet<>(this.tabs));
        doAnswer(invocation -> this.tabs.remove(this.currentTab)).when(driver).close();
        when(targetLocator.newWindow(WindowType.TAB)).thenAnswer(invocation -> {
            this.currentTab = "tab" + this.tabs.size();
            this.tabs.add(this.currentTab);
            return driver;
        });
        when(targetLocator.window(anyString())).thenAnswer(invocation -> {
            this.currentTab = invocation.getArgument(0);
            return driver;
        });

        // Simulate the test setup, where the secret token depends on the host used to access XWiki.
        this.setup = mock();
        when(this.setup.getDriver()).thenReturn(driver);
        when(this.setup.getExecutors()).thenReturn(this.executors);
        when(this.setup.getCurrentExecutor()).thenAnswer(invocation -> this.executors.get(this.currentExecutorIndex));
        doAnswer(invocation -> this.currentExecutorIndex = invocation.getArgument(0)).when(this.setup)
            .switchExecutor(anyInt());
        when(this.setup.getSecretToken()).thenAnswer(invocation -> this.secretToken);
        doAnswer(invocation -> this.secretToken = invocation.getArgument(0)).when(this.setup)
            .setSecretToken(any());
        doAnswer(invocation -> this.secretToken = "token-" + this.setup.getCurrentExecutor().getBrowserHost())
            .when(this.setup).recacheSecretToken();
        this.secretToken = "token-xwikiweb-0";
    }

    @Test
    void getInstanceCount()
    {
        assertEquals(2, new MultiUserTestUtils(this.setup).getInstanceCount());

        when(this.setup.getExecutors()).thenReturn(List.of());
        assertEquals(1, new MultiUserTestUtils(this.setup).getInstanceCount());
    }

    @Test
    void openNewBrowserTabOnInstance()
    {
        MultiUserTestUtils multiUserSetup = new MultiUserTestUtils(this.setup);

        String secondTab = multiUserSetup.openNewBrowserTabOnInstance(1);
        assertCurrentTab(secondTab, 1, "xwikiweb-1");

        // Open a third tab on the first instance, from the second tab.
        String thirdTab = multiUserSetup.openNewBrowserTabOnInstance(0);
        assertCurrentTab(thirdTab, 0, "xwikiweb-0");

        multiUserSetup.switchToBrowserTab(secondTab);
        assertCurrentTab(secondTab, 1, "xwikiweb-1");

        multiUserSetup.switchToBrowserTab(multiUserSetup.getFirstTabHandle());
        assertCurrentTab(FIRST_TAB, 0, "xwikiweb-0");

        multiUserSetup.closeTabs();
        assertEquals(Set.of(FIRST_TAB), this.tabs);
        assertCurrentTab(FIRST_TAB, 0, "xwikiweb-0");
    }

    @Test
    void openNewBrowserTabSharingTheCookiesOfTheCurrentTab()
    {
        // The secret token of the current session, which can't be computed from the host.
        this.secretToken = "session-token";

        MultiUserTestUtils multiUserSetup = new MultiUserTestUtils(this.setup);

        // The new tab shares the session of the current tab, so it reuses its secret token.
        String secondTab = multiUserSetup.openNewBrowserTabOnInstance(0);
        assertEquals(secondTab, this.currentTab);
        assertEquals(0, this.currentExecutorIndex);
        assertEquals("session-token", this.secretToken);

        // The new tab doesn't share the session of the current tab, so its secret token is looked up.
        multiUserSetup.openNewBrowserTabOnInstance(1);
        assertEquals("token-xwikiweb-1", this.secretToken);
    }

    @Test
    void openNewBrowserTabWithHost()
    {
        MultiUserTestUtils multiUserSetup = new MultiUserTestUtils(this.setup);

        // Move to the second instance first: the tab opened with a different host targets the same instance.
        String secondTab = multiUserSetup.openNewBrowserTabOnInstance(1);
        String thirdTab = multiUserSetup.openNewBrowserTab(ALIAS);
        assertCurrentTab(thirdTab, 1, ALIAS);

        multiUserSetup.switchToBrowserTab(secondTab);
        assertCurrentTab(secondTab, 1, "xwikiweb-1");

        multiUserSetup.switchToBrowserTab(thirdTab);
        assertCurrentTab(thirdTab, 1, ALIAS);

        // Closing the tabs restores the default host of all the instances.
        multiUserSetup.closeTabs();
        assertCurrentTab(FIRST_TAB, 0, "xwikiweb-0");
        assertEquals("xwikiweb-1", this.executors.get(1).getBrowserHost());
    }

    @Test
    void closeCurrentBrowserTab()
    {
        MultiUserTestUtils multiUserSetup = new MultiUserTestUtils(this.setup);

        String secondTab = multiUserSetup.openNewBrowserTabOnInstance(1);
        multiUserSetup.openNewBrowserTab(ALIAS);

        multiUserSetup.closeCurrentBrowserTab(secondTab);
        assertEquals(Set.of(FIRST_TAB, secondTab), this.tabs);
        assertCurrentTab(secondTab, 1, "xwikiweb-1");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> multiUserSetup.closeCurrentBrowserTab(secondTab));
        assertEquals("Cannot switch to the browser tab that is being closed.", exception.getMessage());
    }

    private void assertCurrentTab(String expectedTab, int expectedInstanceIndex, String expectedHost)
    {
        assertEquals(expectedTab, this.currentTab);
        assertEquals(expectedInstanceIndex, this.currentExecutorIndex);
        assertEquals(expectedHost, this.setup.getCurrentExecutor().getBrowserHost());
        assertEquals("token-" + expectedHost, this.secretToken);
    }
}
