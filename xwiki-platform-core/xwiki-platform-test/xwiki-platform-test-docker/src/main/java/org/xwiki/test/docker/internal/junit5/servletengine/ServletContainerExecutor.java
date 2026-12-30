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
package org.xwiki.test.docker.internal.junit5.servletengine;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.MountableFile;
import org.xwiki.test.XWikiTempDirUtil;
import org.xwiki.test.docker.internal.junit5.AbstractContainerExecutor;
import org.xwiki.test.docker.internal.junit5.DockerTestUtils;
import org.xwiki.test.docker.internal.junit5.TestExtensionRepository;
import org.xwiki.test.docker.internal.junit5.XWikiGenericContainer;
import org.xwiki.test.docker.internal.junit5.XWikiLocalGenericContainer;
import org.xwiki.test.docker.internal.junit5.blobstore.SharedFileSystemBlobStore;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.libreoffice.LibreOfficeResolver;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.integration.maven.ArtifactResolver;
import org.xwiki.test.integration.maven.MavenResolver;
import org.xwiki.test.integration.maven.RepositoryResolver;

import com.github.dockerjava.api.command.InspectImageResponse;
import com.github.dockerjava.api.model.Image;

import static java.time.temporal.ChronoUnit.SECONDS;
import static org.apache.commons.lang3.exception.ExceptionUtils.getRootCauseMessage;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.isInAContainer;

/**
 * Create and execute the Docker Servlet engine container for the tests.
 *
 * @version $Id$
 * @since 10.9
 */
public class ServletContainerExecutor extends AbstractContainerExecutor
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ServletContainerExecutor.class);

    private static final String LATEST = "latest";

    private static final String CLOVER_DATABASE = System.getProperty("maven.clover.cloverDatabase");

    private static final String ORACLE_TZ_WORKAROUND = "-Doracle.jdbc.timezoneAsRegion=false";

    private static final String OFFICE_IMAGE_VERSION_LABEL = "image-version";

    /**
     * Revision of the image embedding LibreOffice, to increment whenever a change is brought to it so that it's rebuilt
     * on all the machines having it already.
     */
    private static final int OFFICE_IMAGE_REVISION = 2;

    private static final String JDK = "jdk";

    /**
     * The part of the tag of a servlet engine image which indicates the version of Java (for example {@code 11-jdk21}).
     */
    private static final Pattern JAVA_TAG = Pattern.compile("(jdk|jre)\\d+");

    /**
     * Stable path to the Python home bundled with LibreOffice, whose directory name contains the Python version.
     */
    private static final String OFFICE_PYTHON_HOME = "/opt/libreoffice-python";

    /**
     * The CPU architectures for which LibreOffice publishes deb packages: the name of the download directory and the
     * architecture name used in the archive name.
     */
    private enum LibreOfficePackageArchitecture
    {
        X86_64("x86_64", "x86-64"),
        AARCH64("aarch64");

        private final String directory;

        private final String archiveName;

        LibreOfficePackageArchitecture(String name)
        {
            this(name, name);
        }

        LibreOfficePackageArchitecture(String directory, String archiveName)
        {
            this.directory = directory;
            this.archiveName = archiveName;
        }
    }

    private static final String DOCKER_SOCK = "/var/run/docker.sock";

    /**
     * Directory inside the servlet container used to exchange files (conversion sources and targets, etc.) between the
     * test and the running XWiki instance. It is created world-writable so that XWiki can write into it even when it
     * doesn't run as root inside the container.
     */
    private static final String CONTAINER_EXCHANGE_DIRECTORY = "/tmp/xwiki-test-exchange";

    private static final String ROOT_USER = "root";

    private static final Pattern MAJOR_VERSION = Pattern.compile("\\d+");

    private static final String JETTY = "jetty";

    private static final String MEMORY_LIMIT_OPTION = "-Xmx1024m";

    private static final String NETWORK_ALIAS_PREFIX = "xwikiweb";

    private final int index;

    private JettyStandaloneExecutor jettyStandaloneExecutor;

    private RepositoryResolver repositoryResolver;

    private MavenResolver mavenResolver;

    private TestConfiguration testConfiguration;

    private GenericContainer<?> servletContainer;

    private File hostExchangeDirectory;

    private boolean containerExchangeDirectoryCreated;

    /**
     * @param index the index of the executor
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @param artifactResolver the resolver to resolve artifacts from Maven repositories
     * @param mavenResolver the resolver to read Maven POMs
     * @param repositoryResolver the resolver to create Maven repositories and sessions
     * @since 18.3.0RC1
     */
    public ServletContainerExecutor(int index, TestConfiguration testConfiguration, ArtifactResolver artifactResolver,
        MavenResolver mavenResolver, RepositoryResolver repositoryResolver)
    {
        this.index = index;
        this.mavenResolver = mavenResolver;
        this.testConfiguration = testConfiguration;
        this.jettyStandaloneExecutor =
            new JettyStandaloneExecutor(this.index, testConfiguration, artifactResolver, mavenResolver);
        this.repositoryResolver = repositoryResolver;
    }

    /**
     * @return the directory where the exploded XWiki WAR will be created
     */
    public File getWARDirectory()
    {
        File warDirectory;
        if (ServletEngine.JETTY_STANDALONE.equals(this.testConfiguration.getServletEngine())) {
            warDirectory = this.jettyStandaloneExecutor.getWARDirectory();
        } else {
            warDirectory =
                new File(String.format("%s/xwiki", this.testConfiguration.getOutputDirectory())).getAbsoluteFile();
        }
        // Note: We compute the absolute file because otherwise there can be ".." elements in the file path and
        // some containers (such as Jetty) have a protection against directory attacks and would refuse to load
        // resources located in a path having ".." in it.
        return warDirectory.getAbsoluteFile();
    }

    /**
     * @param sourceWARDirectory the location where the built WAR is located
     * @return the executor used to interact with the started XWiki instance
     * @throws Exception if an error occurred during the build or start
     * @since 18.3.0RC1
     */
    public XWikiExecutor start(File sourceWARDirectory) throws Exception
    {
        XWikiExecutor executor = null;

        switch (this.testConfiguration.getServletEngine()) {
            case TOMCAT:
                configureTomcat(sourceWARDirectory);
                break;
            case JETTY:
                configureJetty(sourceWARDirectory);
                break;
            case JETTY_STANDALONE:
                // Resolve and unzip the xwiki-platform-tool-jetty-resources zip artifact and configure Jetty to
                // use the custom WAR that we generated. Then start jetty from the command line shell script.
                // Note that we could have decided to embed Jetty (see
                // http://www.eclipse.org/jetty/documentation/9.4.x/embedding-jetty.html) but we decided against that
                // as it would mean maintaining 2 Jetty configurations (one for the Jetty standalone packaging and
                // one for Jetty in embedded mode).
                // When the XWiki instance has been prepared outside of the test framework (see
                // TestConfiguration#getInstanceDirectory()), it's started as is from where it has been prepared.
                executor = this.jettyStandaloneExecutor.start();
                break;
            default:
                throw new RuntimeException(String.format("Servlet engine [%s] is not yet supported!",
                    this.testConfiguration.getServletEngine()));
        }

        if (this.servletContainer != null) {
            // Use a different alias for each instance, to make easier to target it
            String dockerInstanceHost = getNetworkAlias(this.index);
            // All instance use the same internal port, a different external port will be allocated
            int dockerInstancePort = 8080;

            // Start the instance
            startContainer(dockerInstanceHost, dockerInstancePort);

            String httpHost = this.servletContainer.getHost();
            int httpPort = this.servletContainer.getMappedPort(dockerInstancePort);

            executor = new XWikiExecutor(this.index, dockerInstanceHost, dockerInstancePort, dockerInstanceHost,
                dockerInstancePort, httpHost, httpPort);
        }

        return executor;
    }

    private void configureJetty(File sourceWARDirectory) throws Exception
    {
        this.servletContainer = createServletContainer();
        mountFromHostToContainer(this.servletContainer, sourceWARDirectory.toString(), "/var/lib/jetty/webapps/xwiki");

        List<String> javaOpts = new ArrayList<>();

        // Cap the XWiki heap to not overcommit the agent's memory.
        javaOpts.add(MEMORY_LIMIT_OPTION);

        // TODO: Remove once https://jira.xwiki.org/browse/XCOMMONS-2852 has been fixed.
        addJava17AddOpens(javaOpts);

        // When executing on the Oracle database, we get the following timezone error unless we pass a system
        // property to the Oracle JDBC driver:
        //   java.sql.SQLException: Cannot create PoolableConnectionFactory (ORA-00604: error occurred at
        //   recursive SQL level 1
        //   ORA-01882: timezone region not found
        if (this.testConfiguration.getDatabase().equals(Database.ORACLE)) {
            javaOpts.add(ORACLE_TZ_WORKAROUND);
        }

        maybeEnableRemoteDebugging(javaOpts);

        // Tell the instance where to find the other members of the cluster (when there are several instances)
        javaOpts.addAll(RemoteObservationJavaOptions.get(this.index, this.testConfiguration));

        this.servletContainer.withEnv("JAVA_OPTIONS", StringUtils.join(javaOpts, ' '));

        // Starting with Jetty 12, Jetty is able to run multiple environments, and we need to tell it which one to run
        // (ee10 in our case). This was not needed in versions of Jetty < 12 since there was a default environment used.
        int jettyVersion = extractJettyMajorVersionFromDockerTag(this.testConfiguration.getServletEngineTag());
        if (jettyVersion >= 12) {
            this.servletContainer.setCommand("--module=ee10-apache-jsp,ee10-deploy,ee10-websocket-jakarta,http");
        } else {
            throw new Exception(String.format("Unsupported version of Jetty: [%n]", jettyVersion));
        }

        // We need to run Jetty using the root user (instead of the jetty user) in order to have access to the Docker
        // socket (otherwise we can't manage the Docker containers from within XWiki, which is a use case for the PDF
        // export application).
        this.servletContainer.withCreateContainerCmdModifier(cmd -> cmd.withUser(ROOT_USER));
    }

    private int extractJettyMajorVersionFromDockerTag(String tag)
    {
        int result = 12;
        if (tag != null) {
            Matcher matcher = MAJOR_VERSION.matcher(tag);
            if (matcher.find()) {
                try {
                    result = Integer.valueOf(matcher.group());
                } catch (NumberFormatException e) {
                    // On error consider we're on Jetty 12
                }
            }
        }
        return result;
    }

    private void configureTomcat(File sourceWARDirectory) throws Exception
    {
        // Configure Tomcat logging for debugging. Create a logging.properties file
        File logFile = new File(sourceWARDirectory, "WEB-INF/classes/logging.properties");
        if (!logFile.exists()) {
            if (!logFile.createNewFile()) {
                throw new Exception(String.format("Failed to create Tomcat logging configuration file at [%s]",
                    logFile.getAbsoluteFile()));
            }
            try (FileWriter writer = new FileWriter(logFile)) {
                IOUtils.write("org.apache.catalina.core.ContainerBase.[Catalina].level = FINE\n"
                    + "org.apache.catalina.core.ContainerBase.[Catalina].handlers = "
                    + "java.util.logging.ConsoleHandler\n", writer);
            }
        }
        this.servletContainer = createServletContainer();
        mountFromHostToContainer(this.servletContainer, sourceWARDirectory.toString(),
            "/usr/local/tomcat/webapps/xwiki");

        List<String> catalinaOpts = new ArrayList<>();
        catalinaOpts.add(MEMORY_LIMIT_OPTION);

        // Note: Tomcat automatically add the various "--add-opens" to make XWiki work on Java 17, so we don't
        // need to add them as we do for Jetty.
        // see https://jira.xwiki.org/browse/XWIKI-19034 and https://jira.xwiki.org/browse/XRENDERING-616

        maybeEnableRemoteDebugging(catalinaOpts);

        // When executing on the Oracle database, we get the following timezone error unless we pass a system
        // property to the Oracle JDBC driver:
        //   java.sql.SQLException: Cannot create PoolableConnectionFactory (ORA-00604: error occurred at
        //   recursive SQL level 1
        //   ORA-01882: timezone region not found
        if (this.testConfiguration.getDatabase().equals(Database.ORACLE)) {
            catalinaOpts.add(ORACLE_TZ_WORKAROUND);
        }

        // Tell the instance where to find the other members of the cluster (when there are several instances)
        catalinaOpts.addAll(RemoteObservationJavaOptions.get(this.index, this.testConfiguration));

        this.servletContainer.withEnv("CATALINA_OPTS", StringUtils.join(catalinaOpts, ' '));
    }

    private void maybeEnableRemoteDebugging(List<String> options)
    {
        // If we're on debug mode, start XWiki in debug mode too so that we can attach a remote debugger to it
        // in order to debug.
        // Note: To attach the remote debugger, run "docker ps" to get the local mapped port for 5005, and use
        // "localhost" as the JVM host to connect to.
        if (this.testConfiguration.isDebug()) {
            options.add("-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005");
        }
    }

    /**
     * @param index the index of the XWiki instance
     * @return the network alias with which the XWiki instance can be reached by the other containers
     */
    public static String getNetworkAlias(int index)
    {
        return NETWORK_ALIAS_PREFIX + index;
    }

    private List<String> getNetworkAliases(String internalHost)
    {
        List<String> networkAliases = new ArrayList<>();
        networkAliases.add(internalHost);
        // The additional aliases are given only to the first instance: when several instances run (cluster) Docker
        // would otherwise resolve an alias shared by all of them to any of them, so the browser tabs using it would
        // randomly target one cluster member or the other. The other instances are reached through their own alias.
        if (this.index == 0) {
            networkAliases.addAll(this.testConfiguration.getServletEngineNetworkAliases());
        }
        return networkAliases;
    }

    private void startContainer(String internalHost, int internalPort) throws Exception
    {
        List<String> networkAliases = getNetworkAliases(internalHost);

        // Note: TestContainers will wait for up to 60 seconds for the container's first mapped network port to
        // start listening.
        this.servletContainer
            .withNetwork(Network.SHARED)
            .withNetworkAliases(networkAliases.toArray(new String[networkAliases.size()]))
            .waitingFor(
                Wait.forHttp("/xwiki/rest")
                    .forStatusCode(200).withStartupTimeout(Duration.of(480, SECONDS)));

        // Copy the extension repository of the test inside the container since XWiki cannot access the file system of
        // the host from there. Note that each instance gets its own copy of the same repository.
        if (this.testConfiguration.isTestExtensionRepository()) {
            this.servletContainer.withCopyFileToContainer(
                MountableFile.forHostPath(TestExtensionRepository.getDirectory(this.testConfiguration).toString()),
                TestExtensionRepository.CONTAINER_DIRECTORY);
        }

        List<Integer> exposedPorts = new ArrayList<>();
        exposedPorts.add(internalPort);
        // In debug mode, we need to map the debug port so that the host can attach the remote debugger to the JVM
        // inside the container.
        if (this.testConfiguration.isDebug()) {
            exposedPorts.add(5005);
        }
        this.servletContainer.withExposedPorts(exposedPorts.toArray(new Integer[exposedPorts.size()]));

        // Some XWiki modules (e.g. PDF export) are using Docker so we need to mount the Docker socket in order for them
        // to work when the servlet engine runs itself inside a Docker container.
        this.servletContainer.withFileSystemBind(DOCKER_SOCK, DOCKER_SOCK);

        // We want by default to have the local repository mounted, but this won't work in the DOOD use case.
        // For that to work we would need to copy the data instead of mounting the volume but the time
        // it would take would be too costly.
        if (!DockerTestUtils.isInAContainer()) {
            String repoLocation = this.repositoryResolver.getSession().getLocalRepository().getBasedir().toString();
            this.servletContainer.withFileSystemBind(repoLocation, "/root/.m2/repository");
        }

        // If the Clover database system property is setup, then copy or map the clover database location on the FS to
        // a path inside the container
        if (CLOVER_DATABASE != null && !this.testConfiguration.getServletEngine().isOutsideDocker()) {
            // Note 1: The Clover instrumentation puts the full path to the clover database location inside the java
            // source files which execute inside the docker container. Thus we need to make that exact same full path
            // available inside the container...
            // Note 2: For this to work in DOOD (Docker Outside Of Docker), the container in which this code is
            // running will need to have mapped the volume pointed to by the "maven.clover.cloverDatabase" system
            // property. It'll also need to make sure that it's removed before the build executes so that it doesn't
            // execute with Clover data from a previous run.
            // Note 3: The copy is done the other way around when the container is stopped so that the new added
            // Clover data is available from the Maven container for computing the Clover report.
            mountFromHostToContainer(this.servletContainer, CLOVER_DATABASE, CLOVER_DATABASE);
        }

        // Also map the permanent directory if asked by the test (to keep it after the test is finished, can be
        // useful to debug something that only happens on the CI for example).
        if (this.testConfiguration.isPermanentDirectoryDataSaved()
            && !this.testConfiguration.getServletEngine().isOutsideDocker())
        {
            File permanentDirectoryOnHost = new File(this.testConfiguration.getOutputDirectory(), "permanentDirectory");
            this.servletContainer.withFileSystemBind(permanentDirectoryOnHost.getAbsolutePath(),
                this.testConfiguration.getServletEngine().getPermanentDirectory());
        }

        // The instances of a cluster share the filesystem blob store, like they share the database.
        if (this.testConfiguration.isSharedFileSystemBlobStore()) {
            SharedFileSystemBlobStore.mountVolume(this.servletContainer, this.testConfiguration);
        }

        start(this.servletContainer, this.testConfiguration);
    }

    private String getDockerImageTag()
    {
        String tag = this.testConfiguration.getServletEngineTag();
        String javaVersion = this.testConfiguration.getJavaVersion();
        if (tag == null && javaVersion == null) {
            try {
                javaVersion = this.mavenResolver.getPropertyFromCurrentPOM("xwiki.java.version.support");
            } catch (Exception e) {
                LOGGER.debug("Failed to resolve the maximum version of Java supported by XWiki. Cause: [{}]",
                    getRootCauseMessage(e));
            }
        }

        return getDockerImageTag(this.testConfiguration.getServletEngine(), tag, javaVersion);
    }

    /**
     * @param servletEngine the servlet engine to execute
     * @param tag the configured tag of the servlet engine, or null if there is none
     * @param javaVersion the major version of Java to use, or null to use the one of the tag
     * @return the tag of the Docker image to use
     */
    static String getDockerImageTag(ServletEngine servletEngine, String tag, String javaVersion)
    {
        String result;
        if (javaVersion == null) {
            result = tag;
        } else if (tag == null || tag.equals(LATEST)) {
            // At the time of writing, jetty does not provide a "jreXY" tag.
            result = (servletEngine == ServletEngine.TOMCAT ? "jre" : JDK) + javaVersion;
        } else {
            Matcher matcher = JAVA_TAG.matcher(tag);
            result = matcher.find() ? matcher.replaceFirst("$1" + javaVersion) : tag + '-' + JDK + javaVersion;
        }

        return result != null ? result : LATEST;
    }

    private String getDockerImageHash() throws InterruptedException
    {
        // Not using try-with-resources since the global docker client should never be closed (triggers an
        // IllegalStateException)
        DockerClientFactory.instance().client()
            .pullImageCmd(this.testConfiguration.getServletEngine().getDockerImageName())
            .withTag(getDockerImageTag())
            .start().awaitCompletion();
        InspectImageResponse inspectImageResponse =
            DockerClientFactory.instance().client().inspectImageCmd(getBaseImageName()).exec();
        String imageId = inspectImageResponse.getId();
        String prefix = "sha256:";
        if (imageId.startsWith(prefix)) {
            imageId = imageId.substring(prefix.length());
        }
        return imageId;
    }

    /**
     * @return the architecture of the LibreOffice deb packages matching the CPU architecture of the Docker host (and
     *     thus of the servlet container base image)
     */
    private LibreOfficePackageArchitecture getLibreOfficePackageArchitecture()
    {
        String dockerArchitecture = DockerClientFactory.instance().getInfo().getArchitecture();
        if (LibreOfficePackageArchitecture.AARCH64.directory.equals(dockerArchitecture)
            || "arm64".equals(dockerArchitecture))
        {
            return LibreOfficePackageArchitecture.AARCH64;
        }
        return LibreOfficePackageArchitecture.X86_64;
    }

    private String getBaseImageName()
    {
        return String.format("%s:%s",
            this.testConfiguration.getServletEngine().getDockerImageName(), getDockerImageTag());
    }

    private GenericContainer<?> createServletContainer() throws Exception
    {
        String baseImageName = getBaseImageName();
        LOGGER.info("Get base image name: [{}]", baseImageName);
        GenericContainer<?> container;

        if (this.testConfiguration.isOffice()) {
            // We only build the image once for performance reason.
            // So we compute a name for the image we will build, and we check that the image does not exist yet.
            String imageName = String.format("xwiki-%s-%s-office:%s",
                this.testConfiguration.getServletEngine().name().toLowerCase(),
                getDockerImageTag(),
                getDockerImageHash());

            // Resolve the version of LibreOffice to install in the image
            String officeVersion = 
                LibreOfficeResolver.resolve(this.mavenResolver.getPropertyFromCurrentPOM("libreoffice.version"));
            // We rebuild every time the LibreOffice version or the image revision changes
            String imageVersion = String.format("LO-%S-%d", officeVersion, OFFICE_IMAGE_REVISION);
            List<Image> imageSearchResults = DockerClientFactory.instance().client().listImagesCmd()
                .withReferenceFilter(imageName)
                .withLabelFilter(Collections.singletonMap(OFFICE_IMAGE_VERSION_LABEL, imageVersion))
                .exec();

            if (imageSearchResults.isEmpty()) {
                LibreOfficePackageArchitecture officeArchitecture = getLibreOfficePackageArchitecture();
                LOGGER.info("(*) Build a dedicated image embedding LibreOffice [{}] for [{}]...", officeVersion,
                    officeArchitecture.directory);

                // The second argument of the ImageFromDockerfile is here to indicate we won't delete the image
                // at the end of the test container execution.
                container = new XWikiLocalGenericContainer<>(new ImageFromDockerfile(imageName, false)
                    .withDockerfileFromBuilder(builder -> {
                        builder
                            .from(baseImageName)
                            .user(ROOT_USER)
                            .env("LIBREOFFICE_VERSION", officeVersion)
                            // The deb packages are specific to the CPU architecture of the Docker host, which is the
                            // one of the base image.
                            .env("LIBREOFFICE_ARCH_DIRECTORY", officeArchitecture.directory)
                            .env("LIBREOFFICE_ARCH", officeArchitecture.archiveName)
                            // Note: we use https://download.documentfoundation.org/libreoffice/stable/ and not
                            // https://downloadarchive.documentfoundation.org/libreoffice/old so that we can benefit
                            // from automatic LTS updates without any maintenance on our side. This is because the
                            // LTS version is exposed without the full versions, e.g. 7.2.7 instead of 7.2.7.2.
                            .env("LIBREOFFICE_DOWNLOAD_URL",
                                "https://download.documentfoundation.org/libreoffice/stable/"
                                + "$LIBREOFFICE_VERSION/deb/$LIBREOFFICE_ARCH_DIRECTORY/"
                                + "LibreOffice_${LIBREOFFICE_VERSION}_Linux_${LIBREOFFICE_ARCH}_deb.tar.gz")
                            // Install the required tools to download the LibreOffice files
                            // Also installed dependencies of LibreOffice which are apparently missing from the deb
                            // packages declarations
                            .run("apt-get update && "
                                + "apt-get --no-install-recommends -y install curl wget unzip procps libxinerama1 "
                                + "libdbus-glib-1-2 libcairo2 libcups2 libsm6 libx11-xcb1 libnss3 "
                                + "libxml2-dev libxslt1-dev")
                            // Download and extract the LibreOffice deb packages.
                            // The download URL points to a mirror redirector: each request is redirected to one of
                            // the mirrors, and some of them are unreachable or serve a truncated archive. Thus we
                            // retry the whole download several times, each attempt going back to the redirector and
                            // thus having a chance to be served by a healthy mirror. The extraction is part of the
                            // retried command so that a truncated archive leads to a new download too.
                            .run("for i in 1 2 3 4 5; do "
                                + "wget --no-verbose --timeout=60 --tries=2 --retry-connrefused "
                                + "-O /tmp/libreoffice.tar.gz $LIBREOFFICE_DOWNLOAD_URL "
                                + "&& tar -C /tmp/ -xf /tmp/libreoffice.tar.gz && exit 0; "
                                + "echo \"Attempt $i to get LibreOffice from $LIBREOFFICE_DOWNLOAD_URL failed\"; "
                                + "sleep 10; "
                                + "done; "
                                + "exit 1")
                            // Install the LibreOffice deb packages and create a symlink to have a consistent path to
                            // the LibreOffice installation directory
                            .run("cd `ls -d /tmp/LibreOffice_${LIBREOFFICE_VERSION}*"
                                + "_Linux_${LIBREOFFICE_ARCH}_deb/DEBS` && "
                                + "apt-get install --no-install-recommends ./*.deb &&"
                                + " ln -fs `ls -d /opt/libreoffice*` /opt/libreoffice &&"
                                + " ln -fs `ls -d /opt/libreoffice/program/python-core-*` " + OFFICE_PYTHON_HOME)
                            // The Python bundled with LibreOffice cannot find its home by itself when it's loaded by
                            // LibreOffice (e.g. when importing HTML), and complains about it on the error output,
                            // which JODConverter logs as errors.
                            .env("PYTHONHOME", OFFICE_PYTHON_HOME)
                            // Increment OFFICE_IMAGE_REVISION whenever a change is brought to the image so that it's
                            // rebuilt on all machines needing it.
                            .label(OFFICE_IMAGE_VERSION_LABEL, imageVersion);
                        if (this.testConfiguration.getServletEngine() == ServletEngine.JETTY) {
                            // Create the right jetty user directory since it doesn't exist
                            builder.run("mkdir -p /home/jetty && chown jetty:jetty /home/jetty")
                                // Put back the user as jetty since it's a best practice to not execute the container as
                                // root.
                                .user(JETTY);
                        }

                        builder.build();
                    }));
            } else {
                LOGGER.info("(*) An image with LibreOffice [{}] is already available, no need to build one.",
                    officeVersion);

                container = new XWikiLocalGenericContainer<>(imageName);
            }
        } else {
            container = new XWikiGenericContainer<>(baseImageName);
        }

        return container;
    }

    /**
     * @return {@code true} when the XWiki instance runs directly on the host (e.g. Jetty standalone) and thus shares
     *         the host filesystem, {@code false} when it runs inside a Docker container
     */
    private boolean isServerOnHost()
    {
        // When the servlet engine runs outside Docker, no servlet container is created (see #start()).
        return this.servletContainer == null;
    }

    /**
     * @param fileName the name of a file
     * @return the path, as seen by the running XWiki instance, of a file with the given name located in the directory
     *         used to exchange files with XWiki (a host temporary directory when XWiki runs on the host, an
     *         in-container temporary directory otherwise)
     * @throws IOException if the exchange directory can't be created
     * @since 18.6.0RC1
     */
    public String getServerFilePath(String fileName) throws IOException
    {
        if (isServerOnHost()) {
            return new File(getHostExchangeDirectory(), fileName).getAbsolutePath();
        } else {
            createContainerExchangeDirectory();
            return CONTAINER_EXCHANGE_DIRECTORY + '/' + fileName;
        }
    }

    /**
     * Make the content of the passed host file readable by the running XWiki instance (by copying it into the
     * container when XWiki runs in Docker, or into a host temporary directory otherwise).
     *
     * @param hostFile the file located on the host (e.g. a test resource)
     * @return the path, as seen by the running XWiki instance, where the file content is now available (e.g. to be
     *         used in a {@code file:} filter source reference)
     * @throws IOException if the file can't be made available to the server
     * @since 18.6.0RC1
     */
    public String copyFileToServer(File hostFile) throws IOException
    {
        String serverPath = getServerFilePath(hostFile.getName());
        if (isServerOnHost()) {
            FileUtils.copyFile(hostFile, new File(serverPath));
        } else {
            this.servletContainer.copyFileToContainer(MountableFile.forHostPath(hostFile.getAbsolutePath()),
                serverPath);
        }
        return serverPath;
    }

    /**
     * Retrieve to the host a file produced by the running XWiki instance (by copying it out of the container when
     * XWiki runs in Docker; the file is already on the host otherwise).
     *
     * @param serverPath the path of the file as seen by the running XWiki instance (typically obtained from
     *            {@link #getServerFilePath(String)})
     * @return the file on the host
     * @throws IOException if the file can't be retrieved from the server
     * @since 18.6.0RC1
     */
    public File copyFileFromServer(String serverPath) throws IOException
    {
        if (isServerOnHost()) {
            return new File(serverPath);
        } else {
            File hostFile = new File(getHostExchangeDirectory(), new File(serverPath).getName());
            this.servletContainer.copyFileFromContainer(serverPath, hostFile.getAbsolutePath());
            return hostFile;
        }
    }

    private File getHostExchangeDirectory()
    {
        if (this.hostExchangeDirectory == null) {
            // Create the directory under the module's "target" directory (as the @TempDir annotation does) so that
            // the exchanged files don't leak outside the build workspace.
            this.hostExchangeDirectory = XWikiTempDirUtil.createTemporaryDirectory();
        }
        return this.hostExchangeDirectory;
    }

    private void createContainerExchangeDirectory() throws IOException
    {
        if (!this.containerExchangeDirectoryCreated) {
            try {
                // Create the directory world-writable so that XWiki can write conversion outputs into it even when it
                // doesn't run as root inside the container.
                this.servletContainer.execInContainer("mkdir", "-p", "-m", "777", CONTAINER_EXCHANGE_DIRECTORY);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(
                    String.format("Interrupted while creating exchange directory [%s] in the servlet container",
                        CONTAINER_EXCHANGE_DIRECTORY), e);
            }
            this.containerExchangeDirectoryCreated = true;
        }
    }

    /**
     * @throws Exception if an error occurred during the stop
     */
    public void stop() throws Exception
    {
        if (ServletEngine.JETTY_STANDALONE == this.testConfiguration.getServletEngine()) {
            this.jettyStandaloneExecutor.stop();
        }

        // If the Clover database system property is setup, then copy back the data to the parent container if need be.
        if (CLOVER_DATABASE != null && !this.testConfiguration.getServletEngine().isOutsideDocker()
            && isInAContainer())
        {
            this.servletContainer.copyFileFromContainer(CLOVER_DATABASE, CLOVER_DATABASE);
        }

        stopContainers();
    }

    private void addJava17AddOpens(List<String> list)
    {
        list.add("--add-opens=java.base/java.lang=ALL-UNNAMED");
        list.add("--add-opens=java.base/java.io=ALL-UNNAMED");
        list.add("--add-opens=java.base/java.util=ALL-UNNAMED");
        list.add("--add-opens=java.base/java.util.concurrent=ALL-UNNAMED");
    }
}
