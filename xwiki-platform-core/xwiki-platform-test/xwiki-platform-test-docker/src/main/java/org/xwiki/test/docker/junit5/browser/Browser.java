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
package org.xwiki.test.docker.junit5.browser;

import java.util.Map;
import java.util.logging.Level;

import org.openqa.selenium.Capabilities;
import org.openqa.selenium.UnexpectedAlertBehaviour;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.firefox.FirefoxProfile;
import org.openqa.selenium.logging.LogType;
import org.openqa.selenium.logging.LoggingPreferences;
import org.openqa.selenium.remote.CapabilityType;
import org.openqa.selenium.remote.DesiredCapabilities;

/**
 * The browser to use for the UI tests.
 *
 * @version $Id$
 * @since 10.6RC1
 */
public enum Browser
{
    /**
     * The Firefox Browser.
     */
    FIREFOX(buildFirefoxOptions()),

    /**
     * The Chrome Browser.
     */
    CHROME(buildChromeOptions());

    /**
     * The path where to store the test-resources on the browser container.
     */
    private static final String TEST_RESOURCES_PATH = "/tmp/test-resources";

    private static final String BEFORE_UNLOAD = "beforeUnload";

    private static final String DEFAULT = "default";

    private Capabilities capabilities;

    Browser()
    {
        // Capability will be resolved at runtime
    }

    Browser(Capabilities capabilities)
    {
        this.capabilities = buildCommonCapabilities().merge(capabilities);
    }

    /**
     * @return the Selenium capability object for the selected browser.
     */
    public Capabilities getCapabilities()
    {
        return this.capabilities;
    }

    /**
     * @return the path of the directory containing the test resources on the browser container.
     * @since 10.11RC1
     */
    public String getTestResourcesPath()
    {
        return TEST_RESOURCES_PATH;
    }

    private static Capabilities buildCommonCapabilities()
    {
        DesiredCapabilities desiredCapabilities = new DesiredCapabilities();
        // By default, we want to be able to handle alerts.
        desiredCapabilities.setCapability(CapabilityType.UNHANDLED_PROMPT_BEHAVIOUR, UnexpectedAlertBehaviour.IGNORE);
        return desiredCapabilities;
    }

    private static FirefoxOptions buildFirefoxOptions()
    {
        FirefoxOptions options = new FirefoxOptions();
        // Create the profile on the fly, mostly for test.
        if (options.getProfile() == null) {
            options.setProfile(new FirefoxProfile());
        }
        // Firefox 149+ does not apply the legacy string value to beforeunload when BiDi is enabled, so we need to
        // set the beforeUnload handler explicitly in order to keep the prompt open for tests that interact with it.
        options.setCapability(CapabilityType.UNHANDLED_PROMPT_BEHAVIOUR,
            Map.of(DEFAULT, UnexpectedAlertBehaviour.IGNORE.toString(), BEFORE_UNLOAD,
                UnexpectedAlertBehaviour.IGNORE.toString()));
        options.enableBiDi();
        options.addPreference("dom.disable_beforeunload", false);
        // Workaround for https://github.com/mozilla/geckodriver/issues/2212
        options.addPreference("remote.events.async.enabled", false);
        return options;
    }

    private static ChromeOptions buildChromeOptions()
    {
        ChromeOptions options = new ChromeOptions();
        LoggingPreferences logPrefs = new LoggingPreferences();
        logPrefs.enable(LogType.BROWSER, Level.ALL);
        // Chrome only applies the beforeUnload handler from the structured unhandled prompt behavior capability when
        // BiDi is enabled.
        options.setCapability(CapabilityType.UNHANDLED_PROMPT_BEHAVIOUR,
            Map.of("alert", UnexpectedAlertBehaviour.IGNORE.toString(), BEFORE_UNLOAD,
                UnexpectedAlertBehaviour.IGNORE.toString(), "confirm", UnexpectedAlertBehaviour.IGNORE.toString(),
                DEFAULT, UnexpectedAlertBehaviour.IGNORE.toString(), "file",
                UnexpectedAlertBehaviour.IGNORE.toString(), "prompt", UnexpectedAlertBehaviour.IGNORE.toString()));
        options.enableBiDi();
        options.setCapability(ChromeOptions.LOGGING_PREFS, logPrefs);
        options.addArguments(
            "--whitelisted-ips",
            "--no-sandbox",
            "--disable-extensions"
        );
        // The test users have weak passwords that Chrome finds in its list of leaked passwords. This makes Chrome open,
        // some time after the login, a native "Change your password" dialog that prevents the tests from interacting
        // with the page.
        options.setExperimentalOption("prefs", Map.of("profile.password_manager_leak_detection", false));
        return options;
    }
}
