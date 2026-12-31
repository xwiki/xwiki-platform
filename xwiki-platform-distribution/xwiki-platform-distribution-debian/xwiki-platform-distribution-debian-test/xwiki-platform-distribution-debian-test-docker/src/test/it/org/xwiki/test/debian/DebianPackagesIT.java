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
package org.xwiki.test.debian;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Validate the Debian packages. What to test is selected with the same system properties as in the other Docker tests:
 * <ul>
 * <li>{@code xwiki.test.ui.servletEngine}: {@code tomcat} (the default) or {@code jetty}</li>
 * <li>{@code xwiki.test.ui.servletEngineTag}: the version of Tomcat is the number it starts with, if any (for example
 * {@code 10} or {@code 10-jdk21}). By default, it's the most recent one which is provided by the system and for which
 * XWiki has a package. It's ignored with Jetty, which is included in the XWiki packages.</li>
 * <li>{@code xwiki.test.ui.database}: {@code mariadb} (the default), {@code mysql} or {@code postgresql}</li>
 * <li>{@code xwiki.test.ui.javaVersion}: the major version of Java. By default, it's the minimum one supported by
 * XWiki, on which the packages depend. It's installed from Adoptium when the system does not provide it.</li>
 * </ul>
 * The system on which the packages are installed can be selected with {@code xwiki.test.debian.system}, which is the
 * name of a Debian based Docker image. By default, it's the current stable version of Debian, or the current Ubuntu LTS
 * with MySQL, which Debian does not provide.
 * <p>
 * The test is skipped when XWiki does not have a package for the servlet engine or the database.
 *
 * @version $Id$
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DebianPackagesIT
{
    /**
     * @param packageId the identifier used in the name of the packages
     * @param service the name of the service running XWiki
     * @param workPath the directory in which the servlet engine creates one directory for each webapp
     * @param tomcat true if it's Tomcat, false if it's Jetty
     */
    private record ServletEngine(String packageId, String service, String workPath, boolean tomcat)
    {
    }

    private static final String TOMCAT = "tomcat";

    private static final ServletEngine XJETTY = new ServletEngine("xjetty", "xwiki", "/var/lib/xwiki/work", false);

    /**
     * Indicate if the packages of Tomcat are used, for each supported value of the servlet engine property.
     */
    private static final Map<String, Boolean> SERVLET_ENGINES = Map.of(TOMCAT, true, "jetty", false);

    private static final Path PACKAGES = Path.of(System.getProperty("xwiki.test.debian.packages"));

    private static final String PACKAGE_NAME = "xwiki-platform-distribution-debian-%s.deb";

    private static final Pattern TOMCAT_PACKAGE =
        Pattern.compile(Pattern.quote(PACKAGE_NAME).replace("%s", "\\Etomcat(\\d+)-common\\Q"));

    private static final Pattern TAG_VERSION = Pattern.compile("(\\d+)([.-].*)?");

    /**
     * The identifier used in the name of the packages, for each supported value of the database property.
     */
    private static final Map<String, String> DATABASES =
        Map.of("mariadb", "mariadb", "mysql", "mysql", "postgresql", "pgsql");

    /**
     * What should never be found in the log of the service. This does not include all the warnings, since most of them
     * are not specific to the Debian packages.
     */
    private static final Pattern LOG_PROBLEMS =
        Pattern.compile("Read-only file system|Permission denied|cannot create|Does not exist");

    private static final String LOG_ERROR = " ERROR ";

    /**
     * The minimum version of Java supported by XWiki, on which the packages depend.
     */
    private static final String REQUIRED_JAVA_VERSION = System.getProperty("xwiki.test.debian.requiredJavaVersion");

    private ServletEngine servletEngine;

    private String databaseId;

    private String javaVersion;

    private DebianContainer debian;

    @BeforeAll
    void beforeAll() throws Exception
    {
        boolean tomcat = select(SERVLET_ENGINES, "xwiki.test.ui.servletEngine", TOMCAT);
        this.databaseId = select(DATABASES, "xwiki.test.ui.database", "mariadb");
        this.javaVersion = System.getProperty("xwiki.test.ui.javaVersion", REQUIRED_JAVA_VERSION);

        // From the most recent to the oldest.
        List<Integer> tomcatVersions = getPackagedTomcatVersions();
        Matcher tagMatcher = TAG_VERSION.matcher(System.getProperty("xwiki.test.ui.servletEngineTag", ""));
        Integer selectedTomcat = tomcat && tagMatcher.matches() ? Integer.valueOf(tagMatcher.group(1)) : null;
        assumeTrue(selectedTomcat == null || tomcatVersions.contains(selectedTomcat),
            "There is no package for Tomcat " + selectedTomcat);

        // The "latest" tag of Ubuntu is the current LTS.
        String defaultSystem = this.databaseId.equals("mysql") ? "ubuntu:latest" : "debian:stable";
        this.debian = new DebianContainer(System.getProperty("xwiki.test.debian.system", defaultSystem),
            REQUIRED_JAVA_VERSION, this.javaVersion);
        this.debian.start();

        if (!tomcat) {
            this.servletEngine = XJETTY;
        } else if (selectedTomcat != null) {
            this.servletEngine = tomcat(selectedTomcat);
        } else {
            this.servletEngine = tomcat(getMostRecentTomcat(tomcatVersions));
        }
    }

    @AfterAll
    void afterAll()
    {
        if (this.debian != null) {
            this.debian.stop();
        }
    }

    @Test
    @Order(1)
    void install() throws Exception
    {
        String packageId = this.servletEngine.packageId();
        this.debian.installPackages(
            Stream.of("common", this.databaseId + "-common", packageId + "-common", packageId + '-' + this.databaseId)
                .map(name -> PACKAGES.resolve(PACKAGE_NAME.formatted(name))).toList());

        // The default behavior is validated as is whenever it's supposed to work.
        if (!this.javaVersion.equals(REQUIRED_JAVA_VERSION)
            || this.debian.getJavaHome(this.javaVersion).contains("temurin"))
        {
            configureJava();
        }

        // The installation is supposed to start the service.
        waitForXWiki();
        assertEquals("active", getServiceProperty("ActiveState"));
        assertEquals("enabled", getServiceProperty("UnitFileState"));
    }

    @Test
    @Order(2)
    void restart() throws Exception
    {
        List<String> workDirectories = getWorkDirectories();
        assertEquals(1, workDirectories.stream().filter(name -> name.contains("xwiki")).count(),
            "Exactly one directory is expected for XWiki: " + workDirectories);

        this.debian.executeSuccessfully("systemctl stop " + this.servletEngine.service());

        // Make sure the service was stopped cleanly.
        assertEquals("success", getServiceProperty("Result"));

        this.debian.executeSuccessfully("systemctl start " + this.servletEngine.service());
        waitForXWiki();

        // The directories are reused. Note that they might still exist after a clean stop, even with a servlet engine
        // which deletes them: a background job which is still running can write in them until the very end.
        assertEquals(workDirectories, getWorkDirectories());
    }

    @Test
    @Order(3)
    void automaticRestartAfterCrash() throws Exception
    {
        List<String> workDirectories = getWorkDirectories();

        this.debian
            .executeSuccessfully("systemctl kill --kill-whom=main --signal=KILL " + this.servletEngine.service());

        // The service is supposed to be configured to be automatically restarted by systemd.
        waitForXWiki();
        assertEquals("1", getServiceProperty("NRestarts"));

        // What the killed process left behind is reused.
        assertEquals(workDirectories, getWorkDirectories());
    }

    @Test
    @Order(4)
    void upgrade() throws Exception
    {
        // Simulate a new version of the default Hibernate configuration.
        String newLine = "<!-- New version -->";
        this.debian.appendToPackagedFile(PACKAGE_NAME.formatted(this.databaseId + "-common"),
            "/usr/share/xwiki/templates/%s/hibernate.cfg.xml".formatted(this.databaseId), newLine);
        long startCount = getStartCount();

        this.debian.reinstallPackages();
        waitForXWiki();

        // The service is supposed to be restarted only once, when all the packages are ready: XWiki should never be
        // started while its files are being replaced.
        assertEquals(1, getStartCount() - startCount);
        assertEquals("active", getServiceProperty("ActiveState"));

        // The Hibernate configuration was not modified since the installation, so the new version should be used.
        assertEquals(newLine, this.debian.executeSuccessfully("tail -n 1 /etc/xwiki/hibernate.cfg.xml"));
    }

    @Test
    @Order(5)
    void log() throws Exception
    {
        String log = this.debian.getServiceLog(this.servletEngine.service());

        // Keep the complete log, to be able to investigate a failure once the container is gone.
        Files.writeString(Path.of(System.getProperty("xwiki.test.debian.log")), log);

        List<String> problems = new ArrayList<>();
        boolean stopping = false;
        for (String line : log.lines().toList()) {
            // Messages logged by systemd.
            if (line.startsWith("Stopping " + this.servletEngine.service())) {
                stopping = true;
            } else if (isServiceStarted(line)) {
                stopping = false;
            }

            // What is still running when XWiki is stopped (background jobs, writes in the Solr index, etc.) is
            // interrupted, and may log an error depending on the timing.
            if (LOG_PROBLEMS.matcher(line).find() || (!stopping && line.contains(LOG_ERROR))) {
                problems.add(line);
            }
        }

        assertEquals(List.of(), problems);
    }

    @Test
    @Order(6)
    void uninstall() throws Exception
    {
        // XWiki is stopped with XJetty, while Tomcat is not part of the XWiki packages so it's still there.
        String expectedState = this.servletEngine.tomcat() ? "active" : "inactive";
        String packageName = "xwiki-%s-common".formatted(this.servletEngine.packageId());

        this.debian.removePackage(packageName, false);
        assertEquals(expectedState, getServiceProperty("ActiveState"));
        assertEquals("success", getServiceProperty("Result"));

        // Installing the packages again after having removed them is supposed to restore the service.
        this.debian.reinstallPackages();
        waitForXWiki();
        assertEquals("active", getServiceProperty("ActiveState"));
        assertEquals("enabled", getServiceProperty("UnitFileState"));

        this.debian.removePackage(packageName, true);
        assertEquals(expectedState, getServiceProperty("ActiveState"));
        if (this.servletEngine.tomcat()) {
            // Tomcat does not use what was configured by the package anymore.
            assertEquals("no", getServiceProperty("NeedDaemonReload"));
            assertFalse(getServiceProperty("DropInPaths").contains("xwiki"));
        } else {
            // Nothing remains of the service.
            assertEquals("not-found", getServiceProperty("LoadState"));
            assertEquals("", this.debian.executeSuccessfully(
                "find /etc/systemd /var/lib/systemd -name '%s.service*'".formatted(this.servletEngine.service())));
        }
    }

    @Test
    @Order(7)
    void installWithoutSystemd() throws Exception
    {
        this.debian.reinstallPackagesWithoutSystemd();

        // XWiki is supposed to be started by the next boot.
        assertEquals("enabled",
            this.debian.executeSuccessfully("systemctl is-enabled " + this.servletEngine.service()));
        this.debian.executeSuccessfully("systemctl daemon-reload && systemctl restart " + this.servletEngine.service());
        waitForXWiki();
    }

    private static ServletEngine tomcat(int version)
    {
        String name = TOMCAT + version;

        return new ServletEngine(name, name, "/var/lib/%s/work/Catalina/localhost".formatted(name), true);
    }

    private List<Integer> getPackagedTomcatVersions() throws IOException
    {
        try (Stream<Path> files = Files.list(PACKAGES)) {
            return files.map(file -> TOMCAT_PACKAGE.matcher(file.getFileName().toString())).filter(Matcher::matches)
                .map(matcher -> Integer.valueOf(matcher.group(1))).sorted(Comparator.reverseOrder()).toList();
        }
    }

    private int getMostRecentTomcat(List<Integer> versions) throws Exception
    {
        for (int version : versions) {
            if (this.debian.isAvailable(TOMCAT + version)) {
                return version;
            }
        }

        throw new AssertionError("The system does not provide any of these versions of Tomcat: " + versions);
    }

    /**
     * Make sure that the service uses the expected version of Java. By itself, Tomcat does not find the one installed
     * from Adoptium, and uses the default one of the system when there are several: it needs to be configured as
     * recommended in the documentation of XWiki.
     */
    private void configureJava() throws Exception
    {
        String javaHome = this.debian.getJavaHome(this.javaVersion);
        if (this.servletEngine.tomcat()) {
            this.debian.executeSuccessfully("echo JAVA_HOME=%s >> /etc/default/%s"
                .formatted(javaHome, this.servletEngine.service()));
        } else {
            this.debian.executeSuccessfully("update-alternatives --set java %s/bin/java".formatted(javaHome));
        }
        this.debian.executeSuccessfully("systemctl restart " + this.servletEngine.service());
    }

    private <T> T select(Map<String, T> supported, String property, String defaultValue)
    {
        String value = System.getProperty(property, defaultValue).toLowerCase(Locale.ROOT);
        assumeTrue(supported.containsKey(value), "Unsupported value for %s: %s".formatted(property, value));

        return supported.get(value);
    }

    private void waitForXWiki()
    {
        this.debian.waitForHTTP("/xwiki/bin/view/Main/");
    }

    private String getServiceProperty(String property) throws Exception
    {
        return this.debian.getServiceProperty(this.servletEngine.service(), property);
    }

    /**
     * @return the number of times the service was started since it was installed
     */
    private long getStartCount() throws Exception
    {
        return this.debian.getServiceLog(this.servletEngine.service()).lines().filter(this::isServiceStarted).count();
    }

    private boolean isServiceStarted(String logLine)
    {
        return logLine.startsWith("Started " + this.servletEngine.service());
    }

    private List<String> getWorkDirectories() throws Exception
    {
        return this.debian.list(this.servletEngine.workPath());
    }
}
