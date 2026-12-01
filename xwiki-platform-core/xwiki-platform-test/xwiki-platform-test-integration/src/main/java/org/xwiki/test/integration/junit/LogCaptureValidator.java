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
package org.xwiki.test.integration.junit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.test.junit5.FailingTestDebuggingTestExecutionListener;

/**
 * Validate logs against default excludes/expected lines and those registered by the tests.
 *
 * @version $Id$
 * @since 11.4RC1
 */
public class LogCaptureValidator
{
    private static final Logger LOGGER = LoggerFactory.getLogger(LogCaptureValidator.class);

    private static final String NL = "\n";

    /**
     * The content making a log entry fail the validation (unless it's excluded or expected): errors, Velocity
     * deprecations, the Tomcat resource cache warning and abusive modifications of cached documents. Other warnings
     * and JavaScript errors are not validated, see
     * <a href="https://forum.xwiki.org/t/remove-log-validation-for-functional-tests/6026">this forum thread</a> and
     * <a href="https://forum.xwiki.org/t/enable-back-failing-the-build-on-error-logs-in-the-ci/18999">this one</a>.
     * Some global excludes below are about warnings, and are kept for when warnings are validated.
     */
    private static final List<String> SEARCH_STRINGS = Arrays.asList(
        // Any error logged by XWiki, the other containers (database, Solr, browser...) or the test framework, as a
        // simple substring match.
        "ERROR",
        "Deprecated usage of",
        // Tomcat emits this WARN when its resource cache (cacheMaxSize in the WAR's META-INF/context.xml) is too small
        // to hold all XWiki static resources. Fail the build so we raise cacheMaxSize.
        "because there was insufficient free space available after evicting expired cache entries",
        // XWikiDocument#setMetaDataDirty logs this WARN (with a stack trace, when deprecated usage logging is enabled,
        // which is the default) when a document instance coming from the document cache is modified. Such a
        // modification is a bug, since the change is visible to every other user of the cached instance even when
        // it's not saved. Fail the build so that the code modifies a clone of the document instead.
        "Abusive modification of the cached document");

    private static final List<Line> GLOBAL_EXCLUDES = Arrays.asList(
        // See https://jira.xwiki.org/browse/XCOMMONS-1627
        new Line("Could not validate integrity of download from file"),
        // Warning that can happen on Tomcat when the generation of the random takes a bit long to execute.
        // TODO: fix this so that it doesn't happen. It could mean that we're not using the right secure random
        // implementation and we're using a too slow one.
        new Line("Creation of SecureRandom instance for session ID generation using [SHA1PRNG] took"),
        // Firefox Selenium Driver warning
        new Line("Marionette\tWARN"),
        new Line("Loading extension 'screenshots@mozilla.org': "),
        // The LibreOffice container outputs this error on startup. We should try to understand why it kills LO before
        // restarting it.
        new Line("Office process died with exit code 81; restarting it"),
        // When executing tests on PosgtreSQL we get the following errors when the hibernate upgrade code kicks in at
        // XWiki startup
        new Line("relation \"xwikidbversion\" does not exist at character 45"),
        new Line("relation \"xwikidoc\" does not exist at character 29"),
        new Line("relation \"hibernate_sequence\" already exists"),
        // Jetty 9.4.x emits some warning about ASM, see https://github.com/eclipse/jetty.project/issues/2412
        // Remove once "latest" image of the Jetty container doesn't have the issue anymore
        new Line("Unknown asm implementation version, assuming version"),
        // Note: Happens when verbose is turned on
        new Line("Collision between core extension [javax.annotation:javax.annotation-api"),
        new Line("MavenExtensionScanner - [javax.annotation:javax.annotation-api/"),
        new Line("Collision between core extension [javax.transaction:javax.transaction-api"),
        new Line("MavenExtensionScanner - [javax.transaction:javax.transaction-api/"),
        // Appears only for PostgreSQL database.
        new Line("WARNING: enabling \"trust\" authentication for local connections"),
        // See: https://jira.xwiki.org/browse/XWIKI-13609 comments: this log could still happen from time to time.
        new Line("Failed to save job status"),
        // When updating a collection Hibernate start by deleting the existing elements and HSQLDB complains when there
        // is actually nothing to delete it seems
        new Line("SQL Warning Code: -1100, SQLState: 02000"),
        new Line("no data"),

        // See https://jira.xwiki.org/browse/XWIKI-16484
        new Line("SQL Error: -104, SQLState: 23505"),
        new Line("integrity constraint violation: unique constraint or index violation; SYS_PK_10260 table: XWIKILOCK"),
        new Line("Exception while setting up lock"),
        new Line("com.xpn.xwiki.XWikiException: Error number 13006 in 3: Exception while locking document for lock"
            + " [userName = [XWiki.superadmin], docId = [6152552094868048244],"
            + " date = [Tue Jun 18 12:21:51 CEST 2019]]"),
        new Line("Caused by: jakarta.persistence.PersistenceException:"
            + " org.hibernate.exception.ConstraintViolationException: could not execute statement"),
        new Line("Caused by: org.hibernate.exception.ConstraintViolationException: could not execute statement"),
        new Line("Caused by: java.sql.SQLIntegrityConstraintViolationException: integrity constraint violation: "
            + "unique constraint or index violation; SYS_PK_10260 table: XWIKILOCK"),
        new Line("Caused by: org.hsqldb.HsqlException: integrity constraint violation:"
            + " unique constraint or index violation; SYS_PK_10260 table: XWIKILOCK"),

        // Deprecated Hibernate 5 HQL syntax and text column lengths still used by XWiki, converted with a warning.
        // TODO: remove once the legacy queries and mappings are migrated (https://jira.xwiki.org/browse/XWIKI-19708)
        new Line("Deprecated usage of the HQL paths [alias.id.property]"),
        new Line("] mapped with the type [text]: the column gets the large character type of the database"),

        // Solr brings since 8.1.1 jetty dependencies in the classloader, so the upgrade might warn about collisions
        new Line("Collision between core extension [org.eclipse.jetty:jetty-http"),
        new Line("MavenExtensionScanner - [org.eclipse.jetty:jetty-http"),
        new Line("Collision between core extension [org.eclipse.jetty:jetty-io"),
        new Line("MavenExtensionScanner - [org.eclipse.jetty:jetty-io"),
        new Line("Collision between core extension [org.eclipse.jetty:jetty-util"),
        new Line("MavenExtensionScanner - [org.eclipse.jetty:jetty-util"),
        // This warning is not coming from XWiki but from one jetty dependency, apparently a configuration is not
        // properly used on Solr part. More details can be found there:
        // https://github.com/eclipse/jetty.project/issues/3454
        new Line("No Client EndPointIdentificationAlgorithm configured for SslContextFactory"),

        // Java 11 restriction on field access
        new Line("WARNING: An illegal reflective access operation has occurred"),
        new Line("WARNING: Illegal reflective access by "),
        new Line("WARNING: Please consider reporting this to the maintainers of"),
        new Line("WARNING: Use --illegal-access=warn to enable warnings of further illegal reflective "
            + "access operations"),
        new Line("WARNING: All illegal access operations will be denied in a future release"),

        // This warning happens in tests when using firefox.
        // It seems related to this closed issue https://github.com/SeleniumHQ/docker-selenium/issues/388
        // we might want to fix this using shm_size argument as explained in the thread, but AFAICS it doesn't guarantee
        // to solve the issue and will potentially consume more memory. Moreover the log error doesn't look related
        // to any problem during our tests.
        // The warning is something such as:
        // Connection reset by peer:
        // file /builds/worker/workspace/build/src/ipc/chromium/src/chrome/common/ipc_channel_posix.cc, line 357
        // But the path might be different from machine to machine, and the error might be localized.
        // So we keep only the end of the path to match warnings in different configurations.
        new Line("ipc/chromium/src/chrome/common/ipc_channel_posix.cc"),

        // Warning obtained locally only so far when testing with firefox.
        // It's related to this issue: https://bugzilla.mozilla.org/show_bug.cgi?id=1132140
        // It shouldn't have any impact on our tests.
        new Line(" ../glib/gobject/gsignal.c:3498: signal name 'load_complete' is invalid"),

        // Happened only locally so far, might be related to a bad configuration, anyway it shouldn't have any impact
        // on our tests.
        new Line("Unable to open /var/lib/flatpak/exports/share/dconf/profile/user"),

        // Triggered by the HTML5 Validator.
        // This should be fixed with https://jira.xwiki.org/browse/XWIKI-16791
        new Line("The “type” attribute is unnecessary for JavaScript resources."),

        // This error apparently occurs because an async resource was still loading when we move to another page
        // This is most certainly related to some pages for which we don't wait the JS to be loaded properly before
        // making some assertion or interactions.
        new Line("java.lang.IllegalStateException: Response is ABORTED"),

        // Warning obtain from time to time in case of slow network, the full warning is:
        // There was an error managing geckodriver 0.26.0 (github-production-release-asset-2e65be.s3.amazonaws.com:
        // Temporary failure in name resolution) ... trying again using cache and mirror
        new Line("There was an error managing geckodriver 0.[0-9]+.0 "
            + "(.*: Temporary failure in name resolution) ... trying again using cache and mirror", true),

        // See https://github.com/testcontainers/testcontainers-java/issues/2209
        new Line("WARNING: A connection to http://docker.socket/ was leaked. Did you forget to close a response body?"),

        // See https://jira.xwiki.org/browse/XCOMMONS-2911
        new Line("Can't find any existing component with class \\[org.xwiki.([\\w]+\\.?)+\\]. "
            + "Ignoring it.", true),

        // See https://jira.xwiki.org/browse/XWIKI-23939
        new Line("Right unregistration is disabled on purpose as it's creating cache problems right now. "
            + "In case of a need to debug this call was triggered for right [like]."),

        // See https://jira.xwiki.org/browse/XWIKI-22043
        new Line("org.xwiki.script.internal.safe.ScriptSafeProvider"),

        // Logged at error level by Jersey when writing a REST response fails after it was committed, which is what
        // happens when the client (e.g. the browser moving to another page) closes the connection before receiving
        // the whole response. Its stack trace ends with a broken pipe (an expected line), but the entry can be split
        // when other output is printed in the middle of the stack trace, so exclude it by its first line.
        // See https://github.com/eclipse-ee4j/jersey/issues/4420
        new Line("An I/O error has occurred while writing a response message entity to the container output stream.")
    );

    private static final List<Line> GLOBAL_EXPECTED = Arrays.asList(
        // Broken pipes can happen when the browser moves away from the current page and there are unfinished
        // queries happening on the server side. These are normal errors that can happen for normal users too and
        // we shouldn't consider them faults.
        new Line("Caused by: java.io.IOException: Broken pipe"),
        // Can happen when the Servlet Container fails to write the response to the socket open with the client
        // (Browser). This probably means that the docker containers don't see each other anymore, probably because
        // one is closed (client one) before the server one is stopped.
        new Line("Caused by: java.io.IOException: Connection reset by peer"),
        // Warning coming from the XWikiDockerExtension when in verbose mode (which is our default on the CI)
        new Line("Failure when attempting to lookup auth config")
    );

    private static final StackTraceLogParser LOG_PARSER = new StackTraceLogParser();

    /**
     * @param logContent the log content to validate
     * @param configuration the user-registered excludes and expected log lines
     */
    public void validate(String logContent, LogCaptureConfiguration configuration)
    {
        validate(logContent, configuration, true);
    }

    /**
     * @param logContent the log content to validate
     * @param configuration the user-registered excludes and expected log lines
     * @param displayMissing true if warning should be logged when excluded/expected logs are not found
     * @since 11.10
     */
    public void validate(String logContent, LogCaptureConfiguration configuration, boolean displayMissing)
    {
        validate(LOG_PARSER.parse(removeDebuggingInformation(logContent)).stream(), configuration, displayMissing,
            false);
    }

    /**
     * Remove the environment debugging information displayed in the CI when a test fails, since it's not produced by
     * the tested code and it can contain anything (e.g. the command line of processes or Docker containers).
     *
     * @see FailingTestDebuggingTestExecutionListener
     */
    private String removeDebuggingInformation(String logContent)
    {
        List<String> lines = new ArrayList<>();
        boolean insideDebuggingInformation = false;
        for (String line : logContent.split(NL)) {
            if (insideDebuggingInformation) {
                insideDebuggingInformation = !line.contains(FailingTestDebuggingTestExecutionListener.STOP_MESSAGE);
            } else if (line.contains(FailingTestDebuggingTestExecutionListener.START_MESSAGE)) {
                insideDebuggingInformation = true;
            } else {
                lines.add(line);
            }
        }
        return String.join(NL, lines);
    }

    /**
     * Validate the given logs.
     * @param logContent the log content to validate
     * @param configuration the user-registered excludes and expected log lines
     * @param displayMissing true if warning should be logged when excluded/expected logs are not found
     * @param jobLog if {@code true} we don't perform any pre-filtering of the logs using {@link #SEARCH_STRINGS} are
     * we consider they are already prefiltered to select warning and error logs, otherwise if {@code false} a
     * prefiltering is performed to only select the logs matching {@link #SEARCH_STRINGS}.
     * @since 18.1.0RC1
     * @since 17.10.3
     * @since 17.4.9
     * @since 16.10.17
     */
    public void validate(Stream<String> logContent, LogCaptureConfiguration configuration, boolean displayMissing,
        boolean jobLog)
    {
        List<Line> allExcludes = new ArrayList<>();
        allExcludes.addAll(GLOBAL_EXCLUDES);
        allExcludes.addAll(configuration.getExcludedLines());

        List<Line> allExpected = new ArrayList<>();
        allExpected.addAll(GLOBAL_EXPECTED);
        allExpected.addAll(configuration.getExpectedLines());

        List<String> matchingExcludes = new ArrayList<>();
        List<Line> matchingDefinitions = new ArrayList<>();
        List<String> matchingLines =
            getMatchingLines(logContent, allExcludes, allExpected, matchingExcludes, matchingDefinitions, jobLog);

        // At the end of the tests, output warnings for matching excluded lines so that developers can see that
        // there  are excludes that need to be fixed.
        if (!matchingExcludes.isEmpty()) {
            LOGGER.warn("The following lines were matching excluded patterns and need to be fixed: [\n{}\n]",
                StringUtils.join(matchingExcludes, NL));
        }

        if (displayMissing) {
            // Also display not matching excludes and expected so that developers can notice them and realize that the
            // issues that existed might have been fixed. Note however that currently we can't have exclude/expected by
            // configuration (for Docker-based tests) and thus it's possible that there are non matching
            // excludes/expected simply because they exist only in a different configuration.
            displayMissingWarning(configuration.getExcludedLines(), matchingDefinitions, "excludes");
            displayMissingWarning(configuration.getExpectedLines(), matchingDefinitions, "expected");
        }

        // Fail the test if there are matching lines that have no exclude or no expected.
        if (!matchingLines.isEmpty()) {
            throw new AssertionError(String.format("The following lines were matching forbidden content:[\n%s\n]",
                matchingLines.stream().collect(Collectors.joining(NL))));
        }
    }

    private List<String> getMatchingLines(Stream<String> logContent, List<Line> allExcludes, List<Line> allExpected,
        List<String> matchingExcludes, List<Line> matchingDefinitions, boolean jobLog)
    {
        return logContent.filter(p -> {
            if (jobLog) {
                return true;
            } else {
                for (String searchString : SEARCH_STRINGS) {
                    if (p.contains(searchString)) {
                        return true;
                    }
                }
            }
            return false;
        }).filter(p -> {
            for (Line excludedLine : allExcludes) {
                if (isMatching(p, excludedLine)) {
                    matchingExcludes.add(p);
                    matchingDefinitions.add(excludedLine);
                    return false;
                }
            }
            for (Line expectedLine : allExpected) {
                if (isMatching(p, expectedLine)) {
                    matchingDefinitions.add(expectedLine);
                    return false;
                }
            }
            return true;
        }).toList();
    }

    private void displayMissingWarning(List<Line> definitions, List<Line> matchingDefinitions, String missingType)
    {
        List<String> notMatchingLines = new ArrayList<>();
        for (Line line : definitions) {
            if (!matchingDefinitions.contains(line)) {
                notMatchingLines.add(line.getContent());
            }
        }
        if (!notMatchingLines.isEmpty()) {
            LOGGER.warn("""
                The following {} were not matched and could be candidates for removal (beware of configs): [
                {}
                ]""", missingType, StringUtils.join(notMatchingLines, NL));
        }
    }

    private boolean isMatching(String lineToMatch, Line line)
    {
        return (line.isRegex() && lineToMatch.matches(line.getContent()))
            || (!line.isRegex() && lineToMatch.contains(line.getContent()));
    }
}
