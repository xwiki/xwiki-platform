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
package org.xwiki.test.docker.internal.junit5;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.test.docker.junit5.DockerTestException;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.XWikiInstances;
import org.xwiki.test.docker.junit5.blobstore.BlobStore;
import org.xwiki.test.docker.junit5.browser.Browser;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.integration.maven.ArtifactCoordinate;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasEntry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link TestConfiguration}.
 *
 * @version $Id$
 */
class TestConfigurationTest
{
    @UITest
    class EmptyAnnotation
    {
    }

    @UITest(servletEngine = ServletEngine.TOMCAT, verbose = true, databaseTag = "version")
    class SampleAnnotation
    {
    }

    @UITest(verbose = true, databaseTag = "version",
        properties = {
            "key1=value1",
            "xwikiCfgPlugins=value21, value22",
        },
        extraJARs = {
            "groupId1:artifactId1:type1:version1",
            "groupId2:artifactId2:type2:version2",
        }, resolveExtraJARs = true)
    class ToMergeMainAnnotation
    {
    }

    @UITest(
        properties = {
            "xwikiCfgPlugins=value23",
            "key3=value3"
        },
        extraJARs = {
            "groupId3:artifactId3:type3:version3"
        })
    class ToMergeOkAnnotation
    {
    }

    @UITest(
        properties = {
            "key1=othervalue"
        })
    class ToMergeNotOkAnnotation
    {
    }

    @UITest(xwikiInstances = @XWikiInstances(2))
    class ClusterAnnotation
    {
    }

    @UITest(database = Database.MYSQL, xwikiInstances = @XWikiInstances(2))
    class ClusterWithMySQLAnnotation
    {
    }

    @UITest(screenWidth = 1600, screenHeight = 1400)
    class LargeScreenAnnotation
    {
    }

    @UITest(screenHeight = 1200)
    class TallScreenAnnotation
    {
    }

    @UITest(profiles = "legacy", servletEngineNetworkAliases = "alias1")
    class ProfilesAndAliasesAnnotation
    {
    }

    @UITest(profiles = { "legacy", "other" }, servletEngineNetworkAliases = "alias2")
    class OtherProfilesAndAliasesAnnotation
    {
    }

    @UITest(instanceDirectory = "target/prepared")
    class InstanceDirectoryAnnotation
    {
    }

    @UITest(instanceDirectory = "target/other")
    class OtherInstanceDirectoryAnnotation
    {
    }

    @UITest(servletEngine = ServletEngine.TOMCAT, servletEngineTag = "11", javaVersion = "21")
    class JavaVersionAnnotation
    {
    }

    @UITest(javaVersion = "25")
    class OtherJavaVersionAnnotation
    {
    }

    @BeforeEach
    void setUp()
    {
        System.clearProperty("xwiki.test.ui.javaVersion");
        System.clearProperty("xwiki.test.ui.instanceDirectory");
        System.clearProperty("xwiki.test.ui.browser");
        System.clearProperty("xwiki.test.ui.servletEngine");
        System.clearProperty("xwiki.test.ui.verbose");
        System.clearProperty("xwiki.test.ui.databaseTag");
        System.clearProperty("xwiki.test.ui.profiles");
        System.clearProperty("xwiki.test.ui.servletEngineNetworkAliases");
    }

    @AfterEach
    void tearDown()
    {
        // Don't leak the System properties set by the tests to the other tests running in the same JVM.
        setUp();
    }

    @Test
    void getConfigurationWhenDefault()
    {
        UITest uiTest = EmptyAnnotation.class.getAnnotation(UITest.class);
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        assertEquals(ServletEngine.JETTY_STANDALONE, configuration.getServletEngine());
        assertEquals(Browser.FIREFOX, configuration.getBrowser());
        assertEquals(Database.HSQLDB, configuration.getDatabase());
        assertNull(configuration.getServletEngineTag());
        assertNull(configuration.getDatabaseTag());
        assertEquals(TestConfiguration.DEFAULT_SCREEN_WIDTH, configuration.getScreenWidth());
        assertEquals(TestConfiguration.DEFAULT_SCREEN_HEIGHT, configuration.getScreenHeight());
        assertNull(configuration.getInstanceDirectory());
    }

    @Test
    void getJavaVersion()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        assertNull(resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)).getJavaVersion());

        UITest uiTest = JavaVersionAnnotation.class.getAnnotation(UITest.class);
        TestConfiguration configuration = resolver.resolve(uiTest);
        assertEquals("21", configuration.getJavaVersion());
        assertEquals("hsqldb-default-default-tomcat-11-java21-firefox", configuration.getName());
        assertEquals("hsqldb-default-default-tomcat-11-java21-firefox",
            DockerTestUtils.getTestConfigurationName(configuration));

        System.setProperty("xwiki.test.ui.javaVersion", "25");
        assertEquals("25", resolver.resolve(uiTest).getJavaVersion());
    }

    @Test
    void mergeJavaVersion() throws Exception
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        configuration.merge(resolver.resolve(OtherJavaVersionAnnotation.class.getAnnotation(UITest.class)));
        assertEquals("25", configuration.getJavaVersion());

        configuration.setServletEngine(ServletEngine.TOMCAT);
        configuration.setServletEngineTag("11");
        TestConfiguration other = resolver.resolve(JavaVersionAnnotation.class.getAnnotation(UITest.class));
        Throwable exception = assertThrows(DockerTestException.class, () -> configuration.merge(other));
        assertEquals("Cannot merge Java version [21] since it was already specified as [25]", exception.getMessage());
    }

    @Test
    void getInstanceDirectory()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        assertEquals("target/prepared",
            resolver.resolve(InstanceDirectoryAnnotation.class.getAnnotation(UITest.class)).getInstanceDirectory());

        // The System property wins, so that the build can point the tests to the instance it has prepared.
        System.setProperty("xwiki.test.ui.instanceDirectory", "target/fromProperty");
        assertEquals("target/fromProperty",
            resolver.resolve(InstanceDirectoryAnnotation.class.getAnnotation(UITest.class)).getInstanceDirectory());
        assertEquals("target/fromProperty",
            resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)).getInstanceDirectory());
    }

    @Test
    void mergeInstanceDirectory() throws Exception
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        configuration.merge(resolver.resolve(InstanceDirectoryAnnotation.class.getAnnotation(UITest.class)));
        assertEquals("target/prepared", configuration.getInstanceDirectory());

        // A nested test that doesn't specify it, or specifies the same one, keeps it.
        configuration.merge(resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)));
        configuration.merge(resolver.resolve(InstanceDirectoryAnnotation.class.getAnnotation(UITest.class)));
        assertEquals("target/prepared", configuration.getInstanceDirectory());

        // A single XWiki instance cannot be started from two directories.
        TestConfiguration other = resolver.resolve(OtherInstanceDirectoryAnnotation.class.getAnnotation(UITest.class));
        Throwable exception = assertThrows(DockerTestException.class, () -> configuration.merge(other));
        assertEquals("Cannot merge instance directory [target/other] since it was already specified as "
            + "[target/prepared]", exception.getMessage());
    }

    @Test
    void getScreenSizeWhenInAnnotation()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(LargeScreenAnnotation.class.getAnnotation(UITest.class));
        assertEquals(1600, configuration.getScreenWidth());
        assertEquals(1400, configuration.getScreenHeight());
    }

    @Test
    void mergeScreenSize() throws Exception
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(TallScreenAnnotation.class.getAnnotation(UITest.class));
        configuration.merge(resolver.resolve(LargeScreenAnnotation.class.getAnnotation(UITest.class)));

        // The merged tests share a single browser container, so the largest screen asked for wins.
        assertEquals(1600, configuration.getScreenWidth());
        assertEquals(1400, configuration.getScreenHeight());
    }

    @Test
    void mergeScreenSizeWithTheDefault() throws Exception
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(TallScreenAnnotation.class.getAnnotation(UITest.class));
        configuration.merge(resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)));

        // A test that doesn't ask for a screen size doesn't bring the merged one back to the default.
        assertEquals(1200, configuration.getScreenHeight());
    }

    @Test
    void isDatabaseEmbedded()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();

        // HSQLDB is embedded when there's a single XWiki instance...
        assertTrue(resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)).isDatabaseEmbedded());
        // ... and in server mode when several instances need to share it.
        assertFalse(resolver.resolve(ClusterAnnotation.class.getAnnotation(UITest.class)).isDatabaseEmbedded());
        // Other databases always run in their own container.
        assertFalse(resolver.resolve(ClusterWithMySQLAnnotation.class.getAnnotation(UITest.class))
            .isDatabaseEmbedded());
    }

    @Test
    void isSharedFileSystemBlobStore()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();

        // A cluster uses the S3 blob store by default...
        TestConfiguration cluster = resolver.resolve(ClusterAnnotation.class.getAnnotation(UITest.class));
        assertFalse(cluster.isSharedFileSystemBlobStore());
        // ... and its instances share the filesystem blob store when it's asked for.
        cluster.setBlobStore(BlobStore.FILESYSTEM);
        assertTrue(cluster.isSharedFileSystemBlobStore());
        // A single instance has nothing to share.
        TestConfiguration single = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        single.setBlobStore(BlobStore.FILESYSTEM);
        assertFalse(single.isSharedFileSystemBlobStore());
    }

    @Test
    void getOutputDirectoryDependsOnTheBlobStore()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration single = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        TestConfiguration cluster = resolver.resolve(ClusterAnnotation.class.getAnnotation(UITest.class));

        // The WAR generated for the default blob store of a cluster (S3) contains an additional JAR, so it cannot be
        // shared with the tests that use the filesystem blob store.
        assertEquals("hsqldb-default-default-jetty_standalone-default-firefox", single.getName());
        assertEquals("hsqldb-default-default-jetty_standalone-default-firefox-s3", cluster.getName());
        assertNotEquals(single.getOutputDirectory(), cluster.getOutputDirectory());

        // Only the blob store matters, not the number of instances.
        cluster.setBlobStore(BlobStore.FILESYSTEM);
        assertEquals(single.getOutputDirectory(), cluster.getOutputDirectory());
    }

    @Test
    void getConfigurationWhenInAnnotationAndNoSystemProperty()
    {
        UITest uiTest = SampleAnnotation.class.getAnnotation(UITest.class);
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        assertEquals(ServletEngine.TOMCAT, configuration.getServletEngine());
        assertTrue(configuration.isVerbose());
        assertEquals("version", configuration.getDatabaseTag());
    }

    @Test
    void getConfigurationWhenInSystemPropertiesAndNotInAnnotation()
    {
        UITest uiTest = EmptyAnnotation.class.getAnnotation(UITest.class);
        System.setProperty("xwiki.test.ui.servletEngine", "jetty");
        System.setProperty("xwiki.test.ui.verbose", "true");
        System.setProperty("xwiki.test.ui.databaseTag", "version");

        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        assertEquals(ServletEngine.JETTY, configuration.getServletEngine());
        assertTrue(configuration.isVerbose());
        assertEquals("version", configuration.getDatabaseTag());
    }

    @Test
    void getConfigurationWhenInSystemPropertiesAndInAnnotation()
    {
        UITest uiTest = SampleAnnotation.class.getAnnotation(UITest.class);
        System.setProperty("xwiki.test.ui.servletEngine", "jetty");
        System.setProperty("xwiki.test.ui.verbose", "true");
        System.setProperty("xwiki.test.ui.databaseTag", "otherversion");

        // System properties win!
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        assertEquals(ServletEngine.JETTY, configuration.getServletEngine());
        assertTrue(configuration.isVerbose());
        assertEquals("otherversion", configuration.getDatabaseTag());
    }

    @Test
    void getProfilesAndAliasesWhenInSystemPropertiesAndNotInAnnotation()
    {
        System.setProperty("xwiki.test.ui.profiles", "clover, legacy");
        System.setProperty("xwiki.test.ui.servletEngineNetworkAliases", "alias1");

        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        assertEquals(List.of("clover", "legacy"), configuration.getProfiles());
        assertEquals(List.of("alias1"), configuration.getServletEngineNetworkAliases());
    }

    @Test
    void getProfilesAndAliasesWhenInSystemPropertiesAndInAnnotation()
    {
        System.setProperty("xwiki.test.ui.profiles", "clover,legacy");
        System.setProperty("xwiki.test.ui.servletEngineNetworkAliases", "alias2, alias1");

        // Unlike the other options, the System property values are added to the annotation ones instead of replacing
        // them, so that the test keeps the values it needs.
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration =
            resolver.resolve(ProfilesAndAliasesAnnotation.class.getAnnotation(UITest.class));
        assertEquals(List.of("legacy", "clover"), configuration.getProfiles());
        assertEquals(List.of("alias1", "alias2"), configuration.getServletEngineNetworkAliases());
    }

    @Test
    void getProfilesAndAliasesWhenNotInSystemPropertiesNorInAnnotation()
    {
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class));
        assertEquals(List.of(), configuration.getProfiles());
        assertEquals(List.of(), configuration.getServletEngineNetworkAliases());
    }

    @Test
    void mergeProfilesAndAliases() throws Exception
    {
        System.setProperty("xwiki.test.ui.profiles", "clover");

        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration =
            resolver.resolve(ProfilesAndAliasesAnnotation.class.getAnnotation(UITest.class));
        configuration.merge(resolver.resolve(OtherProfilesAndAliasesAnnotation.class.getAnnotation(UITest.class)));
        configuration.merge(resolver.resolve(EmptyAnnotation.class.getAnnotation(UITest.class)));

        // Each nested test brings the System property profile: it's only kept once.
        assertEquals(List.of("legacy", "clover", "other"), configuration.getProfiles());
        assertEquals(List.of("alias1", "alias2"), configuration.getServletEngineNetworkAliases());
    }

    @Test
    void mergeConfigurationWhenOk() throws Exception
    {
        UITest uiTest = ToMergeMainAnnotation.class.getAnnotation(UITest.class);
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        UITest uiTest2 = ToMergeOkAnnotation.class.getAnnotation(UITest.class);
        configuration.merge(resolver.resolve(uiTest2));

        assertTrue(configuration.isVerbose());
        assertEquals("version", configuration.getDatabaseTag());
        assertTrue(configuration.isResolveExtraJARs());
        assertThat(configuration.getProperties(), hasEntry("key1", "value1"));
        assertThat(configuration.getProperties(), hasEntry("xwikiCfgPlugins", "value21,value22,value23"));
        ArtifactCoordinate coordinate1 = new ArtifactCoordinate("groupId1", "artifactId1", "type1", "version1");
        ArtifactCoordinate coordinate2 = new ArtifactCoordinate("groupId2", "artifactId2", "type2", "version2");
        ArtifactCoordinate coordinate3 = new ArtifactCoordinate("groupId3", "artifactId3", "type3", "version3");
        assertThat(configuration.getExtraJARs(), contains(coordinate1, coordinate2, coordinate3));
    }

    @Test
    void mergeConfigurationWhenNotOk()
    {
        UITest uiTest = ToMergeMainAnnotation.class.getAnnotation(UITest.class);
        UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();
        TestConfiguration configuration = resolver.resolve(uiTest);
        UITest uiTest2 = ToMergeNotOkAnnotation.class.getAnnotation(UITest.class);

        Throwable exception = assertThrows(DockerTestException.class, () -> {
            configuration.merge(resolver.resolve(uiTest2));
        });
        assertEquals("Cannot merge property [key1] = [othervalue] since it was already specified with value [value1]",
            exception.getMessage());
    }
}
