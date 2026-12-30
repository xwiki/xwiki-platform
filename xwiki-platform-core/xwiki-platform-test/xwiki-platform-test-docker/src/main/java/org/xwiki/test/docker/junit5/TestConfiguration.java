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

import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.test.docker.internal.junit5.configuration.PropertiesMerger;
import org.xwiki.test.docker.junit5.blobstore.BlobStore;
import org.xwiki.test.docker.junit5.browser.Browser;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.docker.junit5.solr.SolrMode;
import org.xwiki.test.integration.maven.ArtifactCoordinate;
import org.xwiki.tool.extension.ExtensionOverride;

/**
 * Configuration options for the test.
 *
 * @version $Id$
 * @since 10.9
 */
public class TestConfiguration
{
    /**
     * The width, in pixels, of the screen of the browser container when the test doesn't specify one. It is one of
     * the resolutions most used by our users.
     */
    public static final int DEFAULT_SCREEN_WIDTH = 1280;

    /**
     * The height, in pixels, of the screen of the browser container when the test doesn't specify one.
     */
    public static final int DEFAULT_SCREEN_HEIGHT = 960;

    private static final String DEFAULT = "default";

    private Browser browser;

    private Database database;

    private ServletEngine servletEngine;

    private boolean verbose;

    private boolean debug;

    private boolean offline;

    private String servletEngineTag;

    private String javaVersion;

    private String databaseTag;

    private String browserTag;

    private String jdbcDriverVersion;

    private int screenWidth;

    private int screenHeight;

    private boolean vnc;

    private boolean wcag;

    private boolean wcagStopOnError;

    private Properties properties;

    private List<ExtensionOverride> extensionOverrides;

    private Set<ArtifactCoordinate> extraJARs;

    private boolean resolveExtraJARs;

    private List<Integer> sshPorts;

    private List<String> profiles;

    private boolean office;

    private boolean standardFlavor;

    private List<ServletEngine> forbiddenServletEngines;

    private Properties databaseCommands;

    private PropertiesMerger propertiesMerger = new PropertiesMerger();

    private boolean saveDatabaseData;

    private boolean testExtensionRepository;

    private boolean savePermanentDirectoryData;

    private List<String> servletEngineNetworkAliases;

    private BlobStore blobStore;

    private String blobStoreTag;

    private SolrMode solrMode;

    private String remoteSolrTag;

    private XWikiInstances xwikiInstances;

    private WikiDescriptorTarget wikiDescriptorTarget;

    private String instanceDirectory;

    /**
     * @param testConfiguration the configuration to merge with the current one
     * @throws DockerTestException when a merge error occurs
     */
    // This is a flat sequence of one merge call per configuration option; splitting it would only hurt readability.
    @SuppressWarnings("ExecutableStatementCount")
    public void merge(TestConfiguration testConfiguration) throws DockerTestException
    {
        mergeBrowser(testConfiguration.getBrowser());
        mergeDatabase(testConfiguration.getDatabase());
        mergeServletEngine(testConfiguration.getServletEngine());
        mergeVerbose(testConfiguration.isVerbose());
        mergeDebug(testConfiguration.isDebug());
        mergeOffline(testConfiguration.isOffline());
        mergeDatabaseTag(testConfiguration.getDatabaseTag());
        mergeServletEngineTag(testConfiguration.getServletEngineTag());
        mergeJavaVersion(testConfiguration.getJavaVersion());
        mergeJDBCDriverVersion(testConfiguration.getJDBCDriverVersion());
        mergeBrowserTag(testConfiguration.getBrowserTag());
        mergeScreenWidth(testConfiguration.screenWidth);
        mergeScreenHeight(testConfiguration.screenHeight);
        mergeVNC(testConfiguration.vnc());
        mergeWCAG(testConfiguration.isWCAG());
        mergeWCAGStopOnError(testConfiguration.shouldWCAGStopOnError());
        mergeProperties(testConfiguration.getProperties());
        mergeExtraJARs(testConfiguration.getExtraJARs());
        mergeResolveExtraJARs(testConfiguration.isResolveExtraJARs());
        mergeExtensionOverrides(testConfiguration.getExtensionOverrides());
        mergeSSHPorts(testConfiguration.getSSHPorts());
        mergeProfiles(testConfiguration.getProfiles());
        mergeOffice(testConfiguration.isOffice());
        mergeStandardFlavor(testConfiguration.isStandardFlavor());
        mergeForbiddenServletEngines(testConfiguration.getForbiddenServletEngines());
        mergeDatabaseCommands(testConfiguration.getDatabaseCommands());
        mergeSaveDatabaseData(testConfiguration.isDatabaseDataSaved());
        mergeTestExtensionRepository(testConfiguration.isTestExtensionRepository());
        mergeSavePermanentDirectoryData(testConfiguration.isPermanentDirectoryDataSaved());
        mergeServletEngineNetworkAliases(testConfiguration.getServletEngineNetworkAliases());
        mergeBlobStore(testConfiguration.blobStore);
        mergeBlobStoreTag(testConfiguration.getBlobStoreTag());
        mergeSolrMode(testConfiguration.solrMode);
        mergeRemoteSolrTag(testConfiguration.getRemoteSolrTag());
        mergeXWikiInstances(testConfiguration.getXWikiInstances());
        mergeWikiDescriptorTarget(testConfiguration.wikiDescriptorTarget);
        mergeInstanceDirectory(testConfiguration.getInstanceDirectory());
    }

    private void mergeBrowser(Browser browser) throws DockerTestException
    {
        if (getBrowser() != null) {
            if (browser != null && !getBrowser().equals(browser)) {
                throw new DockerTestException(
                    String.format("Cannot merge browser [%s] since it was already specified as [%s]", browser,
                        getBrowser()));
            } else {
                this.browser = getBrowser();
            }
        } else {
            this.browser = browser;
        }
    }

    private void mergeDatabase(Database database) throws DockerTestException
    {
        if (getDatabase() != null) {
            if (database != null && !getDatabase().equals(database)) {
                throw new DockerTestException(
                    String.format("Cannot merge database [%s] since it was already specified as [%s]", database,
                        getDatabase()));
            } else {
                this.database = getDatabase();
            }
        } else {
            this.database = database;
        }
    }

    private void mergeServletEngine(ServletEngine servletEngine) throws DockerTestException
    {
        if (getServletEngine() != null) {
            if (servletEngine != null && !getServletEngine().equals(servletEngine)) {
                throw new DockerTestException(
                     String.format("Cannot merge Servlet engine [%s] since it was already specified as [%s]",
                     servletEngine, getServletEngine()));
            } else {
                this.servletEngine = getServletEngine();
            }
        } else {
            this.servletEngine = servletEngine;
        }
    }

    private void mergeVerbose(boolean verbose)
    {
        if (!isVerbose() && verbose) {
            this.verbose = true;
        }
    }

    private void mergeDebug(boolean debug)
    {
        if (!isDebug() && debug) {
            this.debug = true;
        }
    }

    private void mergeOffline(boolean offline)
    {
        if (!isOffline() && offline) {
            this.offline = true;
        }
    }

    private void mergeDatabaseTag(String databaseTag) throws DockerTestException
    {
        if (getDatabaseTag() != null) {
            if (databaseTag != null && !getDatabaseTag().equals(databaseTag)) {
                throw new DockerTestException(
                    String.format("Cannot merge database tag [%s] since it was already specified as [%s]",
                        databaseTag, getDatabaseTag()));
            }
        } else {
            this.databaseTag = databaseTag;
        }
    }

    private void mergeServletEngineTag(String servletEngineTag) throws DockerTestException
    {
        if (getServletEngineTag() != null) {
            if (servletEngineTag != null && !getServletEngineTag().equals(servletEngineTag)) {
                throw new DockerTestException(
                    String.format("Cannot merge Servlet engine tag [%s] since it was already specified as [%s]",
                        servletEngineTag, getServletEngineTag()));
            }
        } else {
            this.servletEngineTag = servletEngineTag;
        }
    }

    private void mergeJavaVersion(String javaVersion) throws DockerTestException
    {
        if (getJavaVersion() != null) {
            if (javaVersion != null && !getJavaVersion().equals(javaVersion)) {
                throw new DockerTestException(
                    String.format("Cannot merge Java version [%s] since it was already specified as [%s]", javaVersion,
                        getJavaVersion()));
            }
        } else {
            this.javaVersion = javaVersion;
        }
    }

    private void mergeBrowserTag(String browserTag) throws DockerTestException
    {
        if (getBrowserTag() != null) {
            if (browserTag != null && !getBrowserTag().equals(browserTag)) {
                throw new DockerTestException(
                    String.format("Cannot merge Browser tag [%s] since it was already specified as [%s]",
                        browserTag, getBrowserTag()));
            }
        } else {
            this.browserTag = browserTag;
        }
    }

    private void mergeJDBCDriverVersion(String jdbcDriverVersion) throws DockerTestException
    {
        if (getJDBCDriverVersion() != null) {
            if (jdbcDriverVersion != null && !getJDBCDriverVersion().equals(jdbcDriverVersion)) {
                throw new DockerTestException(
                    String.format("Cannot merge JDBC driver version [%s] since it was already specified as [%s]",
                        jdbcDriverVersion, getJDBCDriverVersion()));
            }
        } else {
            this.jdbcDriverVersion = jdbcDriverVersion;
        }
    }

    private void mergeVNC(boolean vnc)
    {
        if (!vnc() && vnc) {
            this.vnc = true;
        }
    }

    /**
     * @since 15.2RC1
     */
    private void mergeWCAG(boolean wcag)
    {
        this.wcag = isWCAG() || wcag;
    }

    private void mergeWCAGStopOnError(boolean wcagStopOnError)
    {
        this.wcagStopOnError = shouldWCAGStopOnError() || wcagStopOnError;
    }

    private void mergeOffice(boolean office)
    {
        if (!isOffice() && office) {
            this.office = true;
        }
    }

    private void mergeStandardFlavor(boolean standardFlavor)
    {
        if (!isStandardFlavor() && standardFlavor) {
            this.standardFlavor = true;
        }
    }

    private void mergeProperties(Properties properties) throws DockerTestException
    {
        this.properties = this.propertiesMerger.merge(getProperties(), properties, false);
    }

    private void mergeDatabaseCommands(Properties databaseCommands) throws DockerTestException
    {
        this.databaseCommands = this.propertiesMerger.merge(getDatabaseCommands(), databaseCommands, false);
    }

    private void mergeExtraJARs(Collection<ArtifactCoordinate> extraJARs)
    {
        Set<ArtifactCoordinate> mergedExtraJARs = getExtraJARs();
        if (extraJARs != null) {
            mergedExtraJARs.addAll(extraJARs);
        }
        this.extraJARs = mergedExtraJARs;
    }

    private void mergeResolveExtraJARs(boolean resolveExtraJARs)
    {
        if (!isResolveExtraJARs() && resolveExtraJARs) {
            this.resolveExtraJARs = true;
        }
    }

    private void mergeExtensionOverrides(List<ExtensionOverride> extensionOverrides)
    {
        List<ExtensionOverride> mergedExtensionOverrides = getExtensionOverrides();
        if (extensionOverrides != null) {
            mergedExtensionOverrides.addAll(extensionOverrides);
        }
        this.extensionOverrides = mergedExtensionOverrides;
    }

    private void mergeSSHPorts(List<Integer> sshPorts)
    {
        List<Integer> mergedSSHPorts = getSSHPorts();
        if (sshPorts != null) {
            mergedSSHPorts.addAll(sshPorts);
        }
        this.sshPorts = mergedSSHPorts;
    }

    private void mergeProfiles(List<String> profiles)
    {
        this.profiles = mergeWithoutDuplicates(getProfiles(), profiles);
    }

    private List<String> mergeWithoutDuplicates(List<String> mergedValues, List<String> values)
    {
        if (values != null) {
            values.stream().filter(value -> !mergedValues.contains(value)).forEach(mergedValues::add);
        }
        return mergedValues;
    }

    private void mergeForbiddenServletEngines(List<ServletEngine> forbiddenServletEngines)
    {
        List<ServletEngine> mergedForbiddenServletEngines = getForbiddenServletEngines();
        if (forbiddenServletEngines != null) {
            mergedForbiddenServletEngines.addAll(forbiddenServletEngines);
        }
        this.forbiddenServletEngines = mergedForbiddenServletEngines;
    }

    private void mergeSaveDatabaseData(boolean saveDatabaseData)
    {
        if (!isDatabaseDataSaved() && saveDatabaseData) {
            this.saveDatabaseData = true;
        }
    }

    private void mergeTestExtensionRepository(boolean testExtensionRepository)
    {
        if (!isTestExtensionRepository() && testExtensionRepository) {
            this.testExtensionRepository = true;
        }
    }

    private void mergeSavePermanentDirectoryData(boolean savePermanentDirectoryData)
    {
        if (!isPermanentDirectoryDataSaved() && savePermanentDirectoryData) {
            this.savePermanentDirectoryData = true;
        }
    }

    private void mergeServletEngineNetworkAliases(List<String> aliases)
    {
        this.servletEngineNetworkAliases = mergeWithoutDuplicates(getServletEngineNetworkAliases(), aliases);
    }

    private void mergeBlobStore(BlobStore blobStore) throws DockerTestException
    {
        if (this.blobStore != null && this.blobStore != BlobStore.DEFAULT) {
            if (blobStore != null && blobStore != BlobStore.DEFAULT && this.blobStore != blobStore) {
                throw new DockerTestException(String.format(
                    "Cannot merge blob store [%s] since it was already specified as [%s]", blobStore, getBlobStore()));
            }
        } else {
            this.blobStore = blobStore;
        }
    }

    private void mergeBlobStoreTag(String blobStoreTag) throws DockerTestException
    {
        if (getBlobStoreTag() != null) {
            if (blobStoreTag != null && !getBlobStoreTag().equals(blobStoreTag)) {
                throw new DockerTestException(
                    String.format("Cannot merge blob store tag [%s] since it was already specified as [%s]",
                        blobStoreTag, getBlobStoreTag()));
            }
        } else {
            this.blobStoreTag = blobStoreTag;
        }
    }

    private void mergeSolrMode(SolrMode solrMode) throws DockerTestException
    {
        if (this.solrMode != null && this.solrMode != SolrMode.DEFAULT) {
            if (solrMode != null && solrMode != SolrMode.DEFAULT && this.solrMode != solrMode) {
                throw new DockerTestException(String.format(
                    "Cannot merge solr mode [%s] since it was already specified as [%s]", solrMode, getBlobStore()));
            }
        } else {
            this.solrMode = solrMode;
        }
    }

    private void mergeRemoteSolrTag(String remoteSolrTag) throws DockerTestException
    {
        if (getRemoteSolrTag() != null) {
            if (remoteSolrTag != null && !getRemoteSolrTag().equals(remoteSolrTag)) {
                throw new DockerTestException(
                    String.format("Cannot merge remote solr tag [%s] since it was already specified as [%s]",
                        remoteSolrTag, getRemoteSolrTag()));
            }
        } else {
            this.remoteSolrTag = remoteSolrTag;
        }
    }

    private void mergeInstanceDirectory(String instanceDirectory) throws DockerTestException
    {
        if (getInstanceDirectory() != null) {
            if (instanceDirectory != null && !getInstanceDirectory().equals(instanceDirectory)) {
                throw new DockerTestException(
                    String.format("Cannot merge instance directory [%s] since it was already specified as [%s]",
                        instanceDirectory, getInstanceDirectory()));
            }
        } else {
            this.instanceDirectory = instanceDirectory;
        }
    }

    private void mergeWikiDescriptorTarget(WikiDescriptorTarget wikiDescriptorTarget) throws DockerTestException
    {
        if (this.wikiDescriptorTarget != null) {
            if (wikiDescriptorTarget != null && this.wikiDescriptorTarget != wikiDescriptorTarget) {
                throw new DockerTestException(
                    String.format("Cannot merge wiki descriptor target [%s] since it was already specified as [%s]",
                        wikiDescriptorTarget, this.wikiDescriptorTarget));
            }
        } else {
            this.wikiDescriptorTarget = wikiDescriptorTarget;
        }
    }

    private void mergeScreenWidth(int screenWidth)
    {
        // The tests merged together share a single browser container, so keep the largest screen asked for.
        this.screenWidth = Math.max(this.screenWidth, screenWidth);
    }

    private void mergeScreenHeight(int screenHeight)
    {
        this.screenHeight = Math.max(this.screenHeight, screenHeight);
    }

    private void mergeXWikiInstances(XWikiInstances xwikiInstances)
    {
        // Select the configuration with the biggest number of instances.
        if (getXWikiInstances() == null
            || (xwikiInstances != null && xwikiInstances.value() > getXWikiInstances().value())) {
            setXWikiInstances(xwikiInstances);
        }
    }

    /**
     * @return the width, in pixels, of the screen of the browser container
     * @since 18.9.0RC1
     */
    public int getScreenWidth()
    {
        return this.screenWidth > 0 ? this.screenWidth : DEFAULT_SCREEN_WIDTH;
    }

    /**
     * @param screenWidth see {@link #getScreenWidth()}
     * @since 18.9.0RC1
     */
    public void setScreenWidth(int screenWidth)
    {
        this.screenWidth = screenWidth;
    }

    /**
     * @return the height, in pixels, of the screen of the browser container
     * @since 18.9.0RC1
     */
    public int getScreenHeight()
    {
        return this.screenHeight > 0 ? this.screenHeight : DEFAULT_SCREEN_HEIGHT;
    }

    /**
     * @param screenHeight see {@link #getScreenHeight()}
     * @since 18.9.0RC1
     */
    public void setScreenHeight(int screenHeight)
    {
        this.screenHeight = screenHeight;
    }

    /**
     * @return the browser to use
     */
    public Browser getBrowser()
    {
        return this.browser;
    }

    /**
     * @param browser see {@link #getBrowser()}
     */
    public void setBrowser(Browser browser)
    {
        this.browser = browser;
    }

    /**
     * @return the database to use
     */
    public Database getDatabase()
    {
        return this.database;
    }

    /**
     * @param database see {@link #getDatabase()}
     */
    public void setDatabase(Database database)
    {
        this.database = database;
    }
    /**
     * @return the Servlet engine to use
     */
    public ServletEngine getServletEngine()
    {
        return this.servletEngine;
    }

    /**
     * @param servletEngine see {@link #getServletEngine()}
     */
    public void setServletEngine(ServletEngine servletEngine)
    {
        this.servletEngine = servletEngine;
    }

    /**
     * @return true if the test should output verbose console logs or not
     */
    public boolean isVerbose()
    {
        return this.verbose;
    }

    /**
     * @param verbose see {@link #isVerbose()}
     */
    public void setVerbose(boolean verbose)
    {
        this.verbose = verbose;
    }

    /**
     * @return true if the test should output debug console logs or not
     * @since 10.11RC1
     */
    public boolean isDebug()
    {
        return this.debug;
    }

    /**
     * @param debug see {@link #isDebug()}
     */
    public void setDebug(boolean debug)
    {
        this.debug = debug;
    }

    /**
     * @return true if the Maven resolving is done in offline mode (i.e. you need to have the required artifacts in your
     * local repository). False by default to avoid developer problems but should be set to true in the CI to improve
     * performance of functional tests
     * @since 10.10RC1
     */
    public boolean isOffline()
    {
        return this.offline;
    }

    /**
     * @param offline see {@link #isOffline()}
     */
    public void setOffline(boolean offline)
    {
        this.offline = offline;
    }

    /**
     * @return the docker image tag to use (if not specified, uses the default from TestContainers)
     * @since 10.10RC1
     */
    public String getDatabaseTag()
    {
        return this.databaseTag;
    }

    /**
     * @param databaseTag see {@link #getDatabaseTag()}
     */
    public void setDatabaseTag(String databaseTag)
    {
        this.databaseTag = databaseTag;
    }

    /**
     * @return the docker image tag to use (if not specified, uses the "latest" tag)
     * @since 10.10RC1
     */
    public String getServletEngineTag()
    {
        return this.servletEngineTag;
    }

    /**
     * @param servletEngineTag see {@link #getServletEngineTag()}
     */
    public void setServletEngineTag(String servletEngineTag)
    {
        this.servletEngineTag = servletEngineTag;
    }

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
    public String getJavaVersion()
    {
        return this.javaVersion;
    }

    /**
     * @param javaVersion see {@link #getJavaVersion()}
     * @since 17.10.17
     * @since 18.4.11
     * @since 18.10.3
     * @since 19.0.0RC1
     */
    public void setJavaVersion(String javaVersion)
    {
        this.javaVersion = javaVersion;
    }

    /**
     * @return the docker image tag to use for the browser container (if not specified, uses the "latest" tag)
     * @since 16.3.0RC1
     */
    public String getBrowserTag()
    {
        return browserTag;
    }

    /**
     * @param browserTag see {@link #getBrowserTag()}
     */
    public void setBrowserTag(String browserTag)
    {
        this.browserTag = browserTag;
    }

    /**
     * @return the version of the JDBC driver to use for the selected database (if not specified, uses a default version
     * depending on the database)
     * @since 10.10RC1
     */
    public String getJDBCDriverVersion()
    {
        return this.jdbcDriverVersion;
    }

    /**
     * @param jdbcDriverVersion see {@link #getJDBCDriverVersion()}
     */
    public void setJDBCDriverVersion(String jdbcDriverVersion)
    {
        this.jdbcDriverVersion = jdbcDriverVersion;
    }

    /**
     * @return true if VNC container is started and recording is done and saved on test exit
     * @since 10.10RC1
     */
    public boolean vnc()
    {
        return this.vnc;
    }

    /**
     * @param vnc see {@link #vnc()}
     */
    public void setVNC(boolean vnc)
    {
        this.vnc = vnc;
    }

    /**
     * @return true if WCAG rules should be checked.
     * @since 15.2RC1
     */
    public boolean isWCAG()
    {
        return this.wcag;
    }

    /**
     * @param wcag see {@link #isWCAG()}
     * @since 15.2RC1
     */
    public void setWCAG(boolean wcag)
    {
        this.wcag = wcag;
    }

    /**
     * @return {@code false} if WCAG validation should ignore errors, {@code true} otherwise.
     * @since 16.1.0
     */
    public boolean shouldWCAGStopOnError()
    {
        return this.wcagStopOnError;
    }

    /**
     * @param wcagStopOnError {@code false} if WCAG validation should ignore errors, {@code true} otherwise.
     * @since 16.1.0
     */
    public void setWCAGStopOnError(boolean wcagStopOnError)
    {
        this.wcagStopOnError = wcagStopOnError;
    }

    /**
     * @return the list of configuration properties to use when generating the XWiki configuration files such as as
     * {@code xwiki.properties} (check {@code xwiki.properties.vm} to find the list of supported properties)
     * @since 10.10RC1
     */
    public Properties getProperties()
    {
        return this.properties;
    }

    /**
     * @param properties see {@link #getProperties()}
     */
    public void setProperties(Properties properties)
    {
        this.properties = properties;
    }

    /**
     * @return the list of database docker commands to use and that will override default commands (example of command
     * {@code character-set-server=utf8mb4}
     * @since 11.2RC1
     */
    public Properties getDatabaseCommands()
    {
        return this.databaseCommands;
    }

    /**
     * @param databaseCommands see {@link #getDatabaseCommands()}
     */
    public void setDatabaseCommands(Properties databaseCommands)
    {
        this.databaseCommands = databaseCommands;
    }

    /**
     * @return the list of extra JARs to add to the {@code WEB-INF/lib} directory
     * @since 10.11RC1
     */
    public Set<ArtifactCoordinate> getExtraJARs()
    {
        return this.extraJARs;
    }

    /**
     * @param extraJARs see {@link #getExtraJARs()}
     */
    public void setExtraJARs(Set<ArtifactCoordinate> extraJARs)
    {
        this.extraJARs = extraJARs;
    }

    /**
     * @return true if extra JARs version should be resolved when missing, see {@link UITest#resolveExtraJARs()}
     * @since 12.5RC1
     */
    public boolean isResolveExtraJARs()
    {
        return this.resolveExtraJARs;
    }

    /**
     * @param resolveExtraJARs see {@link #isResolveExtraJARs()}
     */
    public void setResolveExtraJARs(boolean resolveExtraJARs)
    {
        this.resolveExtraJARs = resolveExtraJARs;
    }

    /**
     * @return the overrides of the extensions descriptors
     * @since 11.6RC1
     */
    public List<ExtensionOverride> getExtensionOverrides()
    {
        return this.extensionOverrides;
    }

    /**
     * @param extensionOverrides see {@link #getExtensionOverrides()}
     */
    public void setExtensionOverrides(List<ExtensionOverride> extensionOverrides)
    {
        this.extensionOverrides = extensionOverrides;
    }

    /**
     * @return the list of ports that should be SSH-forwarded when connecting from a Docker container to the host (i.e.
     * when using the {@code host.testcontainers.internal} host name). This is in addition to port {@code 8080} which is
     * always added. For example if you need XWiki to send a mail to a SMTP server running on port 3025 on the host, you
     * should add port 3025 to the list.
     * @since 10.11RC1
     */
    public List<Integer> getSSHPorts()
    {
        return this.sshPorts;
    }

    /**
     * @param sshPorts see {@link #getSSHPorts()}
     */
    public void setSSHPorts(List<Integer> sshPorts)
    {
        this.sshPorts = sshPorts;
    }

    /**
     * @return the list of Maven profiles to activate when resolving dependencies for the current POM.
     * @since 10.11RC1
     */
    public List<String> getProfiles()
    {
        return this.profiles;
    }

    /**
     * @param profiles see {@link #getProfiles()}
     */
    public void setProfiles(List<String> profiles)
    {
        this.profiles = profiles;
    }

    /**
     * @return the String representation of the configuration (used for example as a directory name where to save the
     * generated XWiki configuration - XWiki WAR file, etc)
     * @since 10.10RC1
     */
    public String getName()
    {
        // Note: the standardFlavor mode and the blob store are part of the name because the content of the WAR depends
        // on them (the S3 blob store is an additional JAR). The variants thus get distinct output directories (and
        // distinct build.marker files). Otherwise switching between them for the same db/servlet/browser combination
        // would reuse a stale WAR.
        return String.format("%s-%s-%s-%s-%s%s-%s%s%s",
            getDatabase().name().toLowerCase(),
            StringUtils.isEmpty(getDatabaseTag()) ? DEFAULT : getDatabaseTag(),
            StringUtils.isEmpty(getJDBCDriverVersion()) ? DEFAULT : getDatabaseTag(),
            getServletEngine().name().toLowerCase(),
            StringUtils.isEmpty(getServletEngineTag()) ? DEFAULT : getServletEngineTag(),
            StringUtils.isEmpty(getJavaVersion()) ? "" : "-java" + getJavaVersion(),
            getBrowser().name().toLowerCase(),
            isStandardFlavor() ? "-standardflavor" : "",
            getBlobStore() == BlobStore.S3 ? "-s3" : "");
    }

    /**
     * @return the output directory where to output files required for running the tests. It's a sub-directory of the
     *         Maven build directory, which name is based on the defined configuration so that we can run different
     *         configurations one after another without them overriding each other.
     */
    public String getOutputDirectory()
    {
        return getMavenBuildDirectory() + "/" + getName();
    }

    /**
     * @return the output directory where Maven produce files. Assume ./target if the system property
     *         {@code maven.build.dir} is not set.
     * @since 18.3.0RC1
     */
    public String getMavenBuildDirectory()
    {
        String mavenBuildDir = System.getProperty("maven.build.dir");

        if (mavenBuildDir == null) {
            return "./target";
        } else {
            return mavenBuildDir;
        }
    }

    /**
     * @return true if an office container must be provided to run the tests.
     * @since 10.11RC1
     */
    public boolean isOffice()
    {
        return this.office;
    }

    /**
     * @param office see {@link #isOffice()}
     */
    public void setOffice(boolean office)
    {
        this.office = office;
    }

    /**
     * @return true to make the test instance equivalent to an XWiki installed from the standard flavor
     *         distribution: the WAR's {@code WEB-INF/lib} is built from the standard distribution WAR
     *         dependencies (instead of the minimal set) and the standard flavor
     *         ({@code xwiki-platform-distribution-flavor-mainwiki}) is installed automatically. See
     *         {@link org.xwiki.test.docker.junit5.UITest#standardFlavor()}.
     * @since 18.6.0RC1
     */
    public boolean isStandardFlavor()
    {
        return this.standardFlavor;
    }

    /**
     * @param standardFlavor see {@link #isStandardFlavor()}
     * @since 18.6.0RC1
     */
    public void setStandardFlavor(boolean standardFlavor)
    {
        this.standardFlavor = standardFlavor;
    }

    /**
     * @return the artifactId (in the {@code org.xwiki.platform} groupId) of the {@code pom} artifact whose
     *         dependencies define the JARs to put in the WAR's {@code WEB-INF/lib}: the full standard distribution
     *         dependencies when {@link #isStandardFlavor()} is true (the {@code legacy} variant when the
     *         {@code legacy} profile is active), or the minimal set otherwise. Used by both the WAR builder and the
     *         extension installer so that they agree on what is bundled versus provisioned.
     * @since 18.6.0RC1
     */
    public String getWARDependenciesRootArtifactId()
    {
        if (!isStandardFlavor()) {
            return "xwiki-platform-minimaldependencies";
        }
        return getProfiles().contains("legacy")
            ? "xwiki-platform-distribution-war-legacydependencies"
            : "xwiki-platform-distribution-war-dependencies";
    }

    /**
     * @return the list of Servlet Engines on which this test must not be executed. If the Servlet Engine is selected
     *         then the test will be skipped
     * @since 10.11RC1
     */
    public List<ServletEngine> getForbiddenServletEngines()
    {
        return this.forbiddenServletEngines;
    }

    /**
     * @param forbiddenServletEngines see {@link #getForbiddenServletEngines()}
     */
    public void setForbiddenServletEngines(List<ServletEngine> forbiddenServletEngines)
    {
        this.forbiddenServletEngines = forbiddenServletEngines;
    }

    /**
     * @return true true if the database data should be mapped to a local directory on the host computer so that it can
     *         be saved and reused for another run
     * @since 10.10RC1
     */
    public boolean isDatabaseDataSaved()
    {
        return this.saveDatabaseData;
    }

    /**
     * @return true if the extensions declared in the resources of the module executing the test are made available to
     *     the XWiki instances as an extension repository
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.7.0RC1
     */
    public boolean isTestExtensionRepository()
    {
        return this.testExtensionRepository;
    }

    /**
     * @param testExtensionRepository see {@link #isTestExtensionRepository()}
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.7.0RC1
     */
    public void setTestExtensionRepository(boolean testExtensionRepository)
    {
        this.testExtensionRepository = testExtensionRepository;
    }

    /**
     * @param saveDatabaseData see {@link #isDatabaseDataSaved()}
     */
    public void setSaveDatabaseData(boolean saveDatabaseData)
    {
        this.saveDatabaseData = saveDatabaseData;
    }

    /**
     * @return true if the XWiki permanent directory should be mapped to a local directory on the host computer so that
     *         it can be accessed once the test is finished, for debugging purposes
     * @since 14.5
     */
    public boolean isPermanentDirectoryDataSaved()
    {
        return this.savePermanentDirectoryData;
    }

    /**
     * @param savePermanentDirectoryData see {@link #isPermanentDirectoryDataSaved()}
     * @since 14.5
     */
    public void setSavePermanentDirectoryData(boolean savePermanentDirectoryData)
    {
        this.savePermanentDirectoryData = savePermanentDirectoryData;
    }

    /**
     * @return the list of network aliases to use for the servlet engine Docker container
     * @since 15.10.12
     * @since 16.4.1
     * @since 16.6.0RC1
     */
    public List<String> getServletEngineNetworkAliases()
    {
        return this.servletEngineNetworkAliases;
    }

    /**
     * @param servletEngineNetworkAliases see {@link #getServletEngineNetworkAliases()}
     * @since 15.10.12
     * @since 16.4.1
     * @since 16.6.0RC1
     */
    public void setServletEngineNetworkAliases(List<String> servletEngineNetworkAliases)
    {
        this.servletEngineNetworkAliases = servletEngineNetworkAliases;
    }

    /**
     * @return the blob store to use
     * @since 17.10.0RC1
     */
    public BlobStore getBlobStore()
    {
        if (this.blobStore == BlobStore.DEFAULT) {
            return isCluster() ? BlobStore.S3 : BlobStore.FILESYSTEM;
        }

        return this.blobStore;
    }

    /**
     * @param blobStore see {@link #getBlobStore()}
     * @since 17.10.0RC1
     */
    public void setBlobStore(BlobStore blobStore)
    {
        this.blobStore = blobStore;
    }

    /**
     * @return the docker image tag to use for the blob store container (if not specified, uses the "latest" tag)
     * @since 17.10.0RC1
     */
    public String getBlobStoreTag()
    {
        return this.blobStoreTag;
    }

    /**
     * @param blobStoreTag see {@link #getBlobStoreTag()}
     * @since 17.10.0RC1
     */
    public void setBlobStoreTag(String blobStoreTag)
    {
        this.blobStoreTag = blobStoreTag;
    }

    /**
     * @return the mode to use
     * @since 18.3.0RC1
     */
    public SolrMode getSolrMode()
    {
        if (this.solrMode == SolrMode.DEFAULT) {
            return isCluster() ? SolrMode.REMOTE : SolrMode.EMBEDDED;
        }

        return this.solrMode;
    }

    /**
     * @param solrMode the Solr mode to use
     * @since 18.3.0RC1
     */
    public void setSolrMode(SolrMode solrMode)
    {
        this.solrMode = solrMode;
    }

    /**
     * @return the docker image tag to use for the remote solr container (if not specified, uses the "latest" tag)
     * @since 18.3.0RC1
     */
    public String getRemoteSolrTag()
    {
        return this.remoteSolrTag;
    }

    /**
     * @param remoteSolrTag see {@link #getRemoteSolrTag()}
     * @since 18.3.0RC1
     */
    public void setRemoteSolrTag(String remoteSolrTag)
    {
        this.remoteSolrTag = remoteSolrTag;
    }

    /**
     * @return the XWiki instances configuration
     * @since 18.3.0RC1
     */
    public XWikiInstances getXWikiInstances()
    {
        return this.xwikiInstances;
    }

    /**
     * @param xwikiInstances see {@link #getXWikiInstances()}
     * @since 18.3.0RC1
     */
    public void setXWikiInstances(XWikiInstances xwikiInstances)
    {
        this.xwikiInstances = xwikiInstances;
    }

    /**
     * @return the host/port to set as the default one in the wiki descriptor for all the tests of the XWiki instance,
     *         that is {@link WikiDescriptorTarget#BROWSER} when it's not specified. Note that a test can override
     *         it with {@link UseWikiDescriptorTarget}. See {@link UITest#wikiDescriptorTarget()}.
     * @since 18.8.0RC1
     */
    public WikiDescriptorTarget getWikiDescriptorTarget()
    {
        return this.wikiDescriptorTarget != null ? this.wikiDescriptorTarget : WikiDescriptorTarget.BROWSER;
    }

    /**
     * @param wikiDescriptorTarget see {@link #getWikiDescriptorTarget()}
     * @since 18.8.0RC1
     */
    public void setWikiDescriptorTarget(WikiDescriptorTarget wikiDescriptorTarget)
    {
        this.wikiDescriptorTarget = wikiDescriptorTarget;
    }

    /**
     * @return the directory holding an XWiki instance already prepared outside of the test framework (e.g. an unpacked
     *         Jetty/HSQLDB distribution with existing data), to start as is instead of building a WAR and provisioning
     *         it, or {@code null} if the test framework should build the instance. See
     *         {@link UITest#instanceDirectory()}.
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public String getInstanceDirectory()
    {
        return this.instanceDirectory;
    }

    /**
     * @param instanceDirectory see {@link #getInstanceDirectory()}
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public void setInstanceDirectory(String instanceDirectory)
    {
        this.instanceDirectory = instanceDirectory;
    }

    /**
     * @return true if the test configuration is for a cluster setup (i.e. more than 1 XWiki instance), false otherwise
     * @since 18.3.0RC1
     */
    public boolean isCluster()
    {
        return getXWikiInstances().value() > 1;
    }

    /**
     * @return {@code true} if the XWiki instances of the test share a filesystem blob store, i.e. when they form a
     *     cluster using the filesystem blob store, {@code false} otherwise
     * @since 18.10.0RC1
     * @since 18.4.8
     */
    public boolean isSharedFileSystemBlobStore()
    {
        return isCluster() && getBlobStore() == BlobStore.FILESYSTEM;
    }

    /**
     * @return true if the database is embedded in the XWiki instance, false if it runs in its own Docker container.
     *         Only HSQLDB can be embedded and only when there's a single XWiki instance since an embedded database
     *         cannot be shared: in a cluster it runs in server mode instead.
     * @since 18.7.0RC1
     */
    public boolean isDatabaseEmbedded()
    {
        return getDatabase() == Database.HSQLDB && !isCluster();
    }
}
