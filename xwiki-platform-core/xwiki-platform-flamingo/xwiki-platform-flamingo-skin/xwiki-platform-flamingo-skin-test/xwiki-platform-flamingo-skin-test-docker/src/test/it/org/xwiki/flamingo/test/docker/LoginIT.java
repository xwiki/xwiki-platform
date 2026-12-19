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
package org.xwiki.flamingo.test.docker;

import org.apache.commons.httpclient.UsernamePasswordCredentials;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.WebDriver;
import org.xwiki.administration.test.po.GlobalRightsAdministrationSectionPage;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.XWikiWebDriver;
import org.xwiki.test.ui.po.LoginPage;
import org.xwiki.test.ui.po.ResubmissionPage;
import org.xwiki.test.ui.po.ViewPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test the Login feature.
 *
 * @version $Id$
 * @since 2.3M1
 */
@UITest(
    properties = {
        // The RightsManagerPlugin is needed to change rights in the UI
        "xwikiCfgPlugins=com.xpn.xwiki.plugin.rightsmanager.RightsManagerPlugin"
    }
)
class LoginIT
{
    /**
     * The user logging in: logging in needs no right.
     */
    private static UsernamePasswordCredentials user;

    @BeforeAll
    static void beforeAll(TestUtils setup)
    {
        // By default, the minimal distribution used for the tests doesn't have any rights set up. For this test class
        // we'll need:
        // - Make sure that only authenticated users can edit/save content (for test dataIsPreservedAfterLogin below).
        // - A user to log in as.
        setup.loginAsSuperAdmin();
        setup.setGlobalRights("XWiki.XWikiAllGroup", "", "edit", true);
        user = setup.getOrCreateStandardUser(StandardUser.SIMPLE);
    }

    @Test
    @Order(1)
    void loginLogout(TestUtils setup, TestReference testReference)
    {
        // Go to any page in view mode. We choose to go to a non-existing page so that it loads as fast as possible
        // Note: since the page doesn't exist, we need to disable the space redirect feature so that we end up on the
        // terminal page and not on WebHome in the space.
        setup.deletePage(testReference);
        setup.gotoPage(testReference, "view", "spaceRedirect=false");

        // Force log out (we're using the fast way since this is not part of what we want to test)
        setup.forceGuestUser();

        // Test the click on the login button in the UI and log in
        ViewPage vp = new ViewPage();
        LoginPage loginPage = vp.login();
        loginPage.loginAs(user.getUserName(), user.getPassword());

        // Verify that after logging in we're redirected to the page on which the login button was clicked, i.e. the
        // non existent page here.
        setup.assertOnPage(testReference);
        assertTrue(vp.isAuthenticated());

        // Also verify that we display the logged-in user name in the UI (in the drawer menu)
        assertEquals(user.getUserName(), vp.getCurrentUser());

        // Test Logout and verify we stay on the same page
        vp.logout();
        assertFalse(vp.isAuthenticated());
        setup.assertOnPage(testReference);
    }

    @Test
    @Order(2)
    void loginWithInvalidCredentials(LogCaptureConfiguration logCaptureConfiguration)
    {
        LoginPage.gotoPage();
        LoginPage loginPage = new LoginPage();
        loginPage.loginAs(user.getUserName(), "wrong password");
        assertTrue(loginPage.hasInvalidCredentialsErrorMessage(), "Obtained message: "+ loginPage.getErrorMessages());
        logCaptureConfiguration.registerExpected(
            String.format("Authentication failure with login [%s]", user.getUserName()));

        loginPage.loginAs("non existent user", "admin");
        assertTrue(loginPage.hasInvalidCredentialsErrorMessage());
        logCaptureConfiguration.registerExpected("Authentication failure with login [non existent user]");
    }

    /**
     * Verify that the initial URL is not lost after logging in when the session has expired.
     * See XWIKI-5317.
     */
    @Test
    @Order(3)
    void redirectBackAfterLogin(TestUtils setup, XWikiWebDriver driver, TestReference testReference)
    {
        try {
            // Test setup: disallow view right for unauthenticated users. Note that we use the UI to perform this
            // since this allows us to verify that the UI works.
            // TODO: Use StandardUser.ADMIN instead of superadmin once opening the administration doesn't leave
            // XWiki.XWikiPreferences locked. Opening the administration locks XWiki.XWikiPreferences for the current
            // user and logging out doesn't remove that lock (XWIKI-22430: Logging out does not unlock pages that were
            // being edited), so the tests executed next as another user would find XWiki.XWikiPreferences locked by
            // that admin. Superadmin is a workaround: the tests that edit XWiki.XWikiPreferences use it too, and a
            // user isn't blocked by their own lock. See https://forum.xwiki.org/t/19173 for the discussion about not
            // locking the administration page when it's only viewed.
            setup.loginAsSuperAdmin();
            GlobalRightsAdministrationSectionPage grasp = GlobalRightsAdministrationSectionPage.gotoPage();
            grasp.forceAuthenticatedView();

            // Go to a page, log out and expire session by removing cookies, log in again and verify that the user is
            // redirected to the initial page.
            setup.deletePage(testReference);
            ViewPage page = setup.gotoPage(testReference);
            page.logout();
            // Since view is disallowed for unauthenticated users, at this point we see a log in page.
            LoginPage loginPage = new LoginPage();
            loginPage.assertOnPage();
            // Remove all cookies to simulate a session expiry
            driver.manage().deleteAllCookies();

            // Log in again and verify we're redirected to the right page.
            loginPage.loginAs(user.getUserName(), user.getPassword());
            setup.assertOnPage(testReference);
        } finally {
            // Make sure we're logged-in since the test could fail when we're not logged in and we need to be admin
            // to go to the Rights UI. Superadmin rather than StandardUser.ADMIN for the lock reason given above.
            setup.loginAsSuperAdmin();
            GlobalRightsAdministrationSectionPage grasp = GlobalRightsAdministrationSectionPage.gotoPage();
            grasp.unforceAuthenticatedView();
            // Make sure to log out to leave a deterministic state for the following tests.
            setup.gotoPage(setup.getURLToLogout());
        }
    }

    @Test
    @Order(4)
    void correctUrlIsAccessedAfterLogin(TestUtils setup, TestReference testReference)
    {
        // Create a page that can only be viewed by logged-in users.
        setup.loginAsSuperAdmin();
        setup.deletePage(testReference);
        setup.createPage(testReference, "whatever");
        setup.setRights(testReference, null, "XWiki.XWikiGuest", "view", false);
        setup.forceGuestUser();

        // Navigate to it and verify we're asked to log in and that we're not logged-in.
        setup.gotoPage(testReference);
        LoginPage loginPage = new LoginPage();
        loginPage.assertOnPage();
        assertFalse(loginPage.isAuthenticated());

        // Log in
        loginPage.loginAs(user.getUserName(), user.getPassword());

        // We should be redirected back to the page. Verify we're on the right page.
        setup.assertOnPage(testReference);
    }

    @Test
    @Order(5)
    void dataIsPreservedAfterLogin(TestUtils setup, TestReference testReference,
        LogCaptureConfiguration logCaptureConfiguration) throws Exception
    {
        // Force guest user so that the save will redirect to the login page
        setup.forceGuestUser();
        setup.createPage(testReference, "some content");
        LoginPage loginPage = new LoginPage();
        loginPage.assertOnPage();

        // Now login
        loginPage.loginAs(user.getUserName(), user.getPassword());

        // Since we switched user (from guest to a logged-in user), the CSRF protection will ask for confirmation
        ResubmissionPage resubmissionPage = new ResubmissionPage();
        assertTrue(resubmissionPage.isOnResubmissionPage());

        // We used a GET request so we cannot resubmit this.
        assertFalse(resubmissionPage.requestCanBeResubmitted());

        DocumentReference testPage = new DocumentReference("TestPage", testReference.getLastSpaceReference());
        String pageContent = String.format("{{html clean=\"false\"}}"
            + "<form method=\"post\" action=\"/xwiki/bin/save/%s\">"
            + "<input type=\"submit\" id=\"dataIsPreservedTest\" value=\"Save\" />"
            + "</form>"
            + "{{/html}}", setup.serializeLocalReference(testPage).replace('.', '/'));

        // The HTML macro needs the script right to keep the form as is.
        setup.rest().runAsPrivileged(rest -> rest.savePage(testReference, pageContent, null));

        // Force guest user so that the save will redirect to the login page
        setup.forceGuestUser();
        setup.gotoPage(testReference);
        setup.getDriver().findElementWithoutWaiting(By.id("dataIsPreservedTest")).click();

        loginPage = new LoginPage();
        loginPage.assertOnPage();

        // Now login
        loginPage.loginAs(user.getUserName(), user.getPassword());

        // Since we switched user (from guest to a logged-in user), the CSRF protection will ask for confirmation
        resubmissionPage = new ResubmissionPage();
        assertTrue(resubmissionPage.isOnResubmissionPage());
        assertTrue(resubmissionPage.requestCanBeResubmitted());
        resubmissionPage.resubmit();

        // Verify that the page we tried to create is now created (thanks to the automatic redirect) with the proper
        // content.
        ViewPage viewPage = new ViewPage();
        setup.assertOnPage(testPage);
        assertTrue(viewPage.exists());

        // Since we got a CSRF warning, we expect it to be in the logs too.
        logCaptureConfiguration.registerExpected("Secret CSRF token verification failed");
    }

    @Test
    @Order(6)
    void persistentLoginWhenSessionExpired(TestUtils setup, TestReference testReference)
    {
        setup.loginAs(StandardUser.SIMPLE);
        ViewPage viewPage = setup.gotoPage(testReference);
        assertEquals(user.getUserName(), viewPage.getCurrentUser());

        WebDriver.Options options = setup.getDriver().manage();
        Cookie sessionId = options.getCookieNamed("JSESSIONID");
        assertNotNull(sessionId);
        // Delete the session cookie to simulate a session expiration.
        options.deleteCookie(sessionId);

        // Refresh the page to see the effect of the deleted session cookie.
        setup.getDriver().navigate().refresh();
        // New ViewPage to correctly wait for the page to load.
        viewPage = new ViewPage();
        // Verify that we're still logged-in thanks to the persistent login feature.
        assertTrue(viewPage.isAuthenticated());
        assertEquals(user.getUserName(), viewPage.getCurrentUser());

        // Verify that the cookies for persistent login are HttpOnly for better security. Only verify the username
        // cookie since all cookies are set by the same code path and should have the same HttpOnly attribute.
        Cookie usernameCookie = options.getCookieNamed("username");
        assertNotNull(usernameCookie);
        assertTrue(usernameCookie.isHttpOnly());

        viewPage.logout();
        assertFalse(viewPage.isAuthenticated());

        // Ensure that the cookies used for persistent login are deleted upon logout.
        assertNull(options.getCookieNamed("username"));
        assertNull(options.getCookieNamed("password"));
    }
}
