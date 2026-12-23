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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.core.UriBuilder;
import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBException;
import javax.xml.bind.Marshaller;
import javax.xml.bind.Unmarshaller;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.hc.client5.http.classic.methods.HttpDelete;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpPut;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.InputStreamEntity;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.net.URIBuilder;
import org.apache.hc.core5.util.Timeout;
import org.apache.maven.artifact.ArtifactUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedCondition;
import org.openqa.selenium.support.ui.FluentWait;
import org.opentest4j.AssertionFailedError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.http.internal.XWikiCredentials;
import org.xwiki.http.internal.XWikiHTTPClient;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.AbstractLocalizedEntityReference;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.ObjectPropertyReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rest.model.jaxb.ObjectSummary;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.rest.model.jaxb.Property;
import org.xwiki.rest.model.jaxb.Xwiki;
import org.xwiki.rest.resources.attachments.AttachmentResource;
import org.xwiki.rest.resources.classes.ClassPropertyResource;
import org.xwiki.rest.resources.objects.ObjectPropertyResource;
import org.xwiki.rest.resources.objects.ObjectResource;
import org.xwiki.rest.resources.objects.ObjectsResource;
import org.xwiki.rest.resources.pages.PageResource;
import org.xwiki.rest.resources.pages.PageTranslationResource;
import org.xwiki.rest.resources.pages.PagesResource;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.ui.po.BasePage;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.ClassEditPage;
import org.xwiki.test.ui.po.editor.ObjectEditPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Helper methods for testing, not related to a specific Page Object. Also made available to tests classes.
 *
 * @version $Id$
 * @since 3.2M3
 */
public class TestUtils
{
    /**
     * @since 5.0M2
     */
    public static final XWikiCredentials ADMIN_CREDENTIALS = new XWikiCredentials("Admin", "admin");

    /**
     * @since 5.1M1
     */
    public static final XWikiCredentials SUPER_ADMIN_CREDENTIALS = new XWikiCredentials("superadmin", "pass");

    /**
     * @since 7.3M1
     */
    public static final int[] STATUS_OK_NOT_FOUND =
        new int[] { Status.OK.getStatusCode(), Status.NOT_FOUND.getStatusCode() };

    /**
     * @since 7.3M1
     */
    public static final int[] STATUS_OK = new int[] { Status.OK.getStatusCode() };

    /**
     * @since 7.3M1
     */
    public static final int[] STATUS_NO_CONTENT = new int[] { Status.NO_CONTENT.getStatusCode() };

    /**
     * @since 8.3RC1
     */
    public static final int[] STATUS_NO_CONTENT_NOT_FOUND =
        new int[] { Status.NO_CONTENT.getStatusCode(), Status.NOT_FOUND.getStatusCode() };

    /**
     * @since 7.3M1
     */
    public static final int[] STATUS_CREATED_ACCEPTED =
        new int[] { Status.CREATED.getStatusCode(), Status.ACCEPTED.getStatusCode() };

    /**
     * @since 7.3M1
     */
    public static final int[] STATUS_CREATED = new int[] { Status.CREATED.getStatusCode() };

    /**
     * @since 9.5RC1
     */
    public static final int[] STATUS_ACCEPTED = new int[] { Status.ACCEPTED.getStatusCode() };

    private static final Logger LOGGER = LoggerFactory.getLogger(TestUtils.class);

    private static final String MAIN_WIKI_NAME = "xwiki";

    private static final String USER_CLASS_NAME = "XWiki.XWikiUsers";

    private static final String GROUP_CLASS_NAME = "XWiki.XWikiGroups";

    private static final String XWIKI_SPACE = "XWiki";

    private static final String XWIKI_PREFERENCES = "XWikiPreferences";

    private static final String GLOBAL_RIGHTS_CLASS_NAME = "XWiki.XWikiGlobalRights";

    private static final LocalDocumentReference ALL_GROUP_REFERENCE =
        new LocalDocumentReference(XWIKI_SPACE, "XWikiAllGroup");

    private static final String ADMIN_GROUP_NAME = "XWiki.XWikiAdminGroup";

    private static final LocalDocumentReference ADMIN_GROUP_REFERENCE =
        new LocalDocumentReference(XWIKI_SPACE, "XWikiAdminGroup");

    /**
     * The password of all the standard users, see {@link StandardUser}.
     */
    private static final String STANDARD_USER_PASSWORD = "pass";

    private static final String LOCAL_USER_PREFIX = "Local";

    /**
     * The {@code XWiki.XWikiUsers} properties that a variant of a standard user can't set.
     */
    private static final Set<String> RESERVED_STANDARD_USER_PROPERTIES = Set.of("password", "active");

    private static final String SERVER_CLASS_NAME = "XWiki.XWikiServerClass";

    private static final DocumentReference MAIN_WIKI_DESCRIPTOR =
        new DocumentReference(MAIN_WIKI_NAME, "XWiki", "XWikiServerXwiki");

    private static PersistentTestContext context;

    private static ComponentManager componentManager;

    private static EntityReferenceResolver<String> relativeReferenceResolver;

    private static EntityReferenceSerializer<String> referenceSerializer;

    private static EntityReferenceResolver<String> referenceResolver;

    private static EntityReferenceSerializer<String> localReferenceSerializer;

    /**
     * Used to convert Java object into its REST XML representation.
     */
    private static Marshaller marshaller;

    /**
     * Used to convert REST request XML result into its Java representation.
     */
    private static Unmarshaller unmarshaller;

    /**
     * Cached secret token. TODO cache for each user.
     */
    private String secretToken = null;

    private XWikiHTTPClient httpClient;

    /**
     * @since 15.2RC1
     */
    private WCAGUtils wcagUtils = new WCAGUtils();

    /**
     * @since 8.0M1
     */
    private List<XWikiExecutor> executors;

    /**
     * @since 7.3M1
     */
    private int currentExecutorIndex = 0;

    /**
     * @since 7.3M1
     */
    private String currentWiki = "xwiki";

    private RestTestUtils rest;

    /**
     * The credentials of a user that has full rights on the wiki under test, used for the REST calls that the test
     * framework performs on behalf of the tests. Defaults to the superadmin, but not every wiki under test has one:
     * the distribution enables it only when {@code xwiki.superadminpassword} is set in {@code xwiki.cfg}, which the
     * shipped configuration doesn't do.
     */
    private XWikiCredentials privilegedCredentials = SUPER_ADMIN_CREDENTIALS;

    /**
     * The host/port the main wiki descriptor currently points to, to avoid updating it when it's already the expected
     * one.
     */
    private String mainWikiDescriptorTarget;

    public TestUtils()
    {
        this.httpClient = new XWikiHTTPClient();

        setDefaultCredentials(SUPER_ADMIN_CREDENTIALS);

        this.rest = new RestTestUtils(this);
    }

    /**
     * @since 8.0M1
     */
    public XWikiExecutor getCurrentExecutor()
    {
        return this.executors != null && this.executors.size() > this.currentExecutorIndex
            ? this.executors.get(this.currentExecutorIndex) : null;
    }

    /**
     * @since 8.0M1
     */
    public void switchExecutor(int index)
    {
        this.currentExecutorIndex = index;
    }

    /**
     * @since 8.0M1
     */
    public void setExecutors(List<XWikiExecutor> executors)
    {
        this.executors = executors;
    }

    /**
     * @return the executors of all the XWiki instances available to the test (more than one when the test runs against
     *     a cluster), in the order of their index
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public List<XWikiExecutor> getExecutors()
    {
        return this.executors != null ? Collections.unmodifiableList(this.executors) : List.of();
    }

    /**
     * Used by the test framework to set the persistent test context.
     */
    public static void setContext(PersistentTestContext context)
    {
        TestUtils.context = context;
    }

    public static void initializeComponent(ComponentManager componentManager) throws Exception
    {
        TestUtils.componentManager = componentManager;
        TestUtils.relativeReferenceResolver =
            TestUtils.componentManager.getInstance(EntityReferenceResolver.TYPE_STRING, "relative");
        TestUtils.referenceResolver = TestUtils.componentManager.getInstance(EntityReferenceResolver.TYPE_STRING);
        TestUtils.referenceSerializer = TestUtils.componentManager.getInstance(EntityReferenceSerializer.TYPE_STRING);
        TestUtils.localReferenceSerializer = TestUtils.componentManager.getInstance(
            new DefaultParameterizedType(null, EntityReferenceSerializer.class, String.class), "local");
    }

    public XWikiWebDriver getDriver()
    {
        return TestUtils.context.getDriver();
    }

    /**
     * Resizes the browser window to the specified width, e.g. to display the page as on a small screen, and waits for
     * the page to be laid out at that width. Call {@link #maximizeBrowserWindow()} afterwards, since the browser is
     * shared by the tests.
     *
     * @param width the width of the browser window, in pixels, which is a bit larger than the width available to the
     *            page
     * @since 18.10.0RC1
     */
    public void setBrowserWindowWidth(int width)
    {
        XWikiWebDriver driver = getDriver();
        int height = driver.manage().window().getSize().getHeight();
        driver.manage().window().setSize(new Dimension(width, height));
        driver.waitUntilCondition(d -> ((Number) driver.executeScript("return window.innerWidth")).intValue() <= width);
    }

    /**
     * Resizes the browser window to the specified height, e.g. to display a page that doesn't fit in it, and waits for
     * the page to be laid out at that height. Call {@link #maximizeBrowserWindow()} afterwards, since the browser is
     * shared by the tests.
     *
     * @param height the height of the browser window, in pixels, which is a bit larger than the height available to
     *            the page
     * @since 19.0.0RC1
     */
    public void setBrowserWindowHeight(int height)
    {
        XWikiWebDriver driver = getDriver();
        int width = driver.manage().window().getSize().getWidth();
        driver.manage().window().setSize(new Dimension(width, height));
        driver.waitUntilCondition(
            d -> ((Number) driver.executeScript("return window.innerHeight")).intValue() <= height);
    }

    /**
     * Restores the size of the browser window after a call to {@link #setBrowserWindowWidth(int)} or
     * {@link #setBrowserWindowHeight(int)}.
     *
     * @since 18.10.0RC1
     */
    public void maximizeBrowserWindow()
    {
        getDriver().manage().window().maximize();
    }

    /**
     * @since 15.2RC1
     * @return the utils concerning wcag.
     */
    public WCAGUtils getWCAGUtils()
    {
        return this.wcagUtils;
    }
    public Session getSession()
    {
        return this.new Session(getDriver().manage().getCookies(), getSecretToken());
    }

    public void setSession(Session session)
    {
        WebDriver.Options options = getDriver().manage();
        options.deleteAllCookies();
        if (session != null) {
            for (Cookie cookie : session.getCookies()) {
                // Using a cookie for single component domain (i.e., without '.', like 'localhost' or 'xwikiweb') 
                // apparently triggers the following error in firefox:
                // org.openqa.selenium.UnableToSetCookieException:
                //[Exception... "Component returned failure code: 0x80070057 (NS_ERROR_ILLEGAL_VALUE)
                // [nsICookieManager.add]" nsresult: "0x80070057 (NS_ERROR_ILLEGAL_VALUE)"
                // location: "JS frame :: chrome://marionette/content/cookie.js :: cookie.add :: line 177" data: no]
                //
                // According to the following discussions:
                // - https://stackoverflow.com/questions/1134290/cookies-on-localhost-with-explicit-domain
                // - https://github.com/mozilla/geckodriver/issues/1579
                // a working solution is to put null in the cookie domain.
                // Now we might need to fix this in our real code, but the situation is not quite clear for me.
                if (cookie.getDomain() !=null && !cookie.getDomain().contains(".")) {
                    cookie = new Cookie(cookie.getName(), cookie.getValue(), null, cookie.getPath(),
                        cookie.getExpiry(), cookie.isSecure(), cookie.isHttpOnly());
                }
                options.addCookie(cookie);
            }
        }
        if (session != null && !StringUtils.isEmpty(session.getSecretToken())) {
            this.secretToken = session.getSecretToken();
        } else {
            recacheSecretToken();
        }
    }

    /**
     * @since 7.0RC1
     */
    public void setDefaultCredentials(String username, String password)
    {
        setDefaultCredentials(new XWikiCredentials(username, password));
    }

    /**
     * @since 7.0RC1
     */
    public XWikiCredentials setDefaultCredentials(XWikiCredentials defaultCredentials)
    {
        XWikiCredentials currentCredentials = getDefaultCredentials();

        this.httpClient.setDefaultCredentials(defaultCredentials);

        return currentCredentials;
    }

    public XWikiCredentials getDefaultCredentials()
    {
        return this.httpClient.getDefaultCredentials();
    }

    /**
     * @return the credentials of a user that has full rights on the wiki under test
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.8.0RC1
     */
    public XWikiCredentials getPrivilegedCredentials()
    {
        return this.privilegedCredentials;
    }

    /**
     * Declare which user the test framework has to authenticate as for the REST calls it performs on behalf of the
     * tests when they need full rights on the wiki, typically to save a page whose content is executed as a script.
     * The superadmin is used by default, so this only needs to be called for a wiki that doesn't have one.
     *
     * @param privilegedCredentials the credentials of a user that has full rights on the wiki under test
     * @since 18.8.0RC1
     */
    public void setPrivilegedCredentials(XWikiCredentials privilegedCredentials)
    {
        this.privilegedCredentials = privilegedCredentials;
    }

    public void loginAsSuperAdmin()
    {
        login(SUPER_ADMIN_CREDENTIALS.getUserName(), SUPER_ADMIN_CREDENTIALS.getPassword());
    }

    public void loginAsSuperAdminAndGotoPage(String pageURL)
    {
        loginAndGotoPage(SUPER_ADMIN_CREDENTIALS.getUserName(), SUPER_ADMIN_CREDENTIALS.getPassword(), pageURL);
    }

    public void loginAsAdmin()
    {
        login(ADMIN_CREDENTIALS.getUserName(), ADMIN_CREDENTIALS.getPassword());
    }

    public void loginAsAdminAndGotoPage(String pageURL)
    {
        loginAndGotoPage(ADMIN_CREDENTIALS.getUserName(), ADMIN_CREDENTIALS.getPassword(), pageURL);
    }

    public void login(String username, String password)
    {
        loginAndGotoPage(username, password, null);
    }

    public void loginAndGotoPage(String username, String password, String pageURL)
    {
        loginAndGotoPage(username, password, pageURL, true);
    }

    /**
     * @since 11.6RC1
     */
    public void loginAndGotoPage(String username, String password, String pageURL, boolean checkLoginSuccess)
    {
        // Check on the currently displayed page whether the requested user is already logged in, so that the common
        // case of a fixture defensively logging in as a user that is already logged in costs no page load at all.
        // A page showing the requested user as logged in is a definitive answer, since only a page that the server
        // rendered for that user can show them as logged in. The opposite is not definitive, because the displayed
        // page may not be a wiki page (or not be skinned) and thus not show any login state at all, so it only means
        // that we have to load a wiki page and ask again, which is what the block below does.
        if (!username.equals(getLoggedInUserName())) {
            // Get rid of the currently displayed page before switching the user, see unloadCurrentPage().
            unloadCurrentPage();

            // ensure to be on a wiki page before performing check on the username.
            getDriver().get(getURL("XWiki", "Register", "register", "_=" + new Date().getTime()));
            if (!username.equals(getLoggedInUserName())) {
                // The Register page loaded above is now the page we're leaving behind, so unload it in turn before
                // actually switching the user.
                unloadCurrentPage();

                // Log in and direct to the Register page again, so that we can check below that the login succeeded
                // and re-cache the CSRF token without any extra page load.
                String destUrl = getURL("XWiki", "Register", "register", "_=" + new Date().getTime());
                getDriver().get(getURLToLoginAndGotoPage(username, password, destUrl));

                if (checkLoginSuccess && !getDriver().getCurrentUrl().startsWith(destUrl)) {
                    throw new RuntimeException(
                        String.format("Login failed with credentials: [%s] / [%s]. Was expecting to be on URL [%s] but "
                            + "was on [%s]. Page source is [%s]", username, password, destUrl,
                            getDriver().getCurrentUrl(), getDriver().getPageSource()));

                }
            }
        }

        // Whether we logged in or not, a fully skinned wiki page is displayed (the page that was already displayed
        // when the requested user was already logged in, otherwise the Register page loaded above or the one the login
        // redirected to), so re-cache the CSRF token for the current user without any extra page load. Doing this also
        // when no login was performed is important because the cached token may belong to a different user, in which
        // case the server rejects it: e.g. createUserAndLogin() caches the token of the user it creates, so a
        // subsequent login as the user that was logged in before it would otherwise keep using that token.
        recacheSecretTokenFromDisplayedPage();

        if (pageURL != null) {
            // Go to the page asked, whether a login was needed or not: callers of this method expect to end up on that
            // page in both cases.
            getDriver().get(pageURL);
        }

        // When no page is asked we stay on the page that is already displayed: either the one the caller was on when
        // the requested user turned out to be already logged in, or the Register page. Both are fully skinned, so they
        // show the login state on screenshots and screen recordings, unlike a blank xpage=plain page.

        // Always synchronize the REST client credentials with the requested user, even when the browser was already
        // logged in as that user and thus skipped the browser login above. The browser session and the REST client
        // credentials are independent states, so if the synchronization were done only inside the branch above the
        // REST client could stay authenticated as a different user than the browser: e.g. createUserAndLogin() can
        // leave the browser logged in as the previous user (typically superadmin) while switching the REST user, and a
        // subsequent login as that same browser user would then skip the branch and keep the wrong REST credentials.
        setDefaultCredentials(username, password);
    }

    /**
     * Unload the currently displayed page, making sure that none of the requests it triggered can still be in flight
     * when the authenticated user changes.
     * <p>
     * Such a request reaches the server carrying the cookies of the previous user. If it arrives after the login
     * invalidated that user's session (which XWiki does whenever the user changes), it gets a brand new session, is
     * re-authenticated as the previous user from the persistent login cookies it carries, and the session cookie sent
     * back with its response silently reverts the whole browser to the previous user. The symptoms are then confusing
     * and unrelated: the CSRF token cached for the new user no longer matches, and modifications performed through the
     * browser are silently dropped.
     * <p>
     * Navigating away cancels the pending requests of the unloaded page, but the requests that the page sends
     * <em>because</em> it is being left (XWiki releases the document lock and restores the UI locale that way) are sent
     * through {@code navigator.sendBeacon()}, i.e. as requests that are designed to outlive the page that sent them.
     * Those requests must still reach the server, otherwise stale document locks and locales are left behind and later
     * tests fail on a page that is "currently locked by" the previous user or that is displayed in the wrong language.
     * So instead of letting the navigation below trigger them, we send them ourselves and wait for them while the page
     * is still alive, which guarantees both that they reach the server and that they do so before the authenticated
     * user changes.
     */
    private void unloadCurrentPage()
    {
        try {
            // Replace the beacons, which we cannot wait for, by regular requests that we can wait for, then fire the
            // events that the page-leave handlers listen to (see lock.js and XWiki.InplaceEditing) ourselves. The page
            // is still alive at this point, so this is an ordinary request context: nothing is cut short and the
            // browser doesn't block us like it does for requests sent while a page is being dismissed.
            Object sentRequests = getDriver().executeAsyncScript("""
                const done = arguments[arguments.length - 1];
                const requests = [];
                navigator.sendBeacon = (url, data) => {
                  requests.push(fetch(url, {method: 'POST', body: data, credentials: 'same-origin', keepalive: true})
                    .then(response => url + ' -> ' + response.status, error => url + ' -> ' + error));
                  return true;
                };
                // Only 'pagehide' is fired, not 'unload': Firefox destroys the execution context of this script when
                // an 'unload' event is dispatched, and all the page-leave handlers listen to both events anyway.
                window.dispatchEvent(new Event('pagehide'));
                // Never wait longer than the script timeout, a beacon request isn't worth failing a test for.
                const timeout = new Promise(resolve => setTimeout(() => resolve(['<timeout>']), 10000));
                Promise.race([Promise.all(requests), timeout]).then(results => {
                  // The page is really unloaded below, and beacons sent from that point on cannot be waited for
                  // anymore, so drop them rather than leaving a request in flight while the user changes.
                  navigator.sendBeacon = () => true;
                  done(results);
                });
                """);
            LOGGER.debug("Sent the requests of the page being unloaded: {}", sentRequests);
        } catch (WebDriverException e) {
            // Not a reason to fail the test: unloading the page below still cancels all the other pending requests.
            LOGGER.warn("Failed to send the requests of the page being unloaded, some tests might be flaky.", e);
        }

        // Navigating to a blank page unloads the current page without triggering any request of its own.
        getDriver().get("about:blank");
    }

    /**
     * Consider using setSession(null) because it will drop the cookies which is faster than invoking a logout action.
     */
    public String getURLToLogout()
    {
        return getURL("XWiki", "XWikiLogin", "logout");
    }

    public String getURLToLoginAsAdmin()
    {
        return getURLToLoginAs(ADMIN_CREDENTIALS.getUserName(), ADMIN_CREDENTIALS.getPassword());
    }

    public String getURLToLoginAsSuperAdmin()
    {
        return getURLToLoginAs(SUPER_ADMIN_CREDENTIALS.getUserName(), SUPER_ADMIN_CREDENTIALS.getPassword());
    }

    public String getURLToLoginAs(final String username, final String password)
    {
        return getURLToLoginAndGotoPage(username, password, null);
    }

    /**
     * @param pageURL the URL of the page to go to after logging in.
     * @return URL to accomplish login and goto.
     */
    public String getURLToLoginAsAdminAndGotoPage(final String pageURL)
    {
        return getURLToLoginAndGotoPage(ADMIN_CREDENTIALS.getUserName(), ADMIN_CREDENTIALS.getPassword(), pageURL);
    }

    /**
     * @param pageURL the URL of the page to go to after logging in.
     * @return URL to accomplish login and goto.
     */
    public String getURLToLoginAsSuperAdminAndGotoPage(final String pageURL)
    {
        return getURLToLoginAndGotoPage(SUPER_ADMIN_CREDENTIALS.getUserName(), SUPER_ADMIN_CREDENTIALS.getPassword(),
            pageURL);
    }

    /**
     * @param username the name of the user to log in as.
     * @param password the password for the user to log in.
     * @param pageURL the URL of the page to go to after logging in.
     * @return URL to accomplish login and goto.
     */
    public String getURLToLoginAndGotoPage(final String username, final String password, final String pageURL)
    {
        Map<String, String> parameters = new HashMap<String, String>()
        {
            {
                put("j_username", username);
                put("j_password", password);
                if (pageURL != null && pageURL.length() > 0) {
                    put("xredirect", pageURL);
                }
            }
        };
        return getURL("XWiki", "XWikiLogin", "loginsubmit", parameters);
    }

    /**
     * @return URL to a non existent page that loads very fast (we are using plain mode so that we don't even have to
     *         display the skin ;))
     */
    public String getURLToNonExistentPage()
    {
        return getURL("NonExistentSpace", "NonExistentPage", "view", "xpage=plain");
    }

    /**
     * After successful completion of this function, you are guaranteed to be logged in as the given user and on the
     * page passed in pageURL.
     */
    public void assertOnPage(final String pageURL)
    {
        final String pageURI = pageURL.replaceAll("\\?.*", "");
        getDriver().waitUntilCondition(new ExpectedCondition<Boolean>()
        {
            @Override
            public Boolean apply(WebDriver driver)
            {
                return getDriver().getCurrentUrl().contains(pageURI);
            }
        });
    }

    public String getLoggedInUserName()
    {
        By userAvatarInDrawer = By.id("tmUser");
        if (!getDriver().hasElementWithoutWaiting(userAvatarInDrawer)) {
            // Guest
            return null;
        }

        WebElement element = getDriver().findElementWithoutWaiting(userAvatarInDrawer);
        String href = element.getAttribute("href");
        String loggedInUserName = href.substring(href.lastIndexOf("/") + 1);

        // Return
        return loggedInUserName;
    }

    public void createUserAndLogin(final String username, final String password, Object... properties)
    {
        // Don't navigate to any page after logging in: the login redirect already lands on the Register page (see
        // createUserAndLoginWithRedirect) which is a fully-skinned, meaningful page for screenshots and screen
        // recordings, and callers navigate to the page they actually want to test right afterwards anyway. Loading a
        // throw-away page here would only add a page load and, being a blank xpage=plain page, would hide the login
        // state from screen recordings.
        createUserAndLoginWithRedirect(username, password, null, properties);
    }

    public void createUserAndLoginWithRedirect(final String username, final String password, String url,
        Object... properties)
    {
        // Get rid of the currently displayed page before switching the user below, see unloadCurrentPage().
        unloadCurrentPage();

        // Register the user and, in the same server-side redirect chain (register -> loginsubmit -> destination), log
        // in. We land on the Register page rather than on a throw-away page for two reasons: it lets us verify below
        // that the login actually succeeded (loginsubmit only redirects to its destination on success) and it lets us
        // re-cache the CSRF token for the new user's session in place, without any extra page load.
        String loginDestURL = getURL("XWiki", "Register", "register", "_=" + new Date().getTime());
        registerUser(username, password, getURLToLoginAndGotoPage(username, password, loginDestURL));

        // On a failed login, loginsubmit responds with 401 and does not redirect, so the browser stays on the
        // loginsubmit URL instead of reaching loginDestURL. Fail fast with a helpful message rather than silently
        // continuing as guest, which would otherwise surface as a confusing, unrelated failure later in the test.
        if (!Strings.CS.startsWith(getDriver().getCurrentUrl(), loginDestURL)) {
            throw new IllegalStateException(String.format(
                "Failed to create and log in user [%s]. Was expecting to be on URL [%s] but was on [%s]. Page source "
                    + "is [%s].", username, loginDestURL, getDriver().getCurrentUrl(), getDriver().getPageSource()));
        }

        // We're on the Register page: re-cache the CSRF token for the new user's session (the token cached for the
        // previous user is no longer valid) before it's used e.g. by updateObject below.
        recacheSecretTokenFromDisplayedPage();

        if (properties.length > 0) {
            updateObject("XWiki", username, USER_CLASS_NAME, 0, properties);

            // The properties are applied through the browser, using the CSRF token cached above, and a failed CSRF
            // check isn't reported as an error: the save action just redirects to the resubmit template and the
            // properties are silently not applied. Fail fast rather than letting the test run with a user that lacks
            // the properties it asked for, which would surface as a confusing, unrelated failure later on.
            String currentURL = getDriver().getCurrentUrl();
            if (Strings.CS.contains(currentURL, "xpage=resubmit")) {
                throw new IllegalStateException(String.format(
                    "Failed to set the properties %s of the user [%s]: the CSRF check of the save request failed and "
                        + "the browser was redirected to [%s]. This usually means that the browser isn't authenticated "
                        + "as [%s] anymore, in which case the CSRF token cached for that user is rejected.",
                    Arrays.toString(properties), username, currentURL, username));
            }
        }

        setDefaultCredentials(username, password);

        if (url != null) {
            getDriver().get(url);
        }
    }

    public void createUser(final String username, final String password, String redirectURL, Object... properties)
    {
        registerUser(username, password, redirectURL);
        recacheSecretToken();
        if (properties.length > 0) {
            updateObject("XWiki", username, USER_CLASS_NAME, 0, properties);
        }
    }

    private void registerUser(final String username, final String password, String redirectURL)
    {
        Map<String, String> parameters = new HashMap<String, String>();
        parameters.put("register", "1");
        parameters.put("xwikiname", username);
        parameters.put("register_password", password);
        parameters.put("register2_password", password);
        parameters.put("register_email", "");
        if (!StringUtils.isEmpty(redirectURL)) {
            parameters.put("xredirect", redirectURL);
        }
        parameters.put("form_token", getSecretToken());
        getDriver().get(getURL("XWiki", "Register", "register", parameters));
    }

    /**
     * Creates the {@code Admin} user ({@link #ADMIN_CREDENTIALS}) on the current wiki, or resets its password and
     * makes it active again when it already exists, makes it a member of {@code XWiki.XWikiAllGroup} and
     * {@code XWiki.XWikiAdminGroup}, allows that group the admin right on the current wiki and logs in as
     * {@code Admin}. Every call applies the group memberships and the right again, so that {@code Admin} is an admin
     * even when a previous test removed them, but adds them only when they're missing. The user and its rights are
     * set up with the {@link #getPrivilegedCredentials() privileged credentials}, whoever is logged in.
     * <p>
     * Prefer {@link #loginAs(StandardUser, Object...)} with {@link StandardUser#ADMIN} in new tests: the rights given
     * here go to the whole {@code XWiki.XWikiAdminGroup}, which the standard flavor also allows the programming right
     * on the main wiki, so {@code Admin} isn't an admin without programming right in every test environment.
     *
     * @since 12.2
     */
    public void createAdminUser()
    {
        createAdminUser(false);
    }

    /**
     * Same as {@link #createAdminUser()}, also allowing the programming right to {@code XWiki.XWikiAdminGroup} when
     * {@code programming} is {@code true}. That right is never taken back: every member of the group keeps it in the
     * tests executed afterwards on the same wiki, including those calling {@link #createAdminUser()}.
     *
     * @param programming {@code true} to also allow the programming right to {@code XWiki.XWikiAdminGroup}
     * @since 15.1RC1
     * @since 14.10.5
     * @deprecated use {@link #loginAs(StandardUser, Object...)} with {@link StandardUser#PROGRAMMING_ADMIN}, which
     *     grants the programming right to its own user only
     */
    @Deprecated(since = "17.10.17,18.4.11,18.10.2,19.0.0RC1")
    public void createAdminUser(boolean programming)
    {
        String username = ADMIN_CREDENTIALS.getUserName();
        try {
            rest().runAsPrivileged(rest -> {
                LocalDocumentReference userReference = new LocalDocumentReference(XWIKI_SPACE, username);
                if (rest.exists(userReference)) {
                    // Reset the password and mark the user active (a real Admin user is active), so that queries
                    // filtering on active users (for example the user suggestion query) return this user.
                    Page userPage = rest.page(userReference);
                    userPage.setObjects(new org.xwiki.rest.model.jaxb.Objects());
                    org.xwiki.rest.model.jaxb.Object userObject = RestTestUtils.object(USER_CLASS_NAME);
                    userObject.getProperties()
                        .add(RestTestUtils.property("password", ADMIN_CREDENTIALS.getPassword()));
                    userObject.getProperties().add(RestTestUtils.property("active", "1"));
                    userPage.getObjects().getObjectSummaries().add(userObject);
                    rest.save(userPage);
                    rest.addUserToGroup(ALL_GROUP_REFERENCE, username);
                } else {
                    // Also adds the user to XWiki.XWikiAllGroup.
                    rest.createUser(ADMIN_CREDENTIALS);
                }
                rest.addUserToGroup(ADMIN_GROUP_REFERENCE, username);

                DocumentReference preferencesReference =
                    new DocumentReference(getCurrentWiki(), XWIKI_SPACE, XWIKI_PREFERENCES);
                allowGlobalRightToGroupIfMissing(rest, preferencesReference, "admin");
                if (programming) {
                    allowGlobalRightToGroupIfMissing(rest, preferencesReference, "programming");
                }
            });
        } catch (Exception e) {
            fail(String.format("Failed to set up the user [%s]", username), e);
        }

        loginAsAdmin();
    }

    /**
     * Returns the credentials of the given standard user, without logging in, creating the user on the main wiki with
     * its rights there only if it doesn't exist yet: the first call creates it and later calls reuse it without
     * changing anything. Use it to perform REST calls as that user (see
     * {@link RestTestUtils#runAs(XWikiCredentials, RestTestUtils.RestActions)}), or to refer to it in a fixture.
     * The user and its rights are set up with the {@link #getPrivilegedCredentials() privileged credentials}, whoever
     * is logged in.
     * <p>
     * The standard user is a user of the main wiki whatever the current wiki, so that a test gets the same user
     * whichever page it displayed last. Its rights apply only on the main wiki: a test executed on a subwiki gets them
     * there too with {@link #getOrCreateStandardUser(StandardUser, WikiReference, Object...)}, or uses a user of the
     * subwiki with {@link #getOrCreateLocalStandardUser(StandardUser, WikiReference, Object...)}.
     * <p>
     * Settings passed as {@code properties} give a variant of the standard user, created with these properties and
     * named after them, so that every combination of settings is a distinct user shared by the tests asking for it.
     * For example {@code getOrCreateStandardUser(StandardUser.SIMPLE, "usertype", "Advanced", "editor", "Wysiwyg")}
     * returns the user {@code TestUser_editor-Wysiwyg_usertype-Advanced}, whatever the order of the settings.
     *
     * @param user the standard user to get, created if it doesn't exist yet
     * @param properties the properties of the {@code XWiki.XWikiUsers} object of the variant to get (name1, value1,
     *     name2, value2, ...), for example {@code "usertype", "Advanced"}; none for the standard user itself. The
     *     {@code password} and {@code active} properties can't be set, since the returned credentials must log in
     * @return the credentials of the user, whose name is {@link StandardUser#getUserName()} followed by the settings,
     *     if any
     * @throws IllegalArgumentException if {@code properties} aren't name/value pairs or set {@code password} or
     *     {@code active}
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials getOrCreateStandardUser(StandardUser user, Object... properties)
    {
        XWikiCredentials credentials =
            new XWikiCredentials(getStandardUserName(user, properties), STANDARD_USER_PASSWORD);
        setUpStandardUser(user, MAIN_WIKI_NAME, credentials, properties);

        return credentials;
    }

    /**
     * Same as {@link #getOrCreateStandardUser(StandardUser, Object...)}, also granting the rights of the standard user
     * on the given wiki, for a test executed on a subwiki (for example with {@code @WikisSource}). The user remains a
     * user of the main wiki. The rights are granted in the {@code XWiki.XWikiPreferences} page of the given wiki only
     * if the user doesn't have them there yet, with the {@link #getPrivilegedCredentials() privileged credentials}.
     * <p>
     * On a subwiki, {@link StandardUser#ADMIN} and {@link StandardUser#PROGRAMMING_ADMIN} are allowed the admin right
     * but aren't made members of the subwiki's {@code XWiki.XWikiAdminGroup}. The programming right needs no grant
     * there: it's only set on the main wiki, and the main wiki rule applies to every wiki (allowed for
     * {@link StandardUser#PROGRAMMING_ADMIN}, denied for {@link StandardUser#ADMIN}).
     *
     * @param user the standard user to get, created if it doesn't exist yet
     * @param wiki the wiki on which the standard user must have its rights, for example {@code wiki1}; nothing more is
     *     done for the main wiki
     * @param properties the properties of the variant of the standard user to get (name1, value1, name2, value2,
     *     ...), for example {@code "usertype", "Advanced"}; none for the standard user itself
     * @return the credentials of the user
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials getOrCreateStandardUser(StandardUser user, WikiReference wiki, Object... properties)
    {
        XWikiCredentials credentials = getOrCreateStandardUser(user, properties);

        String subwikiRights = getSubwikiRights(user);
        if (subwikiRights != null && !MAIN_WIKI_NAME.equals(wiki.getName())) {
            String username = credentials.getUserName();
            // The user belongs to the main wiki, so it's referenced with its wiki in the rights of the subwiki.
            String userReference = MAIN_WIKI_NAME + ':' + XWIKI_SPACE + '.' + username;
            DocumentReference preferencesReference = new DocumentReference(wiki.getName(), XWIKI_SPACE,
                XWIKI_PREFERENCES);
            try {
                rest().runAsPrivileged(rest -> {
                    if (!hasGlobalRight(rest, preferencesReference, "users", userReference, subwikiRights)) {
                        setRights(preferencesReference, GLOBAL_RIGHTS_CLASS_NAME, null, userReference,
                            subwikiRights, true);
                    }
                });
            } catch (Exception e) {
                fail(String.format("Failed to grant the rights of the standard user [%s] on the wiki [%s]", username,
                    wiki.getName()), e);
            }
        }

        return credentials;
    }

    /**
     * Returns the credentials of the given standard user as a user of the given wiki, without logging in, creating the
     * user on that wiki with its rights there only if it doesn't exist yet: the first call creates it and later calls
     * reuse it without changing anything. Use it when a test needs a user of a subwiki rather than a user of the main
     * wiki having rights on the subwiki (see {@link #getOrCreateStandardUser(StandardUser, WikiReference, Object...)}).
     * Its name is the one of the standard user prefixed with {@code Local}, for example {@code LocalTestScriptUser},
     * since a user of a subwiki takes precedence over the user of the main wiki having the same name when logging in
     * on that subwiki.
     *
     * @param user the standard user to get, created if it doesn't exist yet; {@link StandardUser#PROGRAMMING_ADMIN}
     *     only on the main wiki, since the programming right can only be granted there
     * @param wiki the wiki of the user, for example {@code wiki1}
     * @param properties the properties of the variant of the standard user to get (name1, value1, name2, value2,
     *     ...), for example {@code "usertype", "Advanced"}; none for the standard user itself
     * @return the credentials of the user, whose name is {@code Local} followed by {@link StandardUser#getUserName()}
     *     and by the settings, if any
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials getOrCreateLocalStandardUser(StandardUser user, WikiReference wiki, Object... properties)
    {
        if (user == StandardUser.PROGRAMMING_ADMIN && !MAIN_WIKI_NAME.equals(wiki.getName())) {
            throw new IllegalArgumentException(String.format(
                "The programming right can't be granted on the subwiki [%s], only on the main wiki", wiki.getName()));
        }

        XWikiCredentials credentials =
            new XWikiCredentials(LOCAL_USER_PREFIX + getStandardUserName(user, properties), STANDARD_USER_PASSWORD);
        setUpStandardUser(user, wiki.getName(), credentials, properties);

        return credentials;
    }

    /**
     * Creates the given standard user if it doesn't exist yet (see {@link #getOrCreateStandardUser(StandardUser,
     * Object...)}) and logs in as that user, both in the browser and for the REST calls.
     *
     * @param user the standard user to log in as
     * @param properties the properties of the variant of the standard user to log in as (name1, value1, name2,
     *     value2, ...), for example {@code "editor", "Wysiwyg"}; none for the standard user itself
     * @return the credentials of the user logged in
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials loginAs(StandardUser user, Object... properties)
    {
        return loginOnWiki(MAIN_WIKI_NAME, getOrCreateStandardUser(user, properties));
    }

    /**
     * Same as {@link #loginAs(StandardUser, Object...)}, also granting the rights of the standard user on the given
     * wiki: see {@link #getOrCreateStandardUser(StandardUser, WikiReference, Object...)}.
     *
     * @param user the standard user to log in as
     * @param wiki the wiki on which the standard user must have its rights, for example {@code wiki1}; nothing more is
     *     done for the main wiki
     * @param properties the properties of the variant of the standard user to log in as (name1, value1, name2,
     *     value2, ...), for example {@code "editor", "Wysiwyg"}; none for the standard user itself
     * @return the credentials of the user logged in
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials loginAs(StandardUser user, WikiReference wiki, Object... properties)
    {
        return loginOnWiki(MAIN_WIKI_NAME, getOrCreateStandardUser(user, wiki, properties));
    }

    /**
     * Creates the given standard user as a user of the given wiki if it doesn't exist yet (see
     * {@link #getOrCreateLocalStandardUser(StandardUser, WikiReference, Object...)}) and logs in as that user on that
     * wiki, both in the browser and for the REST calls.
     *
     * @param user the standard user to log in as; {@link StandardUser#PROGRAMMING_ADMIN} only on the main wiki
     * @param wiki the wiki of the user, for example {@code wiki1}
     * @param properties the properties of the variant of the standard user to log in as (name1, value1, name2,
     *     value2, ...), for example {@code "editor", "Wysiwyg"}; none for the standard user itself
     * @return the credentials of the user logged in
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.2
     * @since 19.0.0RC1
     */
    public XWikiCredentials loginAsLocal(StandardUser user, WikiReference wiki, Object... properties)
    {
        return loginOnWiki(wiki.getName(), getOrCreateLocalStandardUser(user, wiki, properties));
    }

    private void setUpStandardUser(StandardUser user, String wiki, XWikiCredentials credentials,
        Object... properties)
    {
        String username = credentials.getUserName();
        // Ask the wiki rather than remember which users were created: a test module starts its own wiki, and a test
        // may delete pages.
        try {
            runOnWiki(wiki, () -> rest().runAsPrivileged(rest -> {
                if (!rest.exists(new LocalDocumentReference(XWIKI_SPACE, username))) {
                    rest.createUser(credentials, properties);
                    grantStandardUserRights(rest, user, username);
                }
            }));
        } catch (Exception e) {
            fail(String.format("Failed to set up the standard user [%s] on the wiki [%s]", username, wiki), e);
        }
    }

    private XWikiCredentials loginOnWiki(String wiki, XWikiCredentials credentials)
    {
        try {
            runOnWiki(wiki, () -> login(credentials.getUserName(), credentials.getPassword()));
        } catch (Exception e) {
            fail(String.format("Failed to log in as [%s] on the wiki [%s]", credentials.getUserName(), wiki), e);
        }

        return credentials;
    }

    /**
     * Runs the given actions with the given wiki as current wiki, which the methods taking a reference without wiki
     * use, then restores the current wiki, which {@link #gotoPage(EntityReference)} changes to the wiki of the page.
     */
    private void runOnWiki(String wiki, WikiActions actions) throws Exception
    {
        String previousWiki = this.currentWiki;
        this.currentWiki = wiki;
        try {
            actions.run();
        } finally {
            this.currentWiki = previousWiki;
        }
    }

    @FunctionalInterface
    private interface WikiActions
    {
        void run() throws Exception;
    }

    private String getSubwikiRights(StandardUser user)
    {
        switch (user) {
            case SCRIPT:
                return "script";
            case ADMIN:
            case PROGRAMMING_ADMIN:
                return "admin";
            default:
                // A simple user only gets the rights that the subwiki gives to every user.
                return null;
        }
    }

    private void allowGlobalRightToGroupIfMissing(RestTestUtils rest, DocumentReference preferencesReference,
        String right) throws Exception
    {
        if (!hasGlobalRight(rest, preferencesReference, "groups", ADMIN_GROUP_NAME, right)) {
            setRights(preferencesReference, GLOBAL_RIGHTS_CLASS_NAME, ADMIN_GROUP_NAME, null, right, true);
        }
    }

    /**
     * Checks whether a {@code XWiki.XWikiGlobalRights} object of the given preferences page allows the given right to
     * exactly the given users or groups.
     *
     * @param rest the REST utilities to use
     * @param preferencesReference the reference of the {@code XWiki.XWikiPreferences} page to look into
     * @param property the property holding the entities the rule applies to, {@code users} or {@code groups}
     * @param entities the expected value of that property, for example {@code XWiki.XWikiAdminGroup}
     * @param right the right to look for, for example {@code admin}; a rule allowing it together with other rights
     *     matches too
     * @return {@code true} if such an allow rule exists
     * @throws Exception if the preferences page or one of its objects can't be read
     */
    private boolean hasGlobalRight(RestTestUtils rest, DocumentReference preferencesReference, String property,
        String entities, String right) throws Exception
    {
        Page preferences = rest.get(preferencesReference, Map.of("objects", new Object[] {true}), false);
        if (preferences == null || preferences.getObjects() == null) {
            return false;
        }
        for (ObjectSummary summary : preferences.getObjects().getObjectSummaries()) {
            if (GLOBAL_RIGHTS_CLASS_NAME.equals(summary.getClassName())) {
                org.xwiki.rest.model.jaxb.Object rightsObject = rest.get(new ObjectReference(
                    GLOBAL_RIGHTS_CLASS_NAME + '[' + summary.getNumber() + ']', preferencesReference));
                String levels = Objects.toString(getPropertyValue(rightsObject, "levels"), "");
                if (entities.equals(getPropertyValue(rightsObject, property))
                    && Arrays.asList(levels.split("[,|]")).contains(right)
                    && "1".equals(getPropertyValue(rightsObject, "allow")))
                {
                    return true;
                }
            }
        }

        return false;
    }

    private String getPropertyValue(org.xwiki.rest.model.jaxb.Object object, String propertyName)
    {
        return object.getProperties().stream().filter(property -> propertyName.equals(property.getName()))
            .map(Property::getValue).findFirst().orElse(null);
    }

    private String getStandardUserName(StandardUser user, Object... properties)
    {
        if (properties.length % 2 != 0) {
            throw new IllegalArgumentException(String.format(
                "The properties of the standard user [%s] must be name/value pairs, got %s", user,
                Arrays.toString(properties)));
        }
        for (int i = 0; i < properties.length; i += 2) {
            String name = String.valueOf(properties[i]);
            if (RESERVED_STANDARD_USER_PROPERTIES.contains(name)) {
                throw new IllegalArgumentException(String.format(
                    "The property [%s] of the standard user [%s] can't be set: all the standard users are active and"
                        + " have the same password, so that the returned credentials can log in", name, user));
            }
        }

        // Sort the settings so that the same settings passed in another order give the same user.
        Map<String, String> settings = new TreeMap<>();
        for (int i = 0; i < properties.length; i += 2) {
            settings.put(String.valueOf(properties[i]), String.valueOf(properties[i + 1]));
        }

        StringBuilder username = new StringBuilder(user.getUserName());
        // Keep only letters and digits from the settings: a dot would be taken as a space separator in the reference
        // of the user's profile page.
        settings.forEach((name, value) -> username.append('_').append(name.replaceAll("[^A-Za-z0-9]", ""))
            .append('-').append(value.replaceAll("[^A-Za-z0-9]", "")));

        return username.toString();
    }

    /**
     * Grants a standard user its rights on the current wiki. {@link StandardUser#ADMIN} is denied the programming
     * right at the user level, so it never has the programming right, even where {@code XWiki.XWikiAdminGroup} has it
     * (for example in the flavor tests, since the standard flavor allows it to that group on the main wiki, or after
     * {@link #createAdminUser(boolean)}): a rule for a user wins over a rule for one of its groups at the same level.
     *
     * @param rest the REST utilities to use
     * @param user the standard user to grant the rights of
     * @param username the name of the user, which differs from the standard user name for a variant
     * @throws Exception if the user can't be added to a group
     */
    private void grantStandardUserRights(RestTestUtils rest, StandardUser user, String username) throws Exception
    {
        // Grant the rights to the user itself rather than to a group, so that they don't leak to the other members.
        String userReference = XWIKI_SPACE + '.' + username;
        switch (user) {
            case SCRIPT:
                setGlobalRights(null, userReference, "script", true);
                break;
            case ADMIN:
                rest.addUserToGroup(ADMIN_GROUP_REFERENCE, username);
                setGlobalRights(null, userReference, "admin", true);
                // Deny the programming right at the user level so that it never has it, even where
                // XWiki.XWikiAdminGroup has it (see the Javadoc of this method).
                setGlobalRights(null, userReference, "programming", false);
                break;
            case PROGRAMMING_ADMIN:
                rest.addUserToGroup(ADMIN_GROUP_REFERENCE, username);
                setGlobalRights(null, userReference, "admin,programming", true);
                break;
            default:
                // A simple user only gets the rights of XWiki.XWikiAllGroup, which it's added to when created.
                break;
        }
    }

    /**
     * Add or update a {@code XWikiGlobalRights} xobject to the current wiki's {@code XWikiPreferences} document.
     *
     * @param groups the comma-separated list of groups that will have the rights (e.g. {@code XWiki.XWikiAdminGroup}.
     *               Can be empty or null
     * @param users the comma-separated list of users that will have the rights (e.g. {@code XWiki.Admin}. Can be
     *              empty of null
     * @param rights the comma-separated list of rights to give (e.g. {@code edit,admin})
     * @param enabled true if the rights should be allowed, false if they should be disabled
     * @since 12.2
     */
    public void setGlobalRights(String groups, String users, String rights, boolean enabled)
    {
        setRights(new LocalDocumentReference("XWiki", "XWikiPreferences"), GLOBAL_RIGHTS_CLASS_NAME, groups, users,
            rights, enabled);
    }

    /**
     * Add or update a {@code XWikiRights} xobject to the document specified in the passed entity reference.
     *
     * @param entityReference the reference to the document for which to set rights for
     * @param groups the comma-separated list of groups that will have the rights (e.g. {@code XWiki.XWikiAdminGroup}.
     *               Can be empty or null
     * @param users the comma-separated list of users that will have the rights (e.g. {@code XWiki.Admin}. Can be
     *              empty of null
     * @param rights the comma-separated list of rights to give (e.g. {@code edit,admin})
     * @param enabled true if the rights should be allowed, false if they should be denied
     * @since 12.2
     */
    public void setRights(EntityReference entityReference, String groups, String users, String rights, boolean enabled)
    {
        setRights(entityReference, "XWiki.XWikiRights", groups, users, rights, enabled);
    }

    /**
     * Add or update a {@code XWikiRights} xobject to the specified space reference.
     *
     * @param space the reference to the space for which to set rights for
     * @param groups the comma-separated list of groups that will have the rights (e.g. {@code XWiki.XWikiAdminGroup}.
     *               Can be empty or null
     * @param users the comma-separated list of users that will have the rights (e.g. {@code XWiki.Admin}. Can be
     *              empty of null
     * @param rights the comma-separated list of rights to give (e.g. {@code edit,admin})
     * @param enabled true if the rights should be allowed, false if they should be denied
     * @since 14.10
     */
    public void setRightsOnSpace(SpaceReference space, String groups, String users, String rights, boolean enabled)
    {
        DocumentReference documentReference = new DocumentReference("WebPreferences", space);
        setRights(documentReference, "XWiki.XWikiGlobalRights", groups, users, rights, enabled);
    }

    private void setRights(EntityReference entityReference, String rightClassName, String groups, String users,
        String rights, boolean enabled)
    {
        // Normalize users and groups
        String normalizedUsers = users == null ? "" : users;
        String normalizedGroups = groups == null ? "" : groups;

        // Add new rights object
        try {
            rest().addObject(entityReference, rightClassName,
                "groups", normalizedGroups,
                "users", normalizedUsers,
                "levels", rights,
                "allow", enabled ? 1 : 0);
        } catch (Exception e) {
            fail("Failed to add rights object of class [" + rightClassName + "] with groups [" + normalizedGroups
                + "], users [" + normalizedUsers + "], rights [" + rights + "] and enabled [" + enabled + "]", e);
        }
    }

    /**
     * Attempt to navigate to the specified page without waiting for the page to load. This is useful for instance when
     * leaving the current page triggers a confirmation alert that you want to accept or dismiss.
     * 
     * @param reference the reference of the page to go to
     * @since 16.10.6
     * @since 17.3.0RC1
     */
    public void gotoPageWithoutWaiting(EntityReference reference)
    {
        getDriver().executeScript("window.location.href = arguments[0]", getURL(reference));
    }

    public ViewPage gotoPage(String space, String page)
    {
        gotoPage(space, page, "view");
        return new ViewPage();
    }

    /**
     * @since 7.2M2
     */
    public ViewPage gotoPage(EntityReference reference)
    {
        gotoPage(reference, "view");
        return new ViewPage();
    }

    public void gotoPage(String space, String page, String action)
    {
        gotoPage(space, page, action, "");
    }

    /**
     * @since 7.2M2
     */
    public void gotoPage(EntityReference reference, String action)
    {
        gotoPage(reference, action, "");
    }

    /**
     * @since 3.5M1
     */
    public void gotoPage(String space, String page, String action, Object... queryParameters)
    {
        gotoPage(space, page, action, toQueryString(queryParameters));
    }

    /**
     * @since 11.3RC1
     */
    public void gotoPage(EntityReference reference, String action, Object... queryParameters)
    {
        gotoPage(reference, action, toQueryString(queryParameters));
    }

    public void gotoPage(String space, String page, String action, Map<String, ?> queryParameters)
    {
        gotoPage(Collections.singletonList(space), page, action, queryParameters);
    }

    /**
     * @since 7.2M2
     */
    public void gotoPage(List<String> spaces, String page, String action, Map<String, ?> queryParameters)
    {
        gotoPage(spaces, page, action, toQueryString(queryParameters));
    }

    /**
     * @since 7.2M2
     */
    public void gotoPage(EntityReference reference, String action, Map<String, ?> queryParameters)
    {
        gotoPage(reference, action, toQueryString(queryParameters));
    }

    public void gotoPage(String space, String page, String action, String queryString)
    {
        gotoPage(Collections.singletonList(space), page, action, queryString);
    }

    /**
     * @since 7.2M2
     */
    public void gotoPage(List<String> spaces, String page, String action, String queryString)
    {
        gotoPage(getURL(spaces, page, action, queryString));
    }

    /**
     * @since 7.2M2
     */
    public void gotoPage(EntityReference reference, String action, String queryString)
    {
        gotoPage(reference, action, queryString, null);
    }

    /**
     * @since 10.9
     */
    public void gotoPage(EntityReference reference, String action, String queryString, String fragment)
    {
        gotoPage(getURL(reference, action, queryString, fragment));

        // Update current wiki
        EntityReference wikiReference = reference.extractReference(EntityType.WIKI);
        if (wikiReference != null) {
            this.currentWiki = wikiReference.getName();
        }
    }

    public void gotoPage(String url)
    {
        getDriver().get(url);
    }

    public String getURLToDeletePage(String space, String page)
    {
        return getURL(space, page, "delete", "confirm=1");
    }

    /**
     * @since 7.2M2
     */
    public String getURLToDeletePage(EntityReference reference)
    {
        return getURLToDeletePage(reference, false);
    }

    /**
     * @since 12.9RC1
     */
    public String getURLToDeletePage(EntityReference reference, boolean affectChildren)
    {
        String queryString = "confirm=1&async=false";
        if (affectChildren) {
            queryString += "&affectChildren=true";
        }
        return getURL(reference, "delete", queryString);
    }

    /**
     * @param space the name of the space to delete
     * @return the URL that can be used to delete the specified pace
     * @since 4.5
     */
    public String getURLToDeleteSpace(String space)
    {
        return getURL(space, "WebHome", "deletespace", "confirm=1&async=false&affectChidlren=on");
    }

    /**
     * @param space the reference of the space to delete
     * @return the URL that can be used to delete the specified pace
     * @since 14.1RC1
     */
    public String getURLToDeleteSpace(EntityReference space)
    {
        return getURL(space, "WebHome", "deletespace", "confirm=1&async=false&affectChidlren=on");
    }

    public ViewPage createPage(String space, String page, String content, String title)
    {
        return createPage(Collections.singletonList(space), page, content, title);
    }

    /**
     * @since 11.5RC1
     * @since 11.3.1
     */
    public ViewPage createPage(EntityReference reference, String content)
    {
        return createPage(reference, content, this.serializeReference(reference), null);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(EntityReference reference, String content, String title)
    {
        return createPage(reference, content, title, null);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(List<String> spaces, String page, String content, String title)
    {
        return createPage(spaces, page, content, title, null);
    }

    public ViewPage createPage(String space, String page, String content, String title, String syntaxId)
    {
        return createPage(Collections.singletonList(space), page, content, title, syntaxId);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(EntityReference reference, String content, String title, String syntaxId)
    {
        return createPage(reference, content, title, syntaxId, null);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(List<String> spaces, String page, String content, String title, String syntaxId)
    {
        return createPage(spaces, page, content, title, syntaxId, null);
    }

    public ViewPage createPage(String space, String page, String content, String title, String syntaxId,
        String parentFullPageName)
    {
        return createPage(Collections.singletonList(space), page, content, title, syntaxId, parentFullPageName);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(List<String> spaces, String page, String content, String title, String syntaxId,
        String parentFullPageName)
    {
        Map<String, String> queryMap = new HashMap<String, String>();
        if (content != null) {
            queryMap.put("content", content);
        }
        if (title != null) {
            queryMap.put("title", title);
        }
        if (syntaxId != null) {
            queryMap.put("syntaxId", syntaxId);
        }
        if (parentFullPageName != null) {
            queryMap.put("parent", parentFullPageName);
        }
        gotoPage(spaces, page, "save", queryMap);
        return new ViewPage();
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPage(EntityReference reference, String content, String title, String syntaxId,
        String parentFullPageName)
    {
        Map<String, String> queryMap = new HashMap<>();
        if (content != null) {
            queryMap.put("content", content);
        }
        if (title != null) {
            queryMap.put("title", title);
        }
        if (syntaxId != null) {
            queryMap.put("syntaxId", syntaxId);
        }
        if (parentFullPageName != null) {
            queryMap.put("parent", parentFullPageName);
        }
        gotoPage(reference, "save", queryMap);
        return new ViewPage();
    }

    /**
     * @since 5.1M2
     */
    public ViewPage createPageWithAttachment(String space, String page, String content, String title, String syntaxId,
        String parentFullPageName, String attachmentName, InputStream attachmentData) throws Exception
    {
        return createPageWithAttachment(space, page, content, title, syntaxId, parentFullPageName, attachmentName,
            attachmentData, null);
    }

    /**
     * @since 5.1M2
     */
    public ViewPage createPageWithAttachment(String space, String page, String content, String title, String syntaxId,
        String parentFullPageName, String attachmentName, InputStream attachmentData,
        XWikiCredentials credentials) throws Exception
    {
        return createPageWithAttachment(Collections.singletonList(space), page, content, title, syntaxId,
            parentFullPageName, attachmentName, attachmentData, credentials);
    }

    /**
     * @since 7.2M2
     */
    public ViewPage createPageWithAttachment(List<String> spaces, String page, String content, String title,
        String syntaxId, String parentFullPageName, String attachmentName, InputStream attachmentData,
        XWikiCredentials credentials) throws Exception
    {
        ViewPage vp = createPage(spaces, page, content, title, syntaxId, parentFullPageName);
        attachFile(spaces, page, attachmentName, attachmentData, false, credentials);
        return vp;
    }

    /**
     * @since 5.1M2
     */
    public ViewPage createPageWithAttachment(String space, String page, String content, String title,
        String attachmentName, InputStream attachmentData) throws Exception
    {
        return createPageWithAttachment(space, page, content, title, null, null, attachmentName, attachmentData);
    }

    /**
     * @since 5.1M2
     */
    public ViewPage createPageWithAttachment(String space, String page, String content, String title,
        String attachmentName, InputStream attachmentData, XWikiCredentials credentials) throws Exception
    {
        ViewPage vp = createPage(space, page, content, title);
        attachFile(space, page, attachmentName, attachmentData, false, credentials);
        return vp;
    }

    /**
     * @since 12.2
     */
    public ViewPage createPageWithAttachment(EntityReference reference, String content, String title,
        String attachmentName, InputStream attachmentData, XWikiCredentials credentials) throws Exception
    {
        ViewPage vp = createPage(reference, content, title);
        attachFile(reference, attachmentName, attachmentData, false, credentials);
        return vp;
    }

    /**
     * @since 12.2
     */
    public ViewPage createPageWithAttachment(EntityReference reference, String content, String title,
        String attachmentName, InputStream attachmentData) throws Exception
    {
        return createPageWithAttachment(reference, content, title, attachmentName, attachmentData, null);
    }

    public void deletePage(String space, String page)
    {
        getDriver().get(getURLToDeletePage(space, page));
    }

    /**
     * @since 7.2M2
     */
    public void deletePage(EntityReference reference)
    {
        deletePage(reference, false);
    }

    /**
     * @since 12.9RC1
     */
    public void deletePage(EntityReference reference, boolean affectChildren)
    {
        getDriver().get(getURLToDeletePage(reference, affectChildren));
    }

    /**
     * @since 7.2M2
     */
    public EntityReference resolveDocumentReference(String referenceAsString)
    {
        return referenceResolver.resolve(referenceAsString, EntityType.DOCUMENT);
    }

    /**
     * @since 7.2M3
     */
    public EntityReference resolveSpaceReference(String referenceAsString)
    {
        return referenceResolver.resolve(referenceAsString, EntityType.SPACE);
    }

    /**
     * @since 7.2RC1
     */
    public String serializeReference(EntityReference reference)
    {
        return referenceSerializer.serialize(reference);
    }

    /**
     * @since 16.8.0RC1
     * @since 16.4.5
     * @since 15.10.14
     */
    public String serializeLocalReference(EntityReference reference)
    {
        return localReferenceSerializer.serialize(reference);
    }

    /**
     * Accesses the URL to delete the specified space.
     *
     * @param space the name of the space to delete
     * @since 4.5
     */
    public void deleteSpace(String space)
    {
        getDriver().get(getURLToDeleteSpace(space));
    }

    /**
     * Accesses the URL to delete the specified space.
     *
     * @param space the reference of the space to delete
     * @since 14.1RC1
     */
    public void deleteSpace(EntityReference space)
    {
        getDriver().get(getURLToDeleteSpace(space));
    }

    public boolean pageExists(String space, String page) throws Exception
    {
        return rest().exists(new LocalDocumentReference(space, page));
    }

    /**
     * @since 7.2M2
     */
    public boolean pageExists(List<String> spaces, String page) throws Exception
    {
        return rest().exists(new LocalDocumentReference(spaces, page));
    }

    /**
     * Get the URL to view a page.
     *
     * @param space the space in which the page resides.
     * @param page the name of the page.
     */
    public String getURL(String space, String page)
    {
        return getURL(space, page, "view");
    }

    /**
     * Get the URL of an action on a page.
     *
     * @param space the space in which the page resides.
     * @param page the name of the page.
     * @param action the action to do on the page.
     */
    public String getURL(String space, String page, String action)
    {
        return getURL(space, page, action, "");
    }

    /**
     * Get the URL of an action on a page with a specified query string.
     *
     * @param space the space in which the page resides.
     * @param page the name of the page.
     * @param action the action to do on the page.
     * @param queryString the query string to pass in the URL.
     */
    public String getURL(String space, String page, String action, String queryString)
    {
        return getURL(action, new String[] { space, page }, queryString);
    }

    /**
     * @since 7.3M1
     */
    public String getURL(List<String> spaces, String page)
    {
        return getURL(spaces, page, "view", "");
    }

    /**
     * @since 7.2M2
     */
    public String getURL(List<String> spaces, String page, String action, String queryString)
    {
        List<String> path = new ArrayList<>(spaces);
        path.add(page);
        return getURL(action, path.toArray(new String[] {}), queryString);
    }

    /**
     * @since 12.2
     */
    public String getURL(EntityReference reference)
    {
        return getBaseURL() + getPath(reference);
    }

    /**
     * @since 18.3.0RC1
     */
    public String getPath(EntityReference reference)
    {
        return getPath(reference, "view", "");
    }

    /**
     * @since 18.3.0RC1
     */
    public String getPath(EntityReference reference, String action, String queryString)
    {
        return getPath(reference, action, queryString, null);
    }

    /**
     * @since 18.3.0RC1
     */
    public String getPath(EntityReference reference, String action, String queryString, String fragment)
    {
        Serializable locale = reference.getParameters().get("locale");
        if (locale != null) {
            queryString += "&language=" + locale;
        }
        EntityReference wikiReference = reference.extractReference(EntityType.WIKI);
        String wikiName = (wikiReference != null) ? wikiReference.getName() : null;

        return getPath(wikiName, action, extractListFromReference(reference).toArray(new String[] {}), queryString,
            fragment);
    }

    /**
     * @since 18.3.0RC1
     */
    public String getPath(String wikiName, String action, String[] path, String queryString, String fragment)
    {
        StringBuilder builder = new StringBuilder(getBaseBinPath(wikiName));

        if (!StringUtils.isEmpty(action)) {
            builder.append(action).append('/');
        }
        List<String> escapedPath = new ArrayList<>();
        for (String element : path) {
            escapedPath.add(escapeURL(element));
        }
        builder.append(StringUtils.join(escapedPath, '/'));

        boolean needToAddSecretToken = !Arrays.asList("view", "register", "download", "export").contains(action);
        if (needToAddSecretToken || !StringUtils.isEmpty(queryString)) {
            builder.append('?');
        }
        if (needToAddSecretToken) {
            addQueryStringEntry(builder, "form_token", getSecretToken());
            builder.append('&');
        }
        if (!StringUtils.isEmpty(queryString)) {
            builder.append(queryString);
        }

        if (!StringUtils.isEmpty(fragment)) {
            builder.append('#').append(fragment);
        }

        return builder.toString();
    }

    /**
     * @since 18.3.0RC1
     */
    public String getBaseBinPath(String wiki)
    {
        String wikiName = MAIN_WIKI_NAME;
        if (!StringUtils.isEmpty(wiki)) {
            wikiName = wiki;
        } else if (!StringUtils.isEmpty(this.currentWiki)) {
            wikiName = this.currentWiki;
        }

        return (MAIN_WIKI_NAME.equals(wikiName) ? "bin/" : "wiki/" + wikiName + '/');
    }

    /**
     * @since 7.2M2
     */
    public String getURL(EntityReference reference, String action, String queryString)
    {
        return getBaseURL() + getPath(reference, action, queryString);
    }

    /**
     * @since 10.9
     */
    public String getURL(EntityReference reference, String action, String queryString, String fragment)
    {
        return getBaseURL() + getPath(reference, action, queryString, fragment);
    }

    /**
     * @since 9.7RC1
     */
    public String executeAndGetBodyAsString(EntityReference reference, Map<String, ?> queryParameters) throws Exception
    {
        gotoPage(getURL(reference, "get", toQueryString(queryParameters)));
        
        return getDriver().findElementWithoutWaiting(By.tagName("body")).getText();
    }

    /**
     * @since 15.1RC1
     * @since 14.10.5
     */
    public String executeWiki(String wikiContent, Syntax wikiSyntax) throws Exception
    {
        return executeWiki(wikiContent, wikiSyntax, null);
    }

    /**
     * @since 16.4.0RC1
     * @since 15.10.11
     * @since 14.10.22
     */
    public String executeWikiPlain(String wikiContent, Syntax wikiSyntax) throws Exception
    {
        Map<String, String> queryParameters = new HashMap<>();
        queryParameters.put("outputSyntax", "plain");

        return executeWiki(wikiContent, wikiSyntax, queryParameters);
    }

    /**
     * @since 16.4.0RC1
     * @since 15.10.11
     * @since 14.10.22
     */
    public String executeWiki(String wikiContent, Syntax wikiSyntax, Map<String, String> queryParameters)
        throws Exception
    {
        LocalDocumentReference reference =
            new LocalDocumentReference(List.of("Test", "Execute"), UUID.randomUUID().toString());

        rest().savePageAs(getPrivilegedCredentials(), reference, wikiContent, wikiSyntax.toIdString(), null, null,
            false);

        // Execute the content and return the result
        return executeAndGetBodyAsString(reference, queryParameters);
    }

    /**
     * @since 7.2M2
     */
    public String getURLFragment(EntityReference reference)
    {
        return StringUtils.join(extractListFromReference(reference), "/");
    }

    private List<String> extractListFromReference(EntityReference reference)
    {
        List<String> path = new ArrayList<>();
        // Add the spaces
        EntityReference spaceReference = reference.extractReference(EntityType.SPACE);
        EntityReference wikiReference = reference.extractReference(EntityType.WIKI);
        for (EntityReference singleReference : spaceReference.removeParent(wikiReference).getReversedReferenceChain()) {
            path.add(singleReference.getName());
        }
        // Add the page for attachments
        if (reference.getType() == EntityType.ATTACHMENT) {
            path.add(reference.getParent().getName());
        }
        if (reference.getType() == EntityType.DOCUMENT || reference.getType() == EntityType.ATTACHMENT) {
            path.add(reference.getName());
        }
        return path;
    }

    /**
     * @since 7.3M1
     */
    public String getCurrentWiki()
    {
        return this.currentWiki;
    }

    /**
     * @since 14.5
     */
    public void setCurrentWiki(String currentWiki)
    {
        this.currentWiki = currentWiki;
    }

    /**
     * @since 7.3M1
     */
    public String getBaseURL()
    {
        XWikiExecutor executor = getCurrentExecutor();
        if (executor != null) {
            return executor.getBrowserBaseURL();
        }

        return XWikiExecutor.URL + ':' + XWikiExecutor.DEFAULT_PORT + XWikiExecutor.DEFAULT_CONTEXT + '/';
    }

    /**
     * @since 7.3M1
     */
    public String getBaseBinURL()
    {
        return getBaseBinURL(this.currentWiki);
    }

    /**
     * @since 11.2RC1
     */
    public String getBaseBinURL(String wiki)
    {
        return getBaseURL() + getBaseBinPath(wiki);
    }

    /**
     * @since 7.2M1
     */
    public String getURL(String action, String[] path, String queryString)
    {
        return getURL(null, action, path, queryString, null);
    }

    /**
     * @since 10.9
     */
    public String getURL(String action, String[] path, String queryString, String fragment)
    {
        return getURL(null, action, path, queryString, fragment);
    }

    /**
     * @since 16.10.0RC1
     * @since 15.10.14
     * @since 16.4.6
     */
    public String getURL(String wikiName, String action, String[] path, String queryString, String fragment)
    {
        return getBaseURL() + getPath(wikiName, action, path, queryString, fragment);
    }

    /**
     * Get the URL of an action on a page with specified parameters. If you need to pass multiple parameters with the
     * same key, this function will not work.
     *
     * @param space the space in which the page resides.
     * @param page the name of the page.
     * @param action the action to do on the page.
     * @param queryParameters the parameters to pass in the URL, these will be automatically URL encoded.
     */
    public String getURL(String space, String page, String action, Map<String, ?> queryParameters)
    {
        return getURL(space, page, action, toQueryString(queryParameters));
    }

    /**
     * @param space the name of the space that contains the page with the specified attachment
     * @param page the name of the page that holds the attachment
     * @param attachment the attachment name
     * @param action the action to perform on the attachment
     * @param queryString the URL query string
     * @return the URL that performs the specified action on the specified attachment
     */
    public String getAttachmentURL(String space, String page, String attachment, String action, String queryString)
    {
        return getURL(action, new String[] { space, page, attachment }, queryString);
    }

    /**
     * @param space the name of the space that contains the page with the specified attachment
     * @param page the name of the page that holds the attachment
     * @param attachment the attachment name
     * @param action the action to perform on the attachment
     * @return the URL that performs the specified action on the specified attachment
     */
    public String getAttachmentURL(String space, String page, String attachment, String action)
    {
        return getAttachmentURL(space, page, attachment, action, "");
    }

    /**
     * @param space the name of the space that contains the page with the specified attachment
     * @param page the name of the page that holds the attachment
     * @param attachment the attachment name
     * @return the URL to download the specified attachment
     */
    public String getAttachmentURL(String space, String page, String attachment)
    {
        return getAttachmentURL(space, page, attachment, "download");
    }

    /**
     * (Re)-cache the secret token used for CSRF protection. A user with edit rights on Main.WebHome must be logged in.
     * This method must be called before {@link #getSecretToken()} is called and after each re-login.
     *
     * @see #getSecretToken()
     */
    public void recacheSecretToken()
    {
        // Save the current URL to be able to get back after we cache the secret token. We're not using the browser's
        // Back button because if the current page is the result of a POST request then by going back we are re-sending
        // the POST data which can have unexpected results. Moreover, some browsers pop up a modal confirmation box
        // which blocks the test.
        String previousURL = getDriver().getCurrentUrl();
        // Go to the registration page because the registration form uses secret token.
        gotoPage(getCurrentWiki(), "Register", "register");
        recacheSecretTokenFromDisplayedPage();
        // Return to the previous page.
        getDriver().get(previousURL);
    }

    private void recacheSecretTokenFromDisplayedPage()
    {
        try {
            WebElement htmlElement = getDriver().findElement(By.tagName("html"));
            this.secretToken = htmlElement.getDomAttribute("data-xwiki-form-token");
        } catch (NoSuchElementException exception) {
            // Something is really wrong if this happens.
            LOGGER.warn("Failed to cache anti-CSRF secret token, some tests might fail!", exception);
        }
    }

    /**
     * Get the secret token used for CSRF protection. Remember to call {@link #recacheSecretToken()} first.
     *
     * @return anti-CSRF secret token, or empty string if the token was not cached
     * @see #recacheSecretToken()
     */
    public String getSecretToken()
    {
        if (this.secretToken == null) {
            LOGGER.warn("No cached anti-CSRF token found. Make sure to call recacheSecretToken() before "
                + "getSecretToken(), otherwise this test might fail.");
            return "";
        }
        return this.secretToken;
    }

    /**
     * Sets the secret token used for CSRF protection. Use this method to restore a token that was previously saved. If
     * you want to cache the current token you should use {@link #recacheSecretToken()} instead.
     *
     * @param secretToken the new secret token to use
     * @since 15.10.12
     * @since 16.4.1
     * @since 16.6.0RC1
     */
    public void setSecretToken(String secretToken)
    {
        this.secretToken = secretToken;
    }

    /**
     *This class represents all cookies stored in the browser. Use with getSession() and setSession()
     */
    public class Session
    {
        private final Set<Cookie> cookies;

        private final String secretToken;

        private Session(final Set<Cookie> cookies, final String secretToken)
        {
            this.cookies = Collections.unmodifiableSet(new HashSet<Cookie>()
            {
                {
                    addAll(cookies);
                }
            });
            this.secretToken = secretToken;
        }

        private Set<Cookie> getCookies()
        {
            return this.cookies;
        }

        private String getSecretToken()
        {
            return this.secretToken;
        }
    }

    /**
     * @return the current edit mode, or null / empty string if we're not currently in edit mode
     */
    public String getEditMode()
    {
        return (String) getDriver().executeScript("return window.XWiki?.editor");
    }

    /**
     * If we are in edit mode, leave using the cancel shortcut key (ALT + C).
     *
     * @since 16.10.6
     * @since 17.3.0RC1
     */
    public void maybeLeaveEditMode()
    {
        String editMode = getEditMode();
        List<String> adminModes = List.of("globaladmin", "spaceadmin");
        if (StringUtils.isNotEmpty(editMode) && !adminModes.contains(editMode)) {
            leaveEditMode();
        }
    }

    /**
     * Leave the edit mode using the cancel shortcut key (ALT + C).
     *
     * @since 16.10.6
     * @since 17.3.0RC1
     */
    public void leaveEditMode()
    {
        // Use the cancel shortcut key to leave the edit mode, but since the shortcut keys are handled with JavaScript
        // we need to wait for view mode ourselves. We can't use the page reload marker because the in-place editor
        // doesn't reload the page on cancel. We can only rely on the fact that the URL will change (even for the
        // in-place editor where the '#edit' URL fragment is removed).
        String editURL = getDriver().getCurrentUrl();
        WebElement cancelButton =
            getDriver().findElementWithoutWaitingWithoutScrolling(By.cssSelector("input[name='action_cancel']"));
        // The cancel button can be temporarily disabled, e.g. while the content is being (auto)saved.
        getDriver().waitUntilElementIsEnabled(cancelButton);
        // We use the shortcut key instead of clicking because the cancel button might not be visible (e.g. when doing
        // realtime collaboration).
        getDriver().switchTo().activeElement().sendKeys(Keys.chord(Keys.ALT, "c"));
        getDriver().waitUntilCondition(driver -> {
            String viewURL = driver.getCurrentUrl();
            return !Objects.equals(viewURL, editURL);
        });
    }

    public boolean isInWYSIWYGEditMode()
    {
        return !getDriver().findElements(By.xpath("//div[@id='editcolumn' and contains(@class, 'editor-wysiwyg')]")).isEmpty();
    }

    public boolean isInWikiEditMode()
    {
        return !getDriver().findElements(By.xpath("//div[@id='editcolumn' and contains(@class, 'editor-wiki')]")).isEmpty();
    }

    public boolean isInViewMode()
    {
        return !getDriver().hasElementWithoutWaiting(By.id("editMeta"));
    }

    public boolean isInSourceViewMode()
    {
        String currentURL = getDriver().getCurrentUrl();
        return currentURL.contains("/view/") && currentURL.contains("viewer=code");
    }

    public boolean isInInlineEditMode()
    {
        String currentURL = getDriver().getCurrentUrl();
        // Keep checking the deprecated inline action for backward compatibility.
        return currentURL.contains("editor=inline") || currentURL.contains("/inline/");
    }

    public boolean isInRightsEditMode()
    {
        return getDriver().getCurrentUrl().contains("editor=rights");
    }

    public boolean isInObjectEditMode()
    {
        return getDriver().getCurrentUrl().contains("editor=object");
    }

    public boolean isInClassEditMode()
    {
        return getDriver().getCurrentUrl().contains("editor=class");
    }

    public boolean isInDeleteMode()
    {
        return getDriver().getCurrentUrl().contains("/delete/");
    }

    public boolean isInRenameMode()
    {
        return getDriver().getCurrentUrl().contains("xpage=rename");
    }

    public boolean isInCreateMode()
    {
        return getDriver().getCurrentUrl().contains("/create/");
    }

    public boolean isInAdminMode()
    {
        return getDriver().getCurrentUrl().contains("/admin/");
    }

    /**
     * Verify if the passed reference corresponds to the current page, independently of the wiki.
     * Throws an {@link AssertionFailedError} if it's not the case.
     *
     * @param reference the reference to the document to check
     * @since 12.2
     */
    public void assertOnPage(EntityReference reference)
    {
        if (EntityType.DOCUMENT.equals(reference.getType())) {
            BasePage bp = new BasePage();
            assertEquals(localReferenceSerializer.serialize(reference), bp.getMetaDataValue("document"));
        } else {
            throw new IllegalArgumentException("You should pass a reference to a document");
        }
    }

    /**
     * Forces the current user to be the Guest user by clearing all the cookies, both in the browser and in the HTTP
     * client used for REST calls.
     */
    public void forceGuestUser()
    {
        setSession(null);
        setDefaultCredentials(null);
    }

    public void addObject(String space, String page, String className, Object... properties)
    {
        gotoPage(space, page, "objectadd", toQueryParameters(className, null, properties));
    }

    /**
     * @since 7.2RC1
     */
    public void addObject(EntityReference reference, String className, Object... properties)
    {
        gotoPage(reference, "objectadd", toQueryParameters(className, null, properties));
    }

    /**
     * @since 7.3M2
     */
    public void addObject(EntityReference reference, String className, Map<String, ?> properties)
    {
        gotoPage(reference, "objectadd", toQueryParameters(className, null, properties));
    }

    public void addObject(String space, String page, String className, Map<String, ?> properties)
    {
        gotoPage(space, page, "objectadd", toQueryParameters(className, null, properties));
    }

    public void deleteObject(String space, String page, String className, int objectNumber) throws Exception
    {
        TestUtils.assertStatusCodes(
            rest().executeDelete(ObjectResource.class, getCurrentWiki(), space, page, className, objectNumber), true,
            STATUS_NO_CONTENT_NOT_FOUND);
    }

    public void updateObject(String space, String page, String className, int objectNumber, Map<String, ?> properties)
    {
        gotoPage(space, page, "save", toQueryParameters(className, objectNumber, properties));
    }

    public void updateObject(String space, String page, String className, int objectNumber, Object... properties)
    {
        updateObject(Collections.singletonList(space), page, className, objectNumber, properties);
    }

    /**
     * @since 11.5RC1
     * @since 11.3.1
     */
    public void updateObject(EntityReference entityReference, String className, int objectNumber,
        Object... properties)
    {
        // TODO: would be even quicker using REST
        Map<String, Object> queryParameters =
            (Map<String, Object>) toQueryParameters(className, objectNumber, properties);

        // Append the updateOrCreate objectPolicy since we always want this in our tests.
        queryParameters.put("objectPolicy", "updateOrCreate");

        gotoPage(entityReference, "save", queryParameters);
    }

    /**
     * @since 8.3RC1
     */
    public void updateObject(List<String> spaces, String page, String className, int objectNumber, Object... properties)
    {
        // TODO: would be even quicker using REST
        Map<String, Object> queryParameters =
            (Map<String, Object>) toQueryParameters(className, objectNumber, properties);

        // Append the updateOrCreate objectPolicy since we always want this in our tests.
        queryParameters.put("objectPolicy", "updateOrCreate");

        gotoPage(spaces, page, "save", queryParameters);
    }

    /**
     * @since 11.3RC1
     */
    public void addClassProperty(EntityReference reference, String propertyName, String propertyType)
    {
        gotoPage(reference, "propadd", "propname", propertyName, "proptype", propertyType);
    }

    /**
     * @since 11.3RC1
     */
    public void updateClassProperty(EntityReference reference, Object... queryParameters)
    {
        gotoPage(reference, "propupdate", queryParameters);
    }

    public void addClassProperty(String space, String page, String propertyName, String propertyType)
    {
        gotoPage(space, page, "propadd", "propname", propertyName, "proptype", propertyType);
    }

    /**
     * @since 3.5M1
     */
    public String toQueryString(Object... queryParameters)
    {
        return toQueryString(toQueryParameters(queryParameters));
    }

    /**
     * @since 3.5M1
     */
    public String toQueryString(Map<String, ?> queryParameters)
    {
        StringBuilder builder = new StringBuilder();

        if (queryParameters != null) {
            for (Map.Entry<String, ?> entry : queryParameters.entrySet()) {
                addQueryStringEntry(builder, entry.getKey(), entry.getValue());
                builder.append('&');
            }
        }

        return builder.toString();
    }

    /**
     * @since 3.2M1
     */
    public void addQueryStringEntry(StringBuilder builder, String key, Object value)
    {
        if (value != null) {
            if (value instanceof Iterable) {
                for (Object element : (Iterable<?>) value) {
                    addQueryStringEntry(builder, key, element.toString());
                    builder.append('&');
                }
            } else {
                addQueryStringEntry(builder, key, value.toString());
            }
        } else {
            addQueryStringEntry(builder, key, (String) null);
        }
    }

    /**
     * @since 3.2M1
     */
    public void addQueryStringEntry(StringBuilder builder, String key, String value)
    {
        builder.append(escapeURL(key));
        if (value != null) {
            builder.append('=');
            builder.append(escapeURL(value));
        }
    }

    /**
     * @since 3.5M1
     */
    public Map<String, ?> toQueryParameters(Object... properties)
    {
        return toQueryParameters(null, null, properties);
    }

    public Map<String, ?> toQueryParameters(String className, Integer objectNumber, Object... properties)
    {
        Map<String, Object> queryParameters = new HashMap<String, Object>();

        queryParameters.put("classname", className);

        for (int i = 0; i < properties.length; i += 2) {
            int nextIndex = i + 1;
            queryParameters.put(toQueryParameterKey(className, objectNumber, (String) properties[i]),
                nextIndex < properties.length ? properties[nextIndex] : null);
        }

        return queryParameters;
    }

    public Map<String, ?> toQueryParameters(String className, Integer objectNumber, Map<String, ?> properties)
    {
        Map<String, Object> queryParameters = new HashMap<String, Object>();

        if (className != null) {
            queryParameters.put("classname", className);
        }

        for (Map.Entry<String, ?> entry : properties.entrySet()) {
            queryParameters.put(toQueryParameterKey(className, objectNumber, entry.getKey()), entry.getValue());
        }

        return queryParameters;
    }

    public String toQueryParameterKey(String className, Integer objectNumber, String key)
    {
        if (className == null) {
            return key;
        } else {
            StringBuilder keyBuilder = new StringBuilder(className);

            keyBuilder.append('_');

            if (objectNumber != null) {
                keyBuilder.append(objectNumber);
                keyBuilder.append('_');
            }

            keyBuilder.append(key);

            return keyBuilder.toString();
        }
    }

    public ObjectEditPage editObjects(String space, String page)
    {
        gotoPage(space, page, "edit", "editor=object");
        return new ObjectEditPage();
    }

    public ClassEditPage editClass(String space, String page)
    {
        gotoPage(space, page, "edit", "editor=class");
        return new ClassEditPage();
    }

    /**
     * Goes to a page in edit class mode.
     *
     * @param reference a document reference
     * @return the {@link ClassEditPage} Page Object for the page
     * @since 14.0RC1
     */
    public ClassEditPage editClass(DocumentReference reference)
    {
        gotoPage(reference, "edit", "editor=class");
        return new ClassEditPage();
    }

    public String getVersion() throws Exception
    {
        Xwiki xwiki = rest().getResource("", null);

        return xwiki.getVersion();
    }

    /**
     * @return the version of the running XWiki instance as set in the Maven modules it was built from: the timestamp of
     *         a deployed snapshot is replaced by {@code SNAPSHOT}, and any other qualifier (release candidate, name of a
     *         {@code feature-deploy-*} branch) is kept
     * @throws Exception when failing to get the version of the running instance
     */
    public String getMavenVersion() throws Exception
    {
        return ArtifactUtils.toSnapshotVersion(getVersion());
    }

    public void attachFile(String space, String page, String name, File file, boolean failIfExists) throws Exception
    {
        InputStream is = new FileInputStream(file);
        try {
            attachFile(space, page, name, is, failIfExists);
        } finally {
            is.close();
        }
    }

    /**
     * @since 5.1M2
     */
    public void attachFile(String space, String page, String name, InputStream is, boolean failIfExists,
        XWikiCredentials credentials) throws Exception
    {
        attachFile(Collections.singletonList(space), page, name, is, failIfExists, credentials);
    }

    /**
     * @since 7.2M2
     */
    public void attachFile(List<String> spaces, String page, String name, InputStream is, boolean failIfExists,
        XWikiCredentials credentials) throws Exception
    {
        XWikiCredentials currentCredentials = getDefaultCredentials();

        try {
            if (credentials != null) {
                setDefaultCredentials(credentials);
            }
            attachFile(spaces, page, name, is, failIfExists);
        } finally {
            setDefaultCredentials(currentCredentials);
        }
    }

    public void attachFile(String space, String page, String name, InputStream is, boolean failIfExists)
        throws Exception
    {
        attachFile(Collections.singletonList(space), page, name, is, failIfExists);
    }

    /**
     * @since 7.2M2
     */
    public void attachFile(List<String> spaces, String page, String name, InputStream is, boolean failIfExists)
        throws Exception
    {
        AttachmentReference reference =
            new AttachmentReference(name, new DocumentReference(getCurrentWiki(), spaces, page));

        attachFile(reference, is, failIfExists);
    }

    /**
     * @since 7.3M1
     */
    public void attachFile(EntityReference pageReference, String name, InputStream is, boolean failIfExists)
        throws Exception
    {
        EntityReference reference = new EntityReference(name, EntityType.ATTACHMENT, pageReference);

        attachFile(reference, is, failIfExists);
    }

    /**
     * @since 7.3M1
     */
    public void attachFile(EntityReference reference, Object is, boolean failIfExists) throws Exception
    {
        rest().attachFile(reference, is, failIfExists);
    }

    /**
     * @since 12.2
     */
    public void attachFile(EntityReference pageReference, String name, InputStream is, boolean failIfExists,
        XWikiCredentials credentials) throws Exception
    {
        XWikiCredentials currentCredentials = getDefaultCredentials();
        EntityReference reference = new EntityReference(name, EntityType.ATTACHMENT, pageReference);

        try {
            if (credentials != null) {
                setDefaultCredentials(credentials);
            }
            attachFile(reference, is, failIfExists);
        } finally {
            if (credentials != null) {
                setDefaultCredentials(currentCredentials);
            }
        }
    }

    public void deleteAttachement(EntityReference pageReference, String filename) throws Exception
    {
        EntityReference reference = new EntityReference(filename, EntityType.ATTACHMENT, pageReference);
        deleteAttachement(reference);
    }

    public void deleteAttachement(EntityReference reference) throws Exception
    {
        rest().deleteAttachement(reference);
    }

    // FIXME: improve that with a REST API to directly import a XAR
    public void importXar(File file) throws Exception
    {
        // attach file
        attachFile("XWiki", "Import", file.getName(), file, false);

        // import file
        executeGet(
            getURL("XWiki", "Import", "import",
                "historyStrategy=add&importAsBackup=true&ajax&action=import&name=" + escapeURL(file.getName())),
            Status.OK.getStatusCode());
    }

    /**
     * Delete the latest version from the history of a page, using the {@code /deleteversions/} action.
     *
     * @param space the space name of the page
     * @param page the name of the page
     * @since 7.0M2
     */
    public void deleteLatestVersion(String space, String page)
    {
        deleteVersion(space, page, "latest");
    }

    /**
     * Delete a specific version from the history of a page, using the {@code /deleteversions/} action.
     *
     * @param space the space name of the page
     * @param page the name of the page
     * @param version the version to delete
     * @since 7.0M2
     */
    public void deleteVersion(String space, String page, String version)
    {
        deleteVersions(space, page, version, version);
    }

    /**
     * Delete an interval of versions from the history of a page, using the {@code /deleteversions/} action.
     *
     * @param space the space name of the page
     * @param page the name of the page
     * @param v1 the starting version to delete
     * @param v2 the ending version to delete
     * @since 7.0M2
     */
    public void deleteVersions(String space, String page, String v1, String v2)
    {
        gotoPage(space, page, "deleteversions", "rev1", v1, "rev2", v2, "confirm", "1");
    }

    /**
     * Roll back a page to the previous version, using the {@code /rollback/} action.
     *
     * @param space the space name of the page
     * @param page the name of the page
     * @since 7.0M2
     */
    public void rollbackToPreviousVersion(String space, String page)
    {
        rollBackTo(space, page, "previous");
    }

    /**
     * Roll back a page to the specified version, using the {@code /rollback/} action.
     *
     * @param space the space name of the page
     * @param page the name of the page
     * @param version the version to rollback to
     * @since 7.0M2
     */
    public void rollBackTo(String space, String page, String version)
    {
        gotoPage(space, page, "rollback", "rev", version, "confirm", "1");
    }

    /**
     * Set the hierarchy mode used in the wiki
     *
     * @param mode the mode to use ("reference" or "parentchild")
     * @since 7.2M2
     */
    public void setHierarchyMode(String mode)
    {
        setPropertyInXWikiPreferences("core.hierarchyMode", "String", mode);
    }

    /**
     * Add and set a property into XWiki.XWikiPreferences. Create XWiki.XWikiPreferences if it does not exist.
     * <p>
     * The property value is set over REST, and thus with the REST credentials rather than as the user currently logged
     * in the browser. Adding the property to the class still goes through the browser, which is therefore left on
     * another page: a page chosen to load fast, since no caller has any use for it.
     *
     * @param propertyName name of the property to set
     * @param propertyType the type of the property to add
     * @param value value to set to the property
     * @since 7.2M2
     */
    public void setPropertyInXWikiPreferences(String propertyName, String propertyType, Object value)
    {
        // The property may not be defined in the XWiki.XWikiPreferences class (e.g. "core.hierarchyMode"), in which
        // case it must be added to the class before it can be set on the object.
        //
        // The "propadd" action redirects to the class editor of the document it modified, and loading that editor for
        // XWiki.XWikiPreferences (a class with dozens of properties) is by far the most expensive part of setting a
        // preference: more than 3 seconds, against about 200 ms for everything else this method does. No caller has
        // any use for that editor, so send the browser to a page that loads fast instead.
        gotoPage("XWiki", "XWikiPreferences", "propadd", "propname", propertyName, "proptype", propertyType,
            "xredirect", getURLToNonExistentPage());
        try {
            setWikiPreference(propertyName, Objects.toString(value, null));
        } catch (Exception e) {
            throw new RuntimeException(
                String.format("Failed to set property [%s] in [XWiki.XWikiPreferences]", propertyName), e);
        }
    }

    /**
     * Set global xwiki configuration options (as if the xwiki.cfg file had been modified). This is useful for testing
     * configuration options. This requires the {@code Test.XWikiConfigurationPageForTest} page to have Programming
     * Rights (if the PR checker is enabled, you'll need to exclude this reference so that it can have PR).
     *
     * @param configuration the configuration in {@link Properties} format. For example "param1=value2\nparam2=value2"
     * @throws IOException if an error occurs while parsing the configuration
     */
    public void setPropertyInXWikiCfg(String configuration) throws IOException
    {
        Properties properties = new Properties();
        properties.load(new ByteArrayInputStream(configuration.getBytes()));
        StringBuilder sb = new StringBuilder();

        sb.append("{{velocity}}\n"
                + "#set($config = $!services.component.getInstance(\"org.xwiki.configuration."
                + "ConfigurationSource\", \"xwikicfg\"))\n"
                + "#set($props = $config.getProperties())\n");

        // Since we don't have access to the XWiki object from Selenium tests and since we don't want to restart XWiki
        // with a different xwiki.cfg file for each test that requires a configuration change, we use the following
        // trick: We create a document, and we access the XWiki object with a Velocity script inside that document.
        for (Map.Entry<Object, Object> param : properties.entrySet()) {
            sb.append("#set($discard = $props.put('").append(param.getKey()).append("', '")
                .append(param.getValue()).append("'))\n");
        }
        sb.append("#set($discard = $config.set($props))\n"
            + "{{/velocity}}");
        createPage("Test", "XWikiConfigurationPageForTest", sb.toString(), "Test page to change xwiki.cfg");
    }

    /**
     * Sets the value of an existing property of XWiki.XWikiPreferences.
     *
     * @param propertyName name of the property to set
     * @param value value to set to the property
     * @return the previous value, if the property was set, {@code null} otherwise
     * @since 9.7RC1
     */
    public String setWikiPreference(String propertyName, String value) throws Exception
    {
        DocumentReference documentReference = new DocumentReference(getCurrentWiki(), "XWiki", "XWikiPreferences");
        ObjectReference objectReference = new ObjectReference("XWiki.XWikiPreferences[0]", documentReference);

        Property property = RestTestUtils.property(propertyName, value);

        org.xwiki.rest.model.jaxb.Object preferenceObject = rest().get(objectReference, false);
        String previousValue = null;

        if (preferenceObject == null) {
            // The object does not exist, create it

            preferenceObject = RestTestUtils.object("XWiki.XWikiPreferences");
            preferenceObject.withProperties(property);

            TestUtils.assertStatusCodes(
                rest().executePost(ObjectsResource.class, preferenceObject, rest().toElements(documentReference)), true,
                STATUS_CREATED);
        } else {
            // The object exist just set the property (faster than updating the whole object)
            ObjectPropertyReference propertyReference = new ObjectPropertyReference(propertyName, objectReference);

            TestUtils.assertStatusCodes(
                rest().executePut(ObjectPropertyResource.class, property, rest().toElements(propertyReference)), true,
                STATUS_ACCEPTED);

            Property unsetProperty = RestTestUtils.property(propertyName, null);
            previousValue =
                preferenceObject.getProperties().stream().filter(prop -> Objects.equals(propertyName, prop.getName()))
                    .findFirst().orElse(unsetProperty).getValue();
        }

        return previousValue;
    }

    /**
     * Makes the main wiki descriptor point to the passed host/port, which is what drives the URLs generated by
     * background threads, that is when no request is available to get the host/port from. Nothing is done when the
     * descriptor already points to them.
     * <p>
     * The descriptor is updated as superadmin and over REST, so that the browser state and the credentials used by
     * the test are left untouched.
     *
     * @param host the host the descriptor should point to
     * @param port the port the descriptor should point to
     * @param secure true to generate HTTPS URLs, false to generate HTTP ones
     * @throws Exception when the descriptor cannot be updated
     * @since 18.8.0RC1
     */
    public void setMainWikiDescriptorTarget(String host, int port, boolean secure) throws Exception
    {
        String target = String.format("%s:%s:%s", host, port, secure);
        if (target.equals(this.mainWikiDescriptorTarget)) {
            return;
        }

        LOGGER.info("(*) Making the main wiki descriptor target [{}:{}] (secure: [{}])...", host, port, secure);

        // Note: the test may have logged in as another user, and thus have changed the credentials used for REST
        // calls.
        XWikiCredentials previousCredentials = setDefaultCredentials(getPrivilegedCredentials());
        try {
            org.xwiki.rest.model.jaxb.Object descriptorObject = rest().object(MAIN_WIKI_DESCRIPTOR, SERVER_CLASS_NAME);
            descriptorObject.withProperties(RestTestUtils.property("server", host),
                RestTestUtils.property("port", port), RestTestUtils.property("secure", secure ? 1 : 0));
            rest().update(descriptorObject);
        } finally {
            setDefaultCredentials(previousCredentials);
        }

        this.mainWikiDescriptorTarget = target;
    }

    /**
     * @since 7.3M1
     */
    public static void assertStatuses(int actualCode, int... expectedCodes)
    {
        if (!ArrayUtils.contains(expectedCodes, actualCode)) {
            fail(String.format("Unexpected code [%s], was expecting one of [%s]",
                actualCode, Arrays.toString(expectedCodes)));
        }
    }

    /**
     * @since 7.3M1
     */
    public static CloseableHttpResponse assertStatusCodes(CloseableHttpResponse response, boolean release,
        int... expectedCodes) throws Exception
    {
        if (expectedCodes.length > 0) {
            int actualCode = response.getCode();

            if (!ArrayUtils.contains(expectedCodes, actualCode)) {
                if (actualCode == Status.INTERNAL_SERVER_ERROR.getStatusCode()) {
                    String message;
                    try {
                        message = EntityUtils.toString(response.getEntity());
                    } catch (IOException e) {
                        message = "";
                    }

                    fail(String.format("Unexpected internal server error with message [%s]", message));
                } else {
                    fail(String.format("Unexpected code [%s], was expecting one of [%s]", actualCode,
                        Arrays.toString(expectedCodes)));
                }
            }
        }

        if (release) {
            response.close();
        }

        return response;
    }

    // HTTP

    /**
     * Encodes a given string so that it may be used as a URL component. Compatible with javascript decodeURIComponent,
     * though more strict than encodeURIComponent: all characters except [a-zA-Z0-9], '.', '-', '*', '_' are encoded.
     * Uses the same algorithm than the one used to generate URLs as otherwise tests won't find the proper matches...
     * See XWikiServletURLFactory#encodeWithinPath() and #encodeWithinQuery().
     *
     * @param url the url to encode
     */
    public String escapeURL(String url)
    {
        String encodedURL;
        try {
            encodedURL = URLEncoder.encode(url, "UTF-8");
        } catch (Exception e) {
            // Should not happen (UTF-8 is always available)
            throw new RuntimeException("Missing charset [UTF-8]", e);
        }

        // The previous call will convert " " into "+" (and "+" into "%2B") so we need to convert "+" into "%20"
        // It's ok since %20 is allowed in both the URL path and the query string (and anchor).
        encodedURL = encodedURL.replaceAll("\\+", "%20");

        return encodedURL;
    }

    /**
     * Usage example:
     * 
     * <pre>
     * {@code
     * By.xpath("//a[. = " + escapeXPath(value) + "]")
     * }
     * </pre>
     * 
     * @param value the value to escape
     * @return the escaped value
     */
    public String escapeXPath(String value)
    {
        return "concat('" + value.replace("'", "', \"'\", '") + "', '')";
    }

    public InputStream getInputStream(String path, Map<String, ?> queryParams) throws Exception
    {
        return getInputStream(getCurrentExecutor().getHttpClientBaseURL(), path, queryParams);
    }

    public String getString(String path, Map<String, ?> queryParams) throws Exception
    {
        return getString(getCurrentExecutor().getHttpClientBaseURL(), path, queryParams);
    }

    /**
     * Same as {@link #getString(String, Map)} but waits for the response at most the given time instead of the default
     * socket timeout of the HTTP client (3 minutes), for requests that take long to be processed on the server.
     *
     * @param path the path to request, relative to the base URL of the HTTP client
     * @param queryParams additional query parameters added to the computed URL
     * @param timeout how long to wait for the response
     * @return the content of the computed URL
     * @throws Exception in case of error when executing the request
     * @since 18.8.0
     */
    public String getString(String path, Map<String, ?> queryParams, Duration timeout) throws Exception
    {
        String url = getURL(getCurrentExecutor().getHttpClientBaseURL(), path, queryParams);
        try (InputStream inputStream = executeGet(url, timeout, Status.OK.getStatusCode()).getEntity().getContent()) {
            return IOUtils.toString(inputStream, StandardCharsets.UTF_8);
        }
    }

    /**
     * Extended version to work in a docker context.
     *
     * @param baseURL the base url
     * @param path an additional path added after the base url
     * @param queryParams additional query parameter added to the computed url
     * @return the context of the computed url
     * @throws Exception in case of error when executing the request
     */
    public String getString(String baseURL, String path, Map<String, ?> queryParams) throws Exception
    {
        try (InputStream inputStream = getInputStream(baseURL, path, queryParams)) {
            return IOUtils.toString(inputStream);
        }
    }

    public InputStream getInputStream(String prefix, String path, Map<String, ?> queryParams, Object... elements)
        throws Exception
    {
        String url = getURL(prefix, path, queryParams, elements);

        return executeGet(url, Status.OK.getStatusCode()).getEntity().getContent();
    }

    private String getURL(String prefix, String path, Map<String, ?> queryParams, Object... elements)
    {
        String cleanPrefix = Strings.CS.removeEnd(prefix, "/");
        if (path.startsWith(cleanPrefix)) {
            // Ignore the prefix if it's already path of the path
            cleanPrefix = "";
        }

        UriBuilder builder = UriBuilder.fromUri(cleanPrefix).path(Strings.CS.removeStart(path, "/"));

        if (queryParams != null) {
            for (Map.Entry<String, ?> entry : queryParams.entrySet()) {
                if (entry.getValue() instanceof Object[]) {
                    builder.queryParam(entry.getKey(), (Object[]) entry.getValue());
                } else {
                    builder.queryParam(entry.getKey(), entry.getValue());
                }
            }
        }

        return builder.build(elements).toString();
    }

    protected CloseableHttpResponse executeGet(String uri) throws Exception
    {
        return execute(new HttpGet(uri));
    }

    protected CloseableHttpResponse executeGet(String uri, int... expectedCodes) throws Exception
    {
        return executeGet(uri, false, expectedCodes);
    }

    /**
     * @since 7.3M1
     */
    protected CloseableHttpResponse executeGet(String uri, boolean release, int... expectedCodes) throws Exception
    {
        return assertStatusCodes(executeGet(uri), release, expectedCodes);
    }

    /**
     * Execute a GET request, waiting for the response at most the given time instead of the default socket timeout of
     * the HTTP client (3 minutes).
     *
     * @param uri the URI to request
     * @param timeout how long to wait for the response
     * @param expectedCodes the accepted status codes of the response
     * @return the response, which the caller is responsible for closing
     * @throws Exception when failing to execute the request or when the response has an unexpected status code
     * @since 18.8.0
     */
    protected CloseableHttpResponse executeGet(String uri, Duration timeout, int... expectedCodes) throws Exception
    {
        HttpGet request = new HttpGet(uri);
        // The response timeout replaces the socket timeout of the connection for this request.
        request.setConfig(RequestConfig.custom().setResponseTimeout(Timeout.of(timeout)).build());

        return assertStatusCodes(execute(request), false, expectedCodes);
    }

    /**
     * @since 7.3M1
     */
    protected CloseableHttpResponse executePost(String uri, InputStream content, String mediaType) throws Exception
    {
        HttpPost postMethod = new HttpPost(uri);
        postMethod.setEntity(new InputStreamEntity(content, ContentType.parse(mediaType)));

        return execute(postMethod);
    }

    protected CloseableHttpResponse executePost(String uri, InputStream content, String mediaType,
        int... expectedCodes) throws Exception
    {
        return executePost(uri, content, mediaType, true, expectedCodes);
    }

    /**
     * @since 7.3M1
     */
    protected CloseableHttpResponse executePost(String uri, InputStream content, String mediaType, boolean release,
        int... expectedCodes) throws Exception
    {
        return assertStatusCodes(executePost(uri, content, mediaType), false, expectedCodes);
    }

    /**
     * @since 7.3M1
     */
    protected CloseableHttpResponse executeDelete(String uri) throws Exception
    {
        return execute(new HttpDelete(uri));
    }

    /**
     * @since 7.3M1
     */
    protected void executeDelete(String uri, int... expectedCodes) throws Exception
    {
        assertStatusCodes(executeDelete(uri), true, expectedCodes);
    }

    /**
     * @since 7.3M1
     */
    protected CloseableHttpResponse executePut(String uri, InputStream content, String mediaType) throws Exception
    {
        HttpPut putMethod = new HttpPut(uri);
        putMethod.setEntity(new InputStreamEntity(content, ContentType.parse(mediaType)));

        return execute(putMethod);
    }

    protected void executePut(String uri, InputStream content, String mediaType, int... expectedCodes) throws Exception
    {
        executePut(uri, content, mediaType, true, expectedCodes);
    }

    protected CloseableHttpResponse executePut(String uri, InputStream content, String mediaType, boolean release,
        int... expectedCodes) throws Exception
    {
        return assertStatusCodes(executePut(uri, content, mediaType), release, expectedCodes);
    }

    /**
     * Execute the passed request, using the default credentials.
     *
     * @param request the request to execute
     * @return the response, which the caller is responsible for closing
     * @throws IOException when failing to execute the request
     * @since 18.8.0RC1
     */
    public CloseableHttpResponse execute(ClassicHttpRequest request) throws IOException
    {
        return this.httpClient.getClient().execute(request,
            this.httpClient.getHttpClientContext(request, getDefaultCredentials()));
    }

    /**
     * Submit a form to an action of a document with the HTTP client (so without the browser), using the default
     * credentials and adding the cached anti-CSRF token to the form fields. Useful for form data too big to be typed
     * in the browser in a reasonable time or to be passed in the URL of a GET request.
     *
     * @param reference the document to submit the form to
     * @param action the action handling the form (e.g. {@code save})
     * @param fields the form fields
     * @return the status code of the response
     * @throws IOException when failing to execute the request
     * @since 18.10.0RC1
     */
    public int submitForm(EntityReference reference, String action, Map<String, String> fields) throws IOException
    {
        List<NameValuePair> parameters = new ArrayList<>();
        fields.forEach((name, value) -> parameters.add(new BasicNameValuePair(name, value)));
        parameters.add(new BasicNameValuePair("form_token", getSecretToken()));

        HttpPost request = new HttpPost(getCurrentExecutor().getHttpClientBaseURL() + getPath(reference, action, ""));
        request.setEntity(new UrlEncodedFormEntity(parameters, StandardCharsets.UTF_8));
        try (CloseableHttpResponse response = execute(request)) {
            return response.getCode();
        }
    }

    // REST

    public RestTestUtils rest()
    {
        return this.rest;
    }

    /**
     * @since 7.3M1
     */
    // TODO: Refactor TestUtils to move RestTestUtils tools to xwiki-platform-test-integration
    public static class RestTestUtils
    {
        public static final Boolean ELEMENTS_ENCODED = new Boolean(true);

        public static final Map<EntityType, ResourceAPI> RESOURCES_MAP = new IdentityHashMap<>();

        public static class ResourceAPI
        {
            public Class<?> api;

            public Class<?> localeAPI;

            public ResourceAPI(Class<?> api, Class<?> localeAPI)
            {
                this.api = api;
                this.localeAPI = localeAPI;
            }
        }

        /**
         * Some actions to perform on the REST API, which can throw a checked {@link Exception}.
         *
         * @since 17.10.17
         * @since 18.4.11
         * @since 18.8.0RC1
         */
        @FunctionalInterface
        public interface RestActions
        {
            /**
             * @param rest the REST API to perform the actions on
             * @throws Exception in case of error while performing the actions
             */
            void run(RestTestUtils rest) throws Exception;
        }

        /**
         * Used to match number part of the object reference name.
         */
        private static final Pattern OBJECT_NAME_PATTERN = Pattern.compile("(\\\\*)\\[(\\d*)\\]$");

        static {
            try {
                // Initialize REST related tools
                JAXBContext jaxbContext = JAXBContext
                    .newInstance("org.xwiki.rest.model.jaxb:org.xwiki.extension.repository.xwiki.model.jaxb");
                marshaller = jaxbContext.createMarshaller();
                unmarshaller = jaxbContext.createUnmarshaller();
            } catch (JAXBException e) {
                throw new RuntimeException(e);
            }

            RESOURCES_MAP.put(EntityType.SPACE, new ResourceAPI(PagesResource.class, null));
            RESOURCES_MAP.put(EntityType.DOCUMENT, new ResourceAPI(PageResource.class, PageTranslationResource.class));
            RESOURCES_MAP.put(EntityType.OBJECT, new ResourceAPI(ObjectResource.class, null));
            RESOURCES_MAP.put(EntityType.OBJECT_PROPERTY, new ResourceAPI(ObjectPropertyResource.class, null));
            RESOURCES_MAP.put(EntityType.CLASS_PROPERTY, new ResourceAPI(ClassPropertyResource.class, null));
            RESOURCES_MAP.put(EntityType.ATTACHMENT, new ResourceAPI(AttachmentResource.class, null));
        }

        /**
         * @since 7.3M1
         */
        public static org.xwiki.rest.model.jaxb.Object object(String className)
        {
            org.xwiki.rest.model.jaxb.Object obj = new org.xwiki.rest.model.jaxb.Object();

            obj.setClassName(className);

            return obj;
        }

        /**
         * @since 7.3M1
         */
        public static String toPropertyString(Object value)
        {
            String stringValue;

            if (value instanceof Iterable) {
                StringBuilder builder = new StringBuilder();
                for (Object item : (Iterable) value) {
                    if (builder.length() > 0) {
                        builder.append('|');
                    }

                    builder.append(item);
                }

                stringValue = builder.toString();
            } else if (value != null) {
                stringValue = value.toString();
            } else {
                stringValue = null;
            }

            return stringValue;
        }

        /**
         * @since 7.3M1
         */
        public static Property property(String name, Object value)
        {
            Property property = new Property();

            property.setName(name);
            property.setValue(toPropertyString(value));

            return property;
        }

        private TestUtils testUtils;

        public RestTestUtils(TestUtils testUtils)
        {
            this.testUtils = testUtils;
        }

        public String getBaseURL()
        {
            return this.testUtils.getCurrentExecutor().getHttpClientBaseURL() + "rest";
        }

        protected Object[] toElements(Page page)
        {
            // Get locale
            Locale locale;
            if (StringUtils.isNotEmpty(page.getLanguage())) {
                locale = LocaleUtils.toLocale(page.getLanguage());
            } else {
                locale = null;
            }

            // Wiki
            WikiReference wikiReference;
            if (page.getWiki() != null) {
                wikiReference = new WikiReference(page.getWiki());
            } else {
                wikiReference = new WikiReference(this.testUtils.getCurrentWiki());
            }

            // Spaces
            SpaceReference spaceReference = new SpaceReference(relativeReferenceResolver
                .resolve(page.getSpace(), EntityType.SPACE).replaceParent(null, wikiReference));

            // Document
            DocumentReference documentReference = new DocumentReference(page.getName(), spaceReference, locale);

            return toElements(documentReference);
        }

        public Object[] toElements(org.xwiki.rest.model.jaxb.Object obj, boolean onlyDocument)
        {
            // Wiki
            WikiReference wikiReference;
            if (obj.getWiki() != null) {
                wikiReference = new WikiReference(obj.getWiki());
            } else {
                wikiReference = new WikiReference(this.testUtils.getCurrentWiki());
            }

            // Spaces
            SpaceReference spaceReference = new SpaceReference(relativeReferenceResolver
                .resolve(obj.getSpace(), EntityType.SPACE).replaceParent(null, wikiReference));

            // Document
            DocumentReference documentReference = new DocumentReference(obj.getPageName(), spaceReference);

            // Object
            EntityReference finalReference;
            if (onlyDocument) {
                finalReference = documentReference;
            } else {
                String objectName = obj.getClassName() + '[' + obj.getNumber() + ']';
                finalReference = new ObjectReference(objectName, documentReference);
            }

            return toElements(finalReference);
        }

        public Object[] toElements(EntityReference reference)
        {
            if (reference == null) {
                return ArrayUtils.EMPTY_OBJECT_ARRAY;
            }

            List<EntityReference> references = reference.getReversedReferenceChain();

            List<Object> elements = new ArrayList<>(references.size() + 2);

            // Indicate that elements are already encoded
            elements.add(ELEMENTS_ENCODED);

            // Add current wiki if the reference does not contains any
            if (reference.extractReference(EntityType.WIKI) == null) {
                elements.add(this.testUtils.escapeURL(this.testUtils.getCurrentWiki()));
            }

            // Add reference
            for (EntityReference ref : references) {
                if (ref.getType() == EntityType.SPACE) {
                    // The URI builder does not support multiple elements like space reference so we hack it by doing
                    // the opposite of what is done when reading the URL (generate a value looking like
                    // "space1/spaces/space2")
                    Object value = elements.get(elements.size() - 1);

                    StringBuilder builder;
                    if (value instanceof StringBuilder) {
                        builder = (StringBuilder) value;
                        builder.append("/spaces/");
                    } else {
                        builder = new StringBuilder();
                        elements.add(builder);
                    }

                    builder.append(this.testUtils.escapeURL(ref.getName()));
                } else if (ref.getType() == EntityType.OBJECT) {
                    // The REST API is no in sync with the ObjectReference structure:
                    // was is a unique name in ObjectReference is two separated class name and index in REST API
                    String classReferenceStr;
                    String objectNumberStr;

                    Matcher matcher = OBJECT_NAME_PATTERN.matcher(ref.getName());
                    if (matcher.find()) {
                        if (matcher.group(1).length() % 2 == 0) {
                            classReferenceStr = ref.getName().substring(0, matcher.end(1));
                            objectNumberStr = matcher.group(2);
                        } else {
                            classReferenceStr = ref.getName();
                            objectNumberStr = null;
                        }
                    } else {
                        classReferenceStr = ref.getName();
                        objectNumberStr = null;
                    }

                    elements.add(classReferenceStr);
                    elements.add(objectNumberStr);
                } else {
                    elements.add(this.testUtils.escapeURL(ref.getName()));
                }
            }

            // Add locale
            Locale locale = getLocale(reference);
            if (locale != null) {
                elements.add(locale);
            }

            return elements.toArray();
        }

        /**
         * Add or update.
         */
        public void save(Page page, int... expectedCodes) throws Exception
        {
            save(page, true, expectedCodes);
        }

        public CloseableHttpResponse save(Page page, boolean release, int... expectedCodes) throws Exception
        {
            if (expectedCodes.length == 0) {
                // Allow create or modify by default
                expectedCodes = STATUS_CREATED_ACCEPTED;
            }

            Class resourceClass =
                StringUtils.isEmpty(page.getLanguage()) ? PageResource.class : PageTranslationResource.class;

            return TestUtils.assertStatusCodes(executePut(resourceClass, page, toElements(page)), release,
                expectedCodes);
        }

        /**
         * @since 7.3M1
         */
        public Page page(EntityReference reference)
        {
            Page page = new Page();

            // Add current wiki if the reference does not contains any
            EntityReference wikiReference = reference.extractReference(EntityType.WIKI);
            if (wikiReference == null) {
                page.setWiki(this.testUtils.getCurrentWiki());
            } else {
                page.setWiki(wikiReference.getName());
            }

            // Add spaces
            EntityReference spaceReference = reference.extractReference(EntityType.SPACE).removeParent(wikiReference);
            page.setSpace(referenceSerializer.serialize(spaceReference));

            // Add page
            EntityReference documentReference = reference.extractReference(EntityType.DOCUMENT);
            page.setName(documentReference.getName());

            // Add locale
            if (reference instanceof AbstractLocalizedEntityReference) {
                Locale locale = getLocale(reference);
                if (locale != null) {
                    page.setLanguage(locale.toString());
                }
            }

            return page;
        }

        /**
         * @since 9.8RC1
         */
        public org.xwiki.rest.model.jaxb.Object object(EntityReference parentReference, String className)
        {
            return object(parentReference, className, 0);
        }

        /**
         * @since 9.8RC1
         */
        public org.xwiki.rest.model.jaxb.Object object(EntityReference parentReference, String className, int number)
        {
            org.xwiki.rest.model.jaxb.Object obj = new org.xwiki.rest.model.jaxb.Object();

            // Add current wiki if the reference does not contains any
            EntityReference wikiReference = parentReference.extractReference(EntityType.WIKI);
            if (wikiReference == null) {
                obj.setWiki(this.testUtils.getCurrentWiki());
            } else {
                obj.setWiki(wikiReference.getName());
            }

            // Add spaces
            EntityReference spaceReference =
                parentReference.extractReference(EntityType.SPACE).removeParent(wikiReference);
            obj.setSpace(referenceSerializer.serialize(spaceReference));

            // Add page
            EntityReference documentReference = parentReference.extractReference(EntityType.DOCUMENT);
            obj.setPageName(documentReference.getName());

            // Add class reference
            obj.setClassName(className);
            // Add object number
            obj.setNumber(number);

            return obj;
        }

        /**
         * @since 7.3M1
         */
        public void savePage(EntityReference reference) throws Exception
        {
            savePage(reference, null, null, null, null, false);
        }

        /**
         * @since 7.3M1
         */
        public void savePage(EntityReference reference, String content, String title) throws Exception
        {
            savePage(reference, content, null, title, null, false);
        }

        /**
         * @since 7.3M1
         */
        public void savePage(EntityReference reference, String content, String syntaxId, String title,
            String parentFullPageName, boolean isHidden) throws Exception
        {
            Page page = page(reference);

            if (content != null) {
                page.setContent(content);
            }
            if (title != null) {
                page.setTitle(title);
            }
            if (syntaxId != null) {
                page.setSyntax(syntaxId);
            }
            if (parentFullPageName != null) {
                page.setParent(parentFullPageName);
            }
            page.setHidden(isHidden);

            save(page, true);
        }

        /**
         * Save the page using the provided credentials and restore the previous credentials afterward.
         *
         * @param credentials the credentials to use to save the page
         * @param reference the reference of the page to save
         * @param content the content of the page to save
         * @param syntaxId the syntax id of the page to save
         * @param title the title of the page to save
         * @param parentFullPageName the full page name of the parent page to set to the page to save
         * @param isHidden whether the page to save should be hidden or not
         *
         * @since 18.2.0RC1
         * @since 17.10.4
         */
        public void savePageAs(XWikiCredentials credentials, EntityReference reference, String content,
            String syntaxId, String title, String parentFullPageName, boolean isHidden) throws Exception
        {
            runAs(credentials,
                rest -> rest.savePage(reference, content, syntaxId, title, parentFullPageName, isHidden));
        }

        /**
         * Perform some actions on the REST API using the provided credentials and restore the previous credentials
         * afterward. Only the credentials of the REST client are changed: the user the browser is logged in as, if
         * any, is left untouched.
         *
         * @param credentials the credentials of the user to perform the actions as
         * @param actions the actions to perform
         * @throws Exception if an error occurs while performing the actions
         * @since 17.10.17
         * @since 18.4.11
         * @since 18.8.0RC1
         */
        public void runAs(XWikiCredentials credentials, RestActions actions) throws Exception
        {
            // Remember the current credentials
            XWikiCredentials currentCredentials = this.testUtils.getDefaultCredentials();

            try {
                this.testUtils.setDefaultCredentials(credentials);

                actions.run(this);
            } finally {
                // Restore initial credentials
                this.testUtils.setDefaultCredentials(currentCredentials);
            }
        }

        /**
         * Perform some actions on the REST API as the user with full rights on the wiki under test (see
         * {@link TestUtils#getPrivilegedCredentials()}) and restore the previous credentials afterward, typically to
         * create the fixture of a scenario that runs as a less privileged user. The browser stays logged in as it was.
         *
         * @param actions the actions to perform
         * @throws Exception if an error occurs while performing the actions
         * @since 17.10.17
         * @since 18.4.11
         * @since 18.10.2
         * @since 19.0.0RC1
         */
        public void runAsPrivileged(RestActions actions) throws Exception
        {
            runAs(this.testUtils.getPrivilegedCredentials(), actions);
        }

        /**
         * Save the page using the provided credentials and restore the previous credentials afterward.
         *
         * @param credentials the credentials to use to save the page
         * @param reference the reference of the page to save
         * @param content the content of the page to save
         * @param title the title of the page to save
         * @throws Exception if an error occurs while saving the page
         * @since 18.2.0RC1
         * @since 17.10.4
         */
        public void savePageAs(XWikiCredentials credentials, EntityReference reference, String content,
            String title) throws Exception
        {
            savePageAs(credentials, reference, content, null, title, null, false);
        }

        /**
         * Add a new object.
         */
        public void add(org.xwiki.rest.model.jaxb.Object obj) throws Exception
        {
            add(obj, true);
        }

        /**
         * Add a new object.
         */
        public CloseableHttpResponse add(org.xwiki.rest.model.jaxb.Object obj, boolean release) throws Exception
        {
            return TestUtils.assertStatusCodes(executePost(ObjectsResource.class, obj, toElements(obj, true)), release,
                STATUS_CREATED);
        }

        /**
         * Add a new object to an existing or new page.
         *
         * @param documentReference the document where to add the object
         * @param className the class name of the object to add
         * @param properties the properties of the object to add (name1, value1, name2, value2, ...)
         * @since 17.10.1
         * @since 18.0.0RC1
         */
        public void addObject(EntityReference documentReference, String className, Object... properties)
            throws Exception
        {
            // Make sure the page exist (object add fail otherwise)
            // TODO: improve object add API to allow adding an object in a page that does not yet exist
            if (!exists(documentReference)) {
                boolean isHidden = "WebPreferences".equals(documentReference.getName());
                savePage(documentReference, null, null, null, null, isHidden);
            }

            // Create the object
            org.xwiki.rest.model.jaxb.Object jaxbObject = object(documentReference, className);
            for (int i = 0; i < properties.length; i += 2) {
                String name = (String) properties[i + 0];
                Object value = properties[i + 1];

                jaxbObject.withProperties(RestTestUtils.property(name, value));
            }

            // Add the object
            add(jaxbObject);
        }

        /**
         * Create a user, without going through the browser as {@link TestUtils#createUser(String, String, String,
         * Object...)} does. The user is created active, and its password is hashed by the class' password property
         * when it is set, so that the user can log in with it. It is added to {@code XWiki.XWikiAllGroup}, like the
         * registration does, so that it gets the rights that are granted to that group.
         * <p>
         * The user must not exist yet: this adds a new user object, it does not update an existing one.
         *
         * @param credentials the login, taken as the name of the user in the {@code XWiki} space, and the password of
         *            the user to create
         * @param properties the extra properties of the user to create (name1, value1, name2, value2, ...), which
         *            take precedence over the properties set by this method
         * @throws Exception if an error occurs while creating the user
         * @since 17.10.17
         * @since 18.4.11
         * @since 18.8.0RC1
         */
        public void createUser(XWikiCredentials credentials, Object... properties) throws Exception
        {
            String userName = credentials.getUserName();

            addObject(new LocalDocumentReference("XWiki", userName), USER_CLASS_NAME,
                ArrayUtils.addAll(new Object[] {"password", credentials.getPassword(), "active", "1"}, properties));

            // The registration adds the new user to XWikiAllGroup, see XWiki#setUserDefaultGroup(). A lot of rights
            // are usually granted to that group, so a user created here would otherwise be less privileged than a
            // registered one.
            addUserToAllGroup(userName);
        }

        private void addUserToAllGroup(String userName) throws Exception
        {
            addUserToGroup(ALL_GROUP_REFERENCE, userName);
        }

        /**
         * Adds a user to a group of the current wiki, unless it's already a member of it.
         *
         * @param groupReference the reference of the group page, for example {@code XWiki.XWikiAdminGroup}
         * @param userName the name of the user's profile page in the {@code XWiki} space of the current wiki, for
         *     example {@code TestAdmin}
         * @throws Exception if the group page can't be read or saved
         * @since 17.10.17
         * @since 18.4.11
         * @since 18.10.2
         * @since 19.0.0RC1
         */
        public void addUserToGroup(LocalDocumentReference groupReference, String userName) throws Exception
        {
            String member = XWIKI_SPACE + '.' + userName;

            // Don't add the user twice, like XWiki#addUserToGroup() does: the group document outlives the user
            // documents, so the membership can still be there when a user of the same name is created again.
            org.xwiki.rest.model.jaxb.Objects objects = get(ObjectsResource.class, groupReference, false);
            // The headline of an object summary is the value of the first property of the object, which is the
            // member for XWiki.XWikiGroups as that's the only property of that class.
            boolean isMember = objects != null
                && objects.getObjectSummaries().stream()
                    .anyMatch(object -> GROUP_CLASS_NAME.equals(object.getClassName())
                        && member.equals(object.getHeadline()));

            if (!isMember) {
                addObject(groupReference, GROUP_CLASS_NAME, "member", member);
            }
        }

        /**
         * Fail if the object does not exist.
         */
        public void update(org.xwiki.rest.model.jaxb.Object obj) throws Exception
        {
            update(obj, true);
        }

        /**
         * Fail if the object does not exist.
         */
        public CloseableHttpResponse update(org.xwiki.rest.model.jaxb.Object obj, boolean release) throws Exception
        {
            return TestUtils.assertStatusCodes(executePut(ObjectResource.class, obj, toElements(obj, false)), release,
                STATUS_CREATED_ACCEPTED);
        }

        public void delete(EntityReference reference) throws Exception
        {
            Class<?> resource = getResourceAPI(reference);

            TestUtils.assertStatusCodes(executeDelete(resource, toElements(reference)), true,
                STATUS_NO_CONTENT_NOT_FOUND);
        }

        // TODO: make EntityReference#getParameter() public
        private Locale getLocale(EntityReference reference)
        {
            if (reference instanceof AbstractLocalizedEntityReference) {
                return ((AbstractLocalizedEntityReference) reference).getLocale();
            }

            return null;
        }

        public void deletePage(String space, String page) throws Exception
        {
            delete(new LocalDocumentReference(space, page));
        }

        /**
         * @since 9.0RC1
         */
        public void deletePage(String space, String page, Locale locale) throws Exception
        {
            delete(new LocalDocumentReference(space, page, locale));
        }

        /**
         * @since 8.0M1
         */
        public void attachFile(EntityReference reference, Object is, boolean failIfExists) throws Exception
        {
            // make sure the page exist
            if (!exists(reference.getParent())) {
                savePage(reference.getParent());
            }

            if (failIfExists) {
                assertStatusCodes(executePut(AttachmentResource.class, is, toElements(reference)), true,
                    STATUS_CREATED);
            } else {
                assertStatusCodes(executePut(AttachmentResource.class, is, toElements(reference)), true,
                    STATUS_CREATED_ACCEPTED);
            }
        }

        public void deleteAttachement(EntityReference reference) throws Exception
        {
            assertStatusCodes(executeDelete(AttachmentResource.class, toElements(reference)), true, STATUS_NO_CONTENT);
        }

        public boolean exists(EntityReference reference) throws Exception
        {
            CloseableHttpResponse response = executeGet(reference);

            response.close();

            return response.getCode() == Status.OK.getStatusCode();
        }

        /**
         * Return object model of the passed reference. Fail if none could be found.
         * 
         * @since 7.3
         */
        public <T> T get(EntityReference reference) throws Exception
        {
            return get(reference, true);
        }

        /**
         * Wait for the version of the given document to differ from the given one, whatever changes it (e.g. a save
         * made in the background by an editor, a rollback or the deletion of a version). The document is polled over
         * REST, so this works whichever browser tab (if any) changes it.
         *
         * @param reference the reference of the document to watch
         * @param fromVersion the version the document has before the change
         * @param timeout how long to wait, in seconds
         * @return the version of the document after the change
         * @throws org.openqa.selenium.TimeoutException if the document still has the given version after the timeout
         * @since 18.9.0RC1
         */
        public String waitForVersionChange(EntityReference reference, String fromVersion, int timeout)
        {
            return new FluentWait<>(reference).withTimeout(Duration.ofSeconds(timeout))
                .pollingEvery(Duration.ofMillis(500)).until(documentReference -> {
                    String currentVersion = getPage(documentReference).getVersion();
                    return fromVersion.equals(currentVersion) ? null : currentVersion;
                });
        }

        private Page getPage(EntityReference documentReference)
        {
            try {
                return get(documentReference);
            } catch (Exception e) {
                throw new RuntimeException(String.format("Failed to get the document [%s].", documentReference), e);
            }
        }

        /**
         * @since 16.2.0RC1
         * @since 15.10.8
         */
        public <T> T get(EntityReference reference, Map<String, Object[]> queryParams) throws Exception
        {
            return get(reference, queryParams, true);
        }

        /**
         * Return object model of the passed reference or null if none could be found.
         * 
         * @since 8.0M1
         */
        public <T> T get(EntityReference reference, boolean failIfNotFound) throws Exception
        {
            return get(reference, Map.of(), failIfNotFound);
        }

        /**
         * @since 16.2.0RC1
         * @since 15.10.8
         */
        public <T> T get(EntityReference reference, Map<String, Object[]> queryParams, boolean failIfNotFound)
            throws Exception
        {
            Class<?> resource = getResourceAPI(reference);

            return get(resource, queryParams, reference, failIfNotFound);
        }

        /**
         * @since 9.0RC1
         */
        public Class<?> getResourceAPI(EntityReference reference) throws Exception
        {
            ResourceAPI resource = RESOURCES_MAP.get(reference.getType());

            if (resource == null) {
                throw new Exception("Unsupported type [" + reference.getType() + "]");
            }

            return getLocale(reference) != null ? resource.localeAPI : resource.api;
        }

        /**
         * Return object model of the passed reference with the passed resource URI. Fail if none could be found.
         * 
         * @since 8.0M1
         */
        public <T> T get(Object resourceURI, EntityReference reference) throws Exception
        {
            return get(resourceURI, reference, true);
        }

        /**
         * @since 16.2.0RC1
         * @since 15.10.8
         */
        public <T> T get(Object resourceURI, Map<String, Object[]> queryParams, EntityReference reference) throws Exception
        {
            return get(resourceURI, queryParams, reference, true);
        }

        /**
         * Return object model of the passed reference with the passed resource URI or null if none could be found.
         * 
         * @since 8.0M1
         */
        public <T> T get(Object resourceURI, EntityReference reference, boolean failIfNotFound) throws Exception
        {
            return get(resourceURI, Map.of(), reference, failIfNotFound);
        }

        /**
         * @since 16.2.0RC1
         * @since 15.10.8
         */
        public <T> T get(Object resourceURI, Map<String, Object[]> queryParams, EntityReference reference,
            boolean failIfNotFound) throws Exception
        {
            CloseableHttpResponse response = assertStatusCodes(executeGet(resourceURI, queryParams, reference), false,
                failIfNotFound ? STATUS_OK : STATUS_OK_NOT_FOUND);

            if (response.getCode() == Status.NOT_FOUND.getStatusCode()) {
                return null;
            }

            if (reference != null && reference.getType() == EntityType.ATTACHMENT) {
                return (T) response.getEntity().getContent();
            } else {
                try {
                    try (InputStream stream = response.getEntity().getContent()) {
                        return toResource(stream);
                    }
                } finally {
                    response.close();
                }
            }
        }

        public <T> T get(Object resourceURI, boolean failIfNotFound) throws Exception
        {
            return get(resourceURI, null, failIfNotFound);
        }

        /**
         * @param attachmentReference the reference of the attachment
         * @return the attachment content as byte array
         * @throws Exception when failing to get the attachment content
         * @since 17.3.0RC1
         */
        public byte[] getAttachmentAsByteArray(EntityReference attachmentReference) throws Exception
        {
            try (InputStream stream = get(attachmentReference)) {
                return IOUtils.toByteArray(stream);
            }
        }

        public InputStream getInputStream(String resourceUri, Map<String, ?> queryParams, Object... elements)
            throws Exception
        {
            return this.testUtils.getInputStream(getBaseURL(), resourceUri, queryParams, elements);
        }

        public InputStream postRESTInputStream(Object resourceUri, Object restObject, Object... elements)
            throws Exception
        {
            return postInputStream(resourceUri, restObject, Collections.<String, Object[]>emptyMap(), elements);
        }

        public InputStream postInputStream(Object resourceUri, Object restObject, Map<String, Object[]> queryParams,
            Object... elements) throws Exception
        {
            return executePost(resourceUri, restObject, queryParams, elements).getEntity().getContent();
        }

        public <T> T toResource(InputStream is) throws JAXBException
        {
            return (T) unmarshaller.unmarshal(is);
        }

        protected InputStream toResourceInputStream(Object restObject) throws JAXBException
        {
            InputStream resourceStream;
            if (restObject instanceof InputStream) {
                resourceStream = (InputStream) restObject;
            } else if (restObject instanceof byte[]) {
                resourceStream = new ByteArrayInputStream((byte[]) restObject);
            } else {
                ByteArrayOutputStream stream = new ByteArrayOutputStream();
                marshaller.marshal(restObject, stream);
                resourceStream = new ByteArrayInputStream(stream.toByteArray());
            }

            return resourceStream;
        }

        /**
         * @since 7.3
         */
        public CloseableHttpResponse executeGet(EntityReference reference) throws Exception
        {
            Class<?> resource = getResourceAPI(reference);

            return executeGet(resource, reference);
        }

        /**
         * @since 8.0M1
         */
        public CloseableHttpResponse executeGet(Object resourceURI, EntityReference reference) throws Exception
        {
            return executeGet(resourceURI, toElements(reference));
        }

        /**
         * @since 16.2.0RC1
         * @since 15.10.8
         */
        public CloseableHttpResponse executeGet(Object resourceURI, Map<String, Object[]> queryParams,
            EntityReference reference) throws Exception
        {
            return executeGet(resourceURI, queryParams, toElements(reference));
        }

        public CloseableHttpResponse executeGet(Object resourceUri, Object... elements) throws Exception
        {
            return executeGet(resourceUri, Collections.<String, Object[]>emptyMap(), elements);
        }

        public CloseableHttpResponse executeGet(Object resourceUri, Map<String, Object[]> queryParams,
            Object... elements) throws Exception
        {
            // Build URI
            String uri = createUri(resourceUri, queryParams, elements).toString();

            return this.testUtils.executeGet(uri);
        }

        /**
         * @return the body of the response as a string, failing if the resource cannot be retrieved
         * @since 18.8.0RC1
         */
        public String getString(Object resourceUri, Map<String, Object[]> queryParams, Object... elements)
            throws Exception
        {
            try (CloseableHttpResponse response = executeGet(resourceUri, queryParams, elements)) {
                assertStatusCodes(response, false, STATUS_OK);

                return EntityUtils.toString(response.getEntity());
            }
        }

        /**
         * @return the body of the response as a string, failing if the resource cannot be retrieved
         * @since 18.8.0RC1
         */
        public String getString(Object resourceUri, Object... elements) throws Exception
        {
            return getString(resourceUri, Collections.<String, Object[]>emptyMap(), elements);
        }

        public CloseableHttpResponse executePost(Object resourceUri, Object restObject, Object... elements)
            throws Exception
        {
            return executePost(resourceUri, restObject, Collections.<String, Object[]>emptyMap(), elements);
        }

        public CloseableHttpResponse executePost(Object resourceUri, Object restObject,
            Map<String, Object[]> queryParams, Object... elements) throws Exception
        {
            // Build URI
            String uri = createUri(resourceUri, queryParams, elements).toString();

            try (InputStream resourceStream = toResourceInputStream(restObject)) {
                return this.testUtils.executePost(uri, resourceStream, MediaType.APPLICATION_XML);
            }
        }

        public CloseableHttpResponse executePut(Object resourceUri, Object restObject, Object... elements)
            throws Exception
        {
            return executePut(resourceUri, restObject, Collections.<String, Object[]>emptyMap(), elements);
        }

        public CloseableHttpResponse executePut(Object resourceUri, Object restObject,
            Map<String, Object[]> queryParams, Object... elements) throws Exception
        {
            // Build URI
            String uri = createUri(resourceUri, queryParams, elements).toString();

            try (InputStream resourceStream = toResourceInputStream(restObject)) {
                return this.testUtils.executePut(uri, resourceStream, MediaType.APPLICATION_XML);
            }
        }

        public CloseableHttpResponse executeDelete(Object resourceUri, Object... elements) throws Exception
        {
            return executeDelete(resourceUri, Collections.<String, Object[]>emptyMap(), elements);
        }

        public CloseableHttpResponse executeDelete(Object resourceUri, Map<String, Object[]> queryParams,
            Object... elements) throws Exception
        {
            // Build URI
            String uri = createUri(resourceUri, queryParams, elements).toString();

            return this.testUtils.executeDelete(uri);
        }

        public URI createUri(Object resourceUri, Map<String, Object[]> queryParams, Object... elements)
        {
            if (resourceUri instanceof URI) {
                return (URI) resourceUri;
            }

            // Create URI builder
            UriBuilder builder = getUriBuilder(resourceUri, queryParams);

            // Build URI
            URI uri;
            if (elements.length > 0 && elements[0] == ELEMENTS_ENCODED) {
                uri = builder.buildFromEncoded(Arrays.copyOfRange(elements, 1, elements.length));
            } else {
                uri = builder.build(elements);
            }

            return uri;
        }

        public UriBuilder getUriBuilder(Object resourceUri, Map<String, Object[]> queryParams)
        {
            // Create URI builder
            UriBuilder builder;
            if (resourceUri instanceof Class) {
                builder = getUriBuilder((Class) resourceUri);
            } else {
                String stringResourceUri = (String) resourceUri;
                builder = UriBuilder.fromUri(getBaseURL().substring(0, getBaseURL().length() - 1))
                    .path(!stringResourceUri.isEmpty() && stringResourceUri.charAt(0) == '/'
                        ? stringResourceUri.substring(1) : stringResourceUri);
            }

            // Add query parameters
            if (queryParams != null) {
                for (Map.Entry<String, Object[]> entry : queryParams.entrySet()) {
                    builder.queryParam(entry.getKey(), entry.getValue());
                }
            }

            return builder;
        }

        protected UriBuilder getUriBuilder(Class<?> resource)
        {
            return UriBuilder.fromUri(getBaseURL()).path(resource);
        }

        public byte[] getBuffer(String resourceUri, Map<String, Object[]> queryParams, Object... elements)
            throws Exception
        {
            InputStream is = getInputStream(resourceUri, queryParams, elements);

            byte[] buffer;
            try {
                buffer = IOUtils.toByteArray(is);
            } finally {
                is.close();
            }

            return buffer;
        }

        public <T> T getResource(String resourceUri, Map<String, Object[]> queryParams, Object... elements)
            throws Exception
        {
            T resource;
            try (InputStream is = getInputStream(resourceUri, queryParams, elements)) {
                resource = (T) unmarshaller.unmarshal(is);
            }

            return resource;
        }

        public static Property getProperty(String name, org.xwiki.rest.model.jaxb.Object preferencesObject,
            boolean create)
        {
            for (Property property : preferencesObject.getProperties()) {
                if (property.getName().equals(name)) {
                    return property;
                }
            }

            if (create) {
                Property property = property(name, null);
                preferencesObject.getProperties().add(property);

                return property;
            }

            return null;
        }
    }

    /**
     * Disable Syntax Highlighting.
     *
     * @since 9.7RC1
     */
    public void disableSyntaxHighlighting() throws Exception
    {
        ObjectPropertyReference enabledPropertyReference =
            new ObjectPropertyReference("enabled", new ObjectReference("SyntaxHighlighting.ConfigurationClass[0]",
                new DocumentReference(getCurrentWiki(), "SyntaxHighlighting", "Configuration")));

        Property property = new Property();
        property.setValue("0");

        TestUtils.assertStatusCodes(
            rest().executePut(ObjectPropertyResource.class, property, rest().toElements(enabledPropertyReference)),
            true, STATUS_ACCEPTED);
    }

    /**
     * @since 11.5RC1
     */
    public void switchTab(String tabHandle)
    {
        getDriver().switchTo().window(tabHandle);
    }

    /**
     * @since 11.5RC1
     */
    public String getCurrentTabHandle()
    {
        return getDriver().getWindowHandle();
    }

    /**
     * @since 11.5RC1
     */
    public String openLinkInTab(By by, String... existingTabHandles)
    {
        getDriver().findElement(by).sendKeys(Keys.chord(Keys.CONTROL, Keys.RETURN));

        // It might take a bit of time for the driver to know there's another window.
        getDriver().waitUntilCondition(input -> input.getWindowHandles().size() == existingTabHandles.length + 1);
        Set<String> windowHandles = getDriver().getWrappedDriver().getWindowHandles();
        String newTabHandle = null;
        List<String> tabHandles = Arrays.asList(existingTabHandles);
        for (String handle : windowHandles) {
            if (!tabHandles.contains(handle)) {
                newTabHandle = handle;
                break;
            }
        }
        return newTabHandle;
    }

    /**
     * @since 11.5
     * @since 11.6RC1
     */
    public void closeTab(String secondTabHandle)
    {
        String currentTab = getCurrentTabHandle();
        switchTab(secondTabHandle);
        getDriver().close();
        switchTab(currentTab);
    }

    /**
     * @param path the resource path
     * @return the corresponding {@link File}
     * @throws URISyntaxException
     * @since 17.3.0RC1
     */
    public File getResourceFile(String path) throws URISyntaxException
    {
        URL resource = getClass().getResource(path);
        return Paths.get(resource.toURI()).toFile();
    }

    public String toBrowserUri(String uri) throws URISyntaxException
    {
        URIBuilder builder = new URIBuilder(uri);
        builder.setHost(getCurrentExecutor().getBrowserHost());
        builder.setPort(getCurrentExecutor().getBrowserPort());

        return builder.build().toString();        
    }

    public String toHttpClientUri(String uri) throws URISyntaxException
    {
        URIBuilder builder = new URIBuilder(uri);
        builder.setHost(getCurrentExecutor().getHttpClientHost());
        builder.setPort(getCurrentExecutor().getHttpClientPort());

        return builder.build().toString();
    }
}
