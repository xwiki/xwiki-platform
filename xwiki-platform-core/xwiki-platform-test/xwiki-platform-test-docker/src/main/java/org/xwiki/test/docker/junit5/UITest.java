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

import java.lang.annotation.Documented;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.test.docker.internal.junit5.MultiUserTestUtilsParameterResolver;
import org.xwiki.test.docker.internal.junit5.ScreenshotComparatorParameterResolver;
import org.xwiki.test.docker.internal.junit5.SubWikiTestUtilsParameterResolver;
import org.xwiki.test.docker.internal.junit5.TestLocalReferenceParameterResolver;
import org.xwiki.test.docker.internal.junit5.TestReferenceParameterResolver;
import org.xwiki.test.docker.internal.junit5.XWikiDockerExtension;
import org.xwiki.test.docker.junit5.blobstore.BlobStore;
import org.xwiki.test.docker.junit5.browser.Browser;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.docker.junit5.solr.SolrMode;
import org.xwiki.test.integration.junit5.ValidateConsoleExtension;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Marks a test as being a functional UI Test.
 * <p>
 * The annotation is inherited, so several test classes can share the same configuration by extending a common
 * (abstract) base class that holds it. This is useful when each of them must also be runnable on its own, using the
 * same XWiki instance setup (e.g. to reuse a running XWiki instance between test classes). A test class that declares
 * its own {@code UITest} doesn't inherit anything from its base class's annotation: the whole configuration is
 * replaced, not merged. This differs from the {@code UITest} annotations of the nested test classes of a top-level test
 * class (e.g. {@code AllIT}), which are merged with the one of the top-level test class. The annotation is inherited
 * since 18.10.0RC1; before that, it has to be declared on each test class.
 *
 * @version $Id$
 * @since 10.6RC1
 */
@Documented
@Inherited
@Retention(RUNTIME)
@Target({ TYPE, METHOD, ANNOTATION_TYPE })
@ExtendWith(ValidateConsoleExtension.class)
@ExtendWith(XWikiDockerExtension.class)
@ExtendWith(TestReferenceParameterResolver.class)
@ExtendWith(TestLocalReferenceParameterResolver.class)
@ExtendWith(MultiUserTestUtilsParameterResolver.class)
@ExtendWith(SubWikiTestUtilsParameterResolver.class)
@ExtendWith(ScreenshotComparatorParameterResolver.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public @interface UITest
{
    /**
     * @return the browser to use, see {@link Browser}
     */
    Browser browser() default Browser.FIREFOX;

    /**
     * @return the database to use, see {@link Database}
     * @since 10.9
     */
    Database database() default Database.HSQLDB;

    /**
     * @return the Servlet Engine to use, see {@link ServletEngine}
     * @since 10.9
     */
    ServletEngine servletEngine() default ServletEngine.JETTY_STANDALONE;

    /**
     * @return true if the test should output verbose console logs or not
     * @since 10.10RC1
     */
    boolean verbose() default false;

    /**
     * @return true if the test should output debug console logs or not
     * @since 10.11RC1
     */
    boolean debug() default false;

    /**
     * @return true if the Maven resolving is done in offline mode (i.e. you need to have the required artifacts in your
     * local repository). False by default to avoid developer problems but should be set to true in the CI to improve
     * performance of functional tests
     * @since 10.10RC1
     */
    boolean offline() default false;

    /**
     * @return the docker image tag to use (if not specified, uses the "latest" tag)
     * @since 10.10RC1
     */
    String servletEngineTag() default "";

    /**
     * @return the major version of Java with which to execute the servlet engine when it runs in a Docker container.
     *         It takes precedence over the version of Java indicated in the servlet engine tag, if any. If not
     *         specified, uses the one of the servlet engine tag or, without any tag, the maximum version supported by
     *         XWiki. It's ignored when the servlet engine does not run in a Docker container
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.3
     * @since 19.0.0RC1
     */
    String javaVersion() default "";

    /**
     * @return the docker image tag to use (if not specified, uses the default from TestContainers)
     * @since 10.10RC1
     */
    String databaseTag() default "";

    /**
     * @return the version of the JDBC driver to use for the selected database (if not specified, uses a default version
     *         depending on the database)
     * @since 10.10RC1
     */
    String jdbcDriverVersion() default "";

    /**
     * @return the docker image tag to use for the browser (if not specified, uses the "latest" tag)
     * @since 16.3.0RC1
     */
    String browserTag() default "";

    /**
     * @return the width, in pixels, of the screen of the browser container, which the browser window is sized to
     *         (0 means the default of {@value TestConfiguration#DEFAULT_SCREEN_WIDTH})
     * @since 18.9.0RC1
     */
    int screenWidth() default 0;

    /**
     * @return the height, in pixels, of the screen of the browser container, which the browser window is sized to.
     *         A taller screen means a taller viewport, and thus fewer tests that have to scroll
     *         (0 means the default of {@value TestConfiguration#DEFAULT_SCREEN_HEIGHT})
     * @since 18.9.0RC1
     */
    int screenHeight() default 0;

    /**
     * @return true if VNC container is started and recording is done and saved on test exit
     * @since 10.10RC1
     */
    boolean vnc() default true;

    /**
     * @return true if WCAG tests should be executed, false otherwise
     */
    boolean wcag() default false;

    /**
     * @return {@code false} if WCAG validation should ignore errors, {@code true} otherwise.
     * @since 16.1.0
     */
    boolean wcagStopOnError() default true;

    /**
     * @return the list of configuration properties to use when generating the XWiki configuration files such as
     *         {@code xwiki.properties} with Velocity (check {@code xwiki.properties.vm} to find the list of supported
     *         properties)
     * @since 10.10RC1
     */
    String[] properties() default {};

    /**
     * @return the properties to overwrite in the generated extensions descriptors
     * @since 11.6RC1
     */
    ExtensionOverride[] extensionOverrides() default {};

    /**
     * @return the optional list of JARs (specified as artifact coordinates {@code groupId:artifactId}) that should be
     *         added to {@code WEB-INF/lib}. For example this is useful for artifacts containing Hibernate mapping files
     *         since those cannot currently be loaded as extensions.
     * @since 10.11RC1
     */
    String[] extraJARs() default {};

    /**
     * @return true if the specified extra JAR versions must be resolved (when they're not specified), by checking the
     *     transitive list of dependencies in the current POM. Note that there are 2 limitations: resolving takes time
     *     and SNAPSHOT versions will be resolved to the latest published SNAPSHOT. This is why it's off by default.
     *     When false the current POM version will be used for the missing extra JAR versions. The main use case for
     *     using true is in contrib extensions where the current POM version usually don't match extra JARs versions and
     *     you may not want to hardcode the version and thus you can let the docker test framework find it for you.
     * @since 12.5RC1
     */
    boolean resolveExtraJARs() default false;

    /**
     * @return the list of ports that should be SSH-forwarded when connecting from a Docker container to the
     *         host (i.e. when using the {@code host.testcontainers.internal} host name). This is in addition to port
     *         {@code 8080} which is always added. For example if you need XWiki to send a mail to a SMTP server
     *         running on port 3025 on the host, you should add port 3025 to the list.
     * @since 10.11RC1
     */
    int[] sshPorts() default {};

    /**
     * The profiles listed in the {@code xwiki.test.ui.profiles} System property (comma-separated) are added to these
     * ones (rather than replacing them), so that a build can activate a profile for all tests (for example
     * {@code clover}) while a test keeps the profiles it needs.
     *
     * @return the list of Maven profiles to activate when resolving dependencies for the current POM.
     * @since 10.11RC1
     */
    String[] profiles() default {};

    /**
     * Note: The version of LibreOffice is read from the current {@code pom.xml}.
     *
     * @return true if LibreOffice must be installed in the Servlet Container.
     * @since 10.11RC1
     * @see org.xwiki.test.docker.internal.junit5.servletengine.ServletContainerExecutor
     */
    boolean office() default false;

    /**
     * @return true to make the test instance equivalent to an XWiki installed from the standard flavor
     *         distribution. When true, two things happen: (1) the generated WAR contains the full set of core
     *         extensions of the standard XWiki distribution WAR (i.e. the {@code WEB-INF/lib} JARs resolved from
     *         {@code xwiki-platform-distribution-war-dependencies}) instead of the minimal set (resolved from
     *         {@code xwiki-platform-minimaldependencies}); and (2) the standard flavor
     *         ({@code xwiki-platform-distribution-flavor-mainwiki}) is installed automatically, so the test does
     *         not need to declare it as a dependency. False by default.
     * @since 18.6.0RC1
     */
    boolean standardFlavor() default false;

    /**
     * @return the list of Servlet Engines on which this test must not be executed. If the Servlet Engine is selected
     *         then the test will be skipped
     * @since 10.11RC1
     */
    ServletEngine[] forbiddenEngines() default {};

    /**
     * @return the list of database docker commands to use and that will override default commands (example of command
     *         {@code character-set-server=utf8mb4}
     * @since 11.2RC1
     */
    String[] databaseCommands() default {};

    /**
     * @return true if the database data should be mapped to a local directory on the host computer so that it can be
     *         saved and reused for another run
     * @since 10.10RC1
     */
    boolean saveDatabaseData() default false;

    /**
     * @return true if the extensions declared in the resources of the module executing the test must be made available
     *     to the XWiki instances as an extension repository, so that the test can ask XWiki to install them (see
     *     {@code src/test/resources/packagefile} and {@code src/test/resources/repository})
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.7.0RC1
     */
    boolean testExtensionRepository() default false;

    /**
     * @return true if the XWiki permanent directory should be preserved after the test is finished and the XWiki
     *         container stopped (doesn't make sense for Servlet containers running outside of Docker). Can be useful
     *         for debugging purposes
     * @since 14.5
     */
    boolean savePermanentDirectoryData() default false;

    /**
     * @return the list of network aliases to use for the servlet engine Docker container; this is useful when you need
     *         to access the same XWiki instance using different domains, e.g. because you need to login with different
     *         XWiki users in the same browser instance (but different tabs). The aliases listed in the
     *         {@code xwiki.test.ui.servletEngineNetworkAliases} System property (comma-separated) are added to these
     *         ones (rather than replacing them). When several XWiki instances are started (see
     *         {@link #xwikiInstances()}), these aliases target only the first one.
     * @since 15.10.12
     * @since 16.4.1
     * @since 16.6.0RC1
     */
    String[] servletEngineNetworkAliases() default {};

    /**
     * Configure the blob store backend to use for the tests. By default the filesystem blob store is used unless
     * clustering is enabled, in which case it's S3 by default.
     * 
     * @return the blob store backend to use, see {@link BlobStore}
     * @since 17.10.0RC1
     */
    BlobStore blobStore() default BlobStore.DEFAULT;

    /**
     * @return the docker image tag to use for the blob store (if not specified, uses the "latest" tag)
     * @since 17.10.0RC1
     */
    String blobStoreTag() default "";

    /**
     * Configure whether a remote Solr instance should be used for the tests, instead of an embedded one. It's disabled
     * by default, unless clustering in enabled, in which case it's always enabled.
     * 
     * @return true if a remote Solr instance should be used for the tests, instead of an embedded one
     * @since 18.3.0RC1
     */
    SolrMode solrMode() default SolrMode.DEFAULT;

    /**
     * @return the docker image tag to use for Solr (if not specified, uses the "latest" tag)
     * @since 18.3.0RC1
     */
    String remoteSolrTag() default "";

    /**
     * @return the instances to run during tests.
     * @since 18.3.0RC1
     */
    XWikiInstances xwikiInstances() default @XWikiInstances;

    /**
     * @return the host/port to set as the default one in the wiki descriptor, and which is thus used to generate
     *         external URLs from background threads, that is when no request is available to get the host/port from.
     *         This is the value used by all the tests of the XWiki instance, unless they override it with
     *         {@link UseWikiDescriptorTarget}.
     * @since 18.8.0RC1
     */
    WikiDescriptorTarget wikiDescriptorTarget() default WikiDescriptorTarget.BROWSER;

    /**
     * Start an XWiki instance that has already been prepared outside of the test framework, instead of building a WAR
     * and provisioning it. This is useful for example to test the upgrade of an existing instance: Maven unpacks an
     * XWiki distribution and the data of an older version in a directory, and the test starts XWiki from there.
     * <p>
     * The directory must hold a Jetty/HSQLDB distribution, i.e. the {@code start_xwiki.sh} and {@code stop_xwiki.sh}
     * scripts, the {@code webapps/xwiki} web application and the {@code data} directory, which is used as is (it's
     * not deleted). No WAR is built, no extension is provisioned, no database, blob store or Solr container is started
     * and no test extension repository is generated. It requires the {@link ServletEngine#JETTY_STANDALONE} servlet
     * engine, the {@link Database#HSQLDB} database and a single XWiki instance. Since no extension is provisioned,
     * the helpers relying on the extension installer of the test framework (e.g. creating sub-wikis with
     * {@link SubWikiTestUtils} or {@link WikisArgumentsProvider}) can't be used.
     * <p>
     * Can be overridden with the {@code xwiki.test.ui.instanceDirectory} System property.
     *
     * @return the path to the directory holding the prepared XWiki instance, or an empty string (the default) to let
     *         the test framework build the instance
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    String instanceDirectory() default "";
}
