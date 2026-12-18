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
package org.xwiki.test.docker.internal.junit5.solr;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.inject.Named;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.input.CloseShieldInputStream;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.reflections.Reflections;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.Network;
import org.testcontainers.solr.SolrContainer;
import org.testcontainers.utility.MountableFile;
import org.xwiki.component.annotation.Component;
import org.xwiki.search.solr.SolrCoreInitializer;
import org.xwiki.search.solr.internal.DefaultSolrConfiguration;
import org.xwiki.search.solr.internal.RemoteSolr;
import org.xwiki.search.solr.internal.search.SearchCoreInitializer;
import org.xwiki.test.docker.internal.junit5.AbstractContainerExecutor;
import org.xwiki.test.docker.junit5.DockerTestException;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.solr.SolrMode;
import org.xwiki.test.integration.maven.MavenResolver;

/**
 * Create and execute the Docker Solr container for the tests.
 *
 * @version $Id$
 * @since 18.7.0RC1
 */
public class SolrContainerExecutor extends AbstractContainerExecutor
{
    /**
     * The network alias to use for the Solr container.
     */
    public static final String NETWORK_ALIAS = "xwikisolr";

    /**
     * The network port to use for the Solr container.
     */
    public static final int NETWORK_PORT = 8983;

    private static final Logger LOGGER = LoggerFactory.getLogger(SolrContainerExecutor.class);

    
    /**
     * @param testConfiguration the configuration to build (Solr mode, debug mode, etc)
     * @param mavenResolver the Maven resolver to use to resolve Solr core artifacts
     * @throws Exception if the container fails to start
     */
    public void start(TestConfiguration testConfiguration, MavenResolver mavenResolver) throws Exception
    {
        SolrMode solrMode = testConfiguration.getSolrMode();
        if (solrMode == null) {
            // Default to embedded
            return;
        }

        switch (solrMode) {
            case EMBEDDED:
                // No container needed for embedded mode
                break;
            case REMOTE:
                startSolrContainer(testConfiguration, mavenResolver);
                break;
            default:
                throw new DockerTestException(String.format("Solr mode [%s] is not supported!", solrMode));
        }
    }

    /**
     * @param testConfiguration the configuration to build (blob store, debug mode, etc)
     */
    public void stop(TestConfiguration testConfiguration)
    {
        stopContainers();
    }

    private void startSolrContainer(TestConfiguration testConfiguration, MavenResolver mavenResolver) throws Exception
    {
        SolrContainer solrContainer;
        String solrTag = testConfiguration.getRemoteSolrTag();
        if (StringUtils.isNotBlank(solrTag)) {
            solrContainer = new SolrContainer(String.format("solr:%s", solrTag));
        } else {
            // No tag specified, use "9"
            // TODO: add support for Solr 10
            solrContainer = new SolrContainer("solr:9");
        }

        String solrCoresPath = testConfiguration.getOutputDirectory() + "/solr/";

        // Resolve the cores artifacts, indexed by artifact id: the search core has its own configuration while all the
        // other cores use the minimal configuration.
        Map<String, File> coreArtifacts = Map.of(
            DefaultSolrConfiguration.CORE_ARTIFACTID_SEARCH,
            getCoreArtifact(DefaultSolrConfiguration.CORE_ARTIFACTID_SEARCH, mavenResolver),
            DefaultSolrConfiguration.CORE_ARTIFACTID_MINIMAL,
            getCoreArtifact(DefaultSolrConfiguration.CORE_ARTIFACTID_MINIMAL, mavenResolver));

        // Get project's Solr major version
        String solrMajorVersion = mavenResolver.getPropertyFromCurrentPOM("solr.major.version");

        // Create the cores
        for (String coreName : findAllCores()) {
            addCoreToContainer(coreName, solrCoresPath, coreArtifacts, solrMajorVersion);
        }

        // Configure the container network
        solrContainer.withNetwork(Network.SHARED).withNetworkAliases(NETWORK_ALIAS);

        // We don't need Zookeeper for our use case since we only manipulate a single Solr instance
        solrContainer.withZookeeper(false);

        // Copy the cores file and make sure Solr has full control over them
        solrContainer.withCopyFileToContainer(MountableFile.forHostPath(solrCoresPath, 0777), "/var/solr/data");

        // XWiki needs the analysis-extras module
        solrContainer.addEnv("SOLR_MODULES", "analysis-extras");

        // Start the container
        start(solrContainer, testConfiguration);

        // Resolve the base URL
        String baseURL;
        if (testConfiguration.getServletEngine().isOutsideDocker()) {
            baseURL = getBaseURL(solrContainer.getHost(), solrContainer.getSolrPort());
        } else {
            baseURL = getBaseURL(NETWORK_ALIAS, NETWORK_PORT);
        }
        testConfiguration.getSolrMode().setBaseURL(baseURL);
    }

    private String getBaseURL(String host, int port)
    {
        return String.format("http://%s:%s/solr", host, port);
    }

    private void addCoreToContainer(String coreName, String solrCoresPath, Map<String, File> coreArtifacts,
        String solrMajorVersion) throws Exception
    {
        String coreDirectoryPath =
            solrCoresPath + RemoteSolr.DEFAULT_CORE_PREFIX + '_' + coreName + '_' + solrMajorVersion;
        File coreDirectory = new File(coreDirectoryPath);
        if (!coreDirectory.exists()) {
            coreDirectory.mkdirs();
        }

        File coreConfigurationFile = coreArtifacts.get(getCoreArtifactId(coreName));
        try (InputStream coreContent = new FileInputStream(coreConfigurationFile)) {
            LOGGER.info("    Unzipping configuration [{}] to [{}]", coreConfigurationFile.getAbsolutePath(),
                coreDirectoryPath);

            copyCoreConfiguration(coreContent, coreDirectory.toPath());
        }
    }

    private void copyCoreConfiguration(InputStream stream, Path corePath) throws IOException
    {
        try (ZipInputStream zstream = new ZipInputStream(stream)) {
            for (ZipEntry entry = zstream.getNextEntry(); entry != null; entry = zstream.getNextEntry()) {
                Path targetPath = corePath.resolve(entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else {
                    FileUtils.copyInputStreamToFile(CloseShieldInputStream.wrap(zstream), targetPath.toFile());
                }
            }
        }
    }

    private File getCoreArtifact(String artifactId, MavenResolver mavenResolver) throws Exception
    {
        return mavenResolver.getArtifactResolver().resolveArtifact(new DefaultArtifact("org.xwiki.platform",
            artifactId, "zip", mavenResolver.getPlatformVersion())).getArtifact().getFile();
    }

    private String getCoreArtifactId(String coreName)
    {
        return SearchCoreInitializer.CORE_NAME.equals(coreName) ? DefaultSolrConfiguration.CORE_ARTIFACTID_SEARCH
            : DefaultSolrConfiguration.CORE_ARTIFACTID_MINIMAL;
    }

    private Set<String> findAllCores()
    {
        Set<String> namedValues = new HashSet<>();
        Reflections reflections = new Reflections("org.xwiki");

        Set<Class<? extends SolrCoreInitializer>> implementations =
            reflections.getSubTypesOf(SolrCoreInitializer.class);

        for (Class<? extends SolrCoreInitializer> implClass : implementations) {
            addComponentRoleHint(implClass, namedValues);
        }

        LOGGER.info("    Found the following Solr core initializers: {}", namedValues);

        return namedValues;
    }

    private void addComponentRoleHint(Class<?> componentClass, Set<String> hints)
    {
        Named namedAnnotation = componentClass.getAnnotation(Named.class);
        if (namedAnnotation != null) {
            hints.add(namedAnnotation.value());
        }

        javax.inject.Named javaxAnnotation = componentClass.getAnnotation(javax.inject.Named.class);
        if (javaxAnnotation != null) {
            hints.add(javaxAnnotation.value());
        }

        Component componentAnnotation = componentClass.getAnnotation(Component.class);
        if (componentAnnotation != null) {
            hints.addAll(List.of(componentAnnotation.hints()));
        }
    }
}
