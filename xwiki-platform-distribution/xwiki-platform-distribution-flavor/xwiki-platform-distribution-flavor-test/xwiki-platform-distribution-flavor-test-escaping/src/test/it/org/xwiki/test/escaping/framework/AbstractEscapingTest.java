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

package org.xwiki.test.escaping.framework;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.io.BasicHttpClientConnectionManager;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.ProtocolException;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.http.internal.XWikiHTTPClient;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.validator.ValidationError;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Abstract base class for escaping tests. Implements common initialization pattern and some utility methods like URL
 * escaping, retrieving page content by URL etc. Subclasses need to implement parsing and custom tests.
 * <p>
 * Subclasses pass the pattern matching the names of the files they can handle.
 * <p>
 * The XWiki server is started once for all the subclasses (see {@link XWikiInstanceExtension}), so a test class can
 * also be run alone using -Dtest=ClassName.
 * <p>
 * The following configuration properties are supported (set in maven):
 * <ul>
 * <li>pattern (optional): Additional pattern to select files to be tested (use -Dpattern="substring-regex"). Matches
 * all files if empty.</li>
 * </ul>
 * <p>
 * Automatic tests (see {@link AbstractAutomaticTest}) additionally support:
 * <ul>
 * <li>patternExcludeFiles (optional): List of RegEx patterns to exclude files from the tests</li>
 * </ul>
 * 
 * @version $Id$
 * @since 2.5M1
 */
@ExtendWith(XWikiInstanceExtension.class)
public abstract class AbstractEscapingTest
{
    /**
     * Static part of the test URL.
     */
    private static final String URL_START = "http://127.0.0.1:8080/xwiki/bin/";

    /**
     * Language parameter name.
     */
    private static final String LANGUAGE = "language";

    /**
     * Secret token parameter name.
     */
    private static final String SECRET_TOKEN = "form_token";

    /**
     * HTTP client shared between all subclasses.
     */
    private static XWikiHTTPClient client;

    /**
     * A flag controlling login. If true, administrator credentials are used.
     */
    private static boolean loggedIn = true;

    /**
     * Stores two cached tokens, one for each value of loggedIn (false -> 0, true -> 1).
     */
    private static String[] secretTokens = new String[2];

    private static Set<String> XML_MIMETYPES = new HashSet<>(Arrays.asList("text/html", "text/xml", "application/xml"));

    /**
     * File name of the template to use.
     */
    protected String name;

    /**
     * User provided data found in the file.
     */
    protected Set<String> userInput;

    /**
     * Pattern used to match files by name.
     */
    private Pattern namePattern;

    /**
     * Create new AbstractEscapingTest.
     * 
     * @param fileNameMatcher regex pattern used to filter files by name
     */
    protected AbstractEscapingTest(Pattern fileNameMatcher)
    {
        this.namePattern = fileNameMatcher;
    }

    /**
     * Change multi-language mode. Note: XWiki server must already be started.
     * 
     * @param enabled enable the multi-language mode if true, disable otherwise
     */
    protected static void setMultiLanguageMode(boolean enabled)
    {
        String url = AbstractEscapingTest.URL_START + "save/XWiki/XWikiPreferences?";
        url += SECRET_TOKEN + "=" + getSecretToken();
        url += "&XWiki.XWikiPreferences_0_languages=&XWiki.XWikiPreferences_0_multilingual=";
        AbstractEscapingTest.getUrlContent(url + (enabled ? 1 : 0));
        // set language=en to prevent false positives coming from the cookies
        String langUrl = AbstractEscapingTest.URL_START + "view/Main/?" + LANGUAGE + "=en";
        AbstractEscapingTest.getUrlContent(langUrl);
    }

    /**
     * Highlight some code without specifying its language, which makes Pygments load all its lexers. This takes 10 to 20
     * seconds the first time, depending on the load of the machine, and would otherwise make the first tested page
     * displaying such code reach the timeout of the tests. Note: XWiki server must already be started.
     */
    protected static void warmUpCodeHighlighting()
    {
        String url = createUrl("preview", "Main", "CodeHighlighting", Map.of("content", "{{code}}code{{/code}}"));
        try (XWikiHTTPClient warmUpClient = new XWikiHTTPClient("XWiki", 120000)) {
            warmUpClient.setDefaultCredentials(TestUtils.ADMIN_CREDENTIALS);
            String content = warmUpClient.executeGet(url,
                (response, context) -> EntityUtils.toString(response.getEntity()));
            assertTrue(content.contains("class=\"code\""), "The code macro was not executed for URL: " + url);
        } catch (IOException exception) {
            throw new RuntimeException("Error retrieving URL: " + url, exception);
        }
    }

    /**
     * Initialize the test for the given file: check if the file name matches the supported name pattern and parse the
     * file. Called only once, before the test is run.
     *
     * @param name file name to use
     * @param reader the reader associated with the file data, not used after the initialization
     * @return true if the test was initialized and should be run, false if the file isn't supported (the test is then
     *     not run at all)
     */
    public boolean initialize(String name, final Reader reader)
    {
        this.name = name;
        if (!fileNameMatches(name) || !patternMatches(name) || isExcludedFile(name)) {
            // TODO debug log the reason why the test was skipped
            return false;
        }

        this.userInput = parse(reader);
        return true;
    }

    /**
     * Check if the internal file name pattern matches the given file name.
     * 
     * @param fileName file name to check
     * @return true if the name matches, false otherwise
     */
    protected boolean fileNameMatches(String fileName)
    {
        return this.namePattern != null && this.namePattern.matcher(fileName).matches();
    }

    /**
     * Check if the system property "pattern" matches (substring regular expression) the file name. Empty pattern
     * matches everything.
     * 
     * @param fileName file name to check
     * @return true if the pattern matches, false otherwise
     */
    protected boolean patternMatches(String fileName)
    {
        String pattern = System.getProperty("pattern", "");
        if (pattern == null || "".equals(pattern)) {
            return true;
        }
        return Pattern.matches(".*" + pattern + ".*", fileName);
    }

    /**
     * Check if the given file should be excluded from the tests.
     * 
     * @param fileName file name to check
     * @return true if the file should be excluded, false otherwise
     */
    protected abstract boolean isExcludedFile(String fileName);

    /**
     * Parse the file and collect parameters controlled by the user.
     * 
     * @param reader the reader associated with the file
     * @return collection of user-controlled input parameters
     */
    protected abstract Set<String> parse(Reader reader);

    /**
     * Check if the authentication status.
     * 
     * @return true if the requests will be sent authenticated as admin, false otherwise
     */
    protected static boolean isLoggedIn()
    {
        return loggedIn;
    }

    /**
     * Set authentication status.
     * 
     * @param value the value to set
     */
    protected static void setLoggedIn(boolean value)
    {
        loggedIn = value;
    }

    /**
     * Download a page from the server and return its content. Throws a {@link RuntimeException} on connection problems
     * etc.
     * 
     * @param url URL of the page
     * @return content of the page
     */
    protected static URLContent getUrlContent(String url)
    {
        XWikiHTTPClient client = getClient();

        if (isLoggedIn()) {
            client.setDefaultCredentials(TestUtils.ADMIN_CREDENTIALS);
        }

        try {
            return client.executeGet(url, (response, context) -> {
                int statusCode = response.getCode();
                switch (statusCode) {
                    case HttpStatus.SC_OK:
                        // everything is fine
                        break;
                    case HttpStatus.SC_UNAUTHORIZED:
                        // do not fail on 401 (unauthorized), used in some tests
                        System.out.println("WARNING, Ignoring status 401 (unauthorized) for URL: " + url);
                        break;
                    case HttpStatus.SC_CONFLICT:
                        // do not fail on 409 (conflict), used in some templates
                        System.out.println("WARNING, Ignoring status 409 (conflict) for URL: " + url);
                        break;
                    case HttpStatus.SC_NOT_FOUND:
                        // ignore 404 (the page is still rendered)
                        break;
                    case HttpStatus.SC_INTERNAL_SERVER_ERROR:
                        // ignore 500 (internal server error)
                        break;
                    default:
                        throw new RuntimeException("HTTP GET request returned status " + statusCode + " ("
                            + response.getReasonPhrase() + ") for URL: " + url);
                }

                return new URLContent(response.getHeader("Content-Type").getValue(),
                    EntityUtils.toByteArray(response.getEntity()));
            });
        } catch (IOException exception) {
            throw new RuntimeException("Error retrieving URL: " + url, exception);
        }
    }

    /**
     * URL-escape given string.
     * 
     * @param str string to escape, "" is used if null
     * @return URL-escaped {@code str}
     */
    protected static String escapeUrl(String str)
    {
        try {
            return URLEncoder.encode(str == null ? "" : str, "UTF-8");
        } catch (UnsupportedEncodingException exception) {
            // should not happen
            throw new RuntimeException("Should not happen: ", exception);
        }
    }

    /**
     * Get an instance of the HTTP client to use.
     * 
     * @return HTTP client initialized with admin credentials
     */
    protected static XWikiHTTPClient getClient()
    {
        if (AbstractEscapingTest.client == null) {
            RequestConfig.Builder requestConfigBuilder = RequestConfig.custom();
            // The code that prevents circular redirects (HttpMethodDirector#processRedirectResponse) ignores the query
            // string when comparing the redirect location with the current location. The browser doesn't behave like
            // this
            // and we have pages that redirect to themselves with different query string parameters.
            requestConfigBuilder.setCircularRedirectsAllowed(true);

            ConnectionConfig connConfig = ConnectionConfig.custom().setConnectTimeout(30, TimeUnit.SECONDS)
                .setSocketTimeout(20, TimeUnit.SECONDS).build();
            BasicHttpClientConnectionManager cm = new BasicHttpClientConnectionManager();
            cm.setConnectionConfig(connConfig);

            XWikiHTTPClient adminClient = new XWikiHTTPClient(XWikiHTTPClient.builder()
                .setDefaultRequestConfig(requestConfigBuilder.build()).setConnectionManager(cm));

            // set up admin credentials
            adminClient.setDefaultCredentials(TestUtils.ADMIN_CREDENTIALS);

            AbstractEscapingTest.client = adminClient;
        }
        return AbstractEscapingTest.client;
    }

    @Override
    public String toString()
    {
        return this.name + ' ' + this.userInput;
    }

    /**
     * Check for unescaped data in the given {@code content}. Throws {@link RuntimeException} on errors.
     * 
     * @param url URL used in the test
     * @return list of found validation errors
     */
    protected List<ValidationError> getUnderEscapingErrors(String url)
    {
        // TODO better use XWiki logging
        System.out.println("Testing URL: " + url);

        URLContent content = null;
        try {
            content = AbstractEscapingTest.getUrlContent(url);
        } catch (RuntimeException e) {
            if (e.getCause() instanceof ProtocolException protocolException
                && protocolException.getMessage().startsWith("Invalid redirect URI")) {
                // Don't fail the test if we can't follow a redirect because the redirect location can be taken from the
                // request parameters which are controlled by the test and most of the tests use values that are not
                // valid URLs. The code that performs the redirect always assumes the redirect URL is valid.
                System.out.println(e.getCause().getMessage());
                return Collections.emptyList();
            } else {
                throw e;
            }
        }

        // TODO: add support for other types than XML
        if (content.getType() == null || XML_MIMETYPES.contains(content.getType().getMimeType())
            || content.getType().getMimeType().endsWith("+xml")) {
            String where = "  Template: " + this.name + "\n  URL: " + url;
            assertNotNull(content, "Response is null\n" + where);
            XMLEscapingValidator validator = new XMLEscapingValidator();
            validator.setDocument(new ByteArrayInputStream(content.getContent()));
            try {
                return validator.validate();
            } catch (EscapingError error) {
                // most probably false positive, generate an error instead of failing the test
                throw new RuntimeException(EscapingError.formatMessage(error.getMessage(), this.name, url, null));
            }
        } else {
            System.err.println("WARN: Unsupported content type [" + content.getType() + "] for URL [" + url + "]");

            return Collections.emptyList();
        }
    }

    /**
     * A convenience method that throws an {@link EscapingError} on failure.
     *
     * @param url URL used in the test
     * @param description description of the test
     */
    protected void checkUnderEscaping(String url, String description)
    {
        List<ValidationError> errors = getUnderEscapingErrors(url);
        if (!errors.isEmpty()) {
            throw new EscapingError("Escaping test for " + description + " failed.", this.name, url, errors);
        }
    }

    /**
     * Create the target URL from the given parameters. URL-escapes everything. Adds language=en if the parameter map
     * does not contain language parameter.
     * 
     * @param action action to use, "view" is used if null
     * @param space space name to use, "Main" is used if null
     * @param page page name to use, "WebHome" is used if null
     * @param parameters list of parameters with values, parameters are omitted if null, "" is used is a value is null
     * @return the resulting absolute URL
     */
    protected static String createUrl(String action, String space, String page, Map<String, String> parameters)
    {
        return createUrl(action, space, page, parameters, true);
    }

    /**
     * Create the target URL from the given parameters. URL-escapes everything. Adds secret token if needed.
     * 
     * @param action action to use, "view" is used if null
     * @param space space name to use, "Main" is used if null
     * @param page page name to use, "WebHome" is used if null
     * @param parameters list of parameters with values, parameters are omitted if null, "" is used is a value is null
     * @param addLanguage add language=en if it is not set in the parameter map
     * @return the resulting absolute URL
     */
    protected static String createUrl(String action, String space, String page, Map<String, String> parameters,
        boolean addLanguage)
    {
        return createUrlWithSpaces(action, List.of(space == null ? "Main" : space), page, parameters, addLanguage);
    }

    /**
     * Create the target URL from the given parameters. URL-escapes everything. Adds secret token if needed.
     *
     * @param action action to use, "view" is used if null
     * @param spaces the names of the space and of its parent spaces, starting with the top level space
     * @param page page name to use, "WebHome" is used if null
     * @param parameters list of parameters with values, parameters are omitted if null, "" is used is a value is null
     * @param addLanguage add language=en if it is not set in the parameter map
     * @return the resulting absolute URL
     */
    protected static String createUrlWithSpaces(String action, List<String> spaces, String page,
        Map<String, String> parameters, boolean addLanguage)
    {
        String url = URL_START + escapeUrl(action == null ? "view" : action) + "/";
        for (String space : spaces) {
            url += escapeUrl(space) + "/";
        }
        url += escapeUrl(page == null ? "WebHome" : page);

        String delimiter = "?";
        if (parameters != null) {
            for (String parameter : parameters.keySet()) {
                if (parameter != null && !"".equals(parameter)) {
                    String value = parameters.get(parameter);
                    url += delimiter + escapeUrl(parameter) + "=" + escapeUrl(value);
                }
                delimiter = "&";
            }
        }
        // special handling for language parameter to exclude false positives (language setting is saved in cookies and
        // sent on subsequent requests)
        if (addLanguage && (parameters == null || !parameters.containsKey(LANGUAGE))) {
            url += delimiter + LANGUAGE + "=en";
        }
        // some tests need to create or delete pages, we add secret token to avoid CSRF protection failures
        if ((action == null || !"edit".equals(action))
            && (parameters == null || !parameters.containsKey(SECRET_TOKEN))) {
            url += delimiter + SECRET_TOKEN + "=" + getSecretToken();
        }
        return url;
    }

    /**
     * Get the secret token used for CSRF protection. Caches 2 tokens (for logged in and logged out) on the first call.
     * 
     * @return anti-CSRF secret token, or empty string on error
     * @since 3.2M1
     */
    protected static String getSecretToken()
    {
        int index = isLoggedIn() ? 1 : 0;
        if (secretTokens[index] == null) {
            secretTokens[index] = getSecretTokenFromPage();
        }
        return secretTokens[index];
    }

    /**
     * Parse a wiki page to get the current secret token.
     * 
     * @return secret token
     */
    private static String getSecretTokenFromPage()
    {
        Pattern pattern = Pattern.compile("<input[^>]+" + SECRET_TOKEN + "[^>]+value=('|\")([^'\"]+)");
        try {
            String url = createUrl("edit", "Main", "WebHome", null);
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(AbstractEscapingTest.getUrlContent(url).getContent())));
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher matcher = pattern.matcher(line);
                if (matcher.find() && matcher.groupCount() == 2) {
                    return matcher.group(2);
                }
            }
        } catch (IOException exception) {
            exception.printStackTrace();
        }
        // something went really wrong
        System.out.println("WARNING, Failed to cache anti-CSRF secret token, some tests might fail!");
        return "";
    }
}
