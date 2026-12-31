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

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.opentest4j.TestAbortedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.BrowserWebDriverContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.VncRecordingContainer;
import org.testcontainers.utility.DockerLoggerFactory;
import org.testcontainers.utility.TestcontainersConfiguration;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.extension.test.junit5.ExtensionTestUtils;
import org.xwiki.test.docker.internal.junit5.blobstore.BlobStoreContainerExecutor;
import org.xwiki.test.docker.internal.junit5.browser.BrowserContainerExecutor;
import org.xwiki.test.docker.internal.junit5.database.DatabaseContainerExecutor;
import org.xwiki.test.docker.internal.junit5.servletengine.ServletContainerExecutor;
import org.xwiki.test.docker.internal.junit5.solr.SolrContainerExecutor;
import org.xwiki.test.docker.junit5.ServletEngineFileManager;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.blobstore.BlobStore;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.integration.maven.ArtifactResolver;
import org.xwiki.test.integration.maven.MavenResolver;
import org.xwiki.test.integration.maven.RepositoryResolver;
import org.xwiki.test.ui.PersistentTestContext;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.XWikiWebDriver;
import org.xwiki.test.ui.internal.TestFrameworkInitializer;

import com.google.common.primitives.Ints;

import ch.qos.logback.classic.Level;

import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.followOutput;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.getAgentName;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.getResultFileLocation;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.setLogbackLoggerLevel;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.startContainer;
import static org.xwiki.test.docker.internal.junit5.DockerTestUtils.takeScreenshot;

/**
 * JUnit5 Extension to inject {@link TestUtils} and {@link XWikiWebDriver} instances in tests and that performs the
 * following tasks.
 * <ul>
 * <li>create a minimal XWiki WAR</li>
 * <li>start a database</li>
 * <li>start a servlet container and deploy xwiki in it</li>
 * <li>provision XAR dependencies from the test inside the running xwiki</li>
 * <li>start a browser automatically</li>
 * <li>start a VNC server to be able to connect to the UI and to record a video of the test execution</li>
 * </ul>
 *
 * <p>
 * Example:
 * <pre><code>
 * &#064;UITest
 * public class SeleniumTest
 * {
 *     &#064;Test
 *     public void test(XWikiWebDriver driver, TestUtils setup)
 *     {
 *         driver.get("https://xwiki.org");
 *         assertThat(driver.getTitle(),
 *             containsString("XWiki - The Advanced Open Source Enterprise and Application Wiki"));
 *         driver.findElement(By.linkText("XWiki's concept")).click();
 *     }
 * }
 * </code></pre>
 *
 * @version $Id$
 * @since 10.6RC1
 */
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class XWikiDockerExtension extends AbstractExecutionConditionExtension
{
    private static final Logger LOGGER = LoggerFactory.getLogger(XWikiDockerExtension.class);

    private static final String SUPERADMIN = "superadmin";

    private static final String SUPERADMIN_PASSWORD = "pass";

    /**
     * When set to true, keeps the XWiki instance and the started Docker containers (DB, Servlet Engine, optional Blob
     * Store) running after the tests complete so that the instance can be inspected manually. The process will wait
     * until a file named "stop.txt" is created in the current directory.
     */
    private static final String KEEP_RUNNING_PROPERTY = "xwiki.test.ui.keepRunning";

    private static final String STOP_FILENAME = "stop.txt";

    private static final List<Class<?>> SUPPORTED_PARAMETER_TYPES = List.of(XWikiWebDriver.class, TestUtils.class,
        TestConfiguration.class, ComponentManager.class, ExtensionTestUtils.class, ServletEngineFileManager.class);

    private boolean isVncStarted;

    @Override
    public void beforeAll(ExtensionContext extensionContext)
    {
        try {
            beforeAllInternal(extensionContext);
        } catch (Exception e) {
            raiseException(e);
        }
    }

    private void beforeAllInternal(ExtensionContext extensionContext) throws Exception
    {
        // This method is going to be called for the top level test class but also for nested test classes. So if
        // the currently executing test class has parents and one of them has the @UITest annotation, it means the
        // test has already been setup (all Docker containers are already started, etc), and thus we should not do
        // anything.
        if (hasParentTestContainingUITestAnnotation(extensionContext)) {
            return;
        }

        TestConfiguration testConfiguration = computeTestConfiguration(extensionContext);

        // Fail early if the configuration cannot start the XWiki instance prepared outside of the test framework.
        InstanceDirectoryValidator.validate(testConfiguration);

        // Programmatically enable logging for TestContainers code when verbose is on so that we can get the maximum
        // of debugging information.
        if (testConfiguration.isVerbose()) {
            enableVerboseLogs();
        }

        // When the instances run outside of Docker they listen on the host, each on its own port: make sure that the
        // ports of all of them are exposed to the containers (the port of the first one always is).
        if (testConfiguration.getServletEngine().isOutsideDocker()) {
            for (int index = 1; index < testConfiguration.getXWikiInstances().value(); ++index) {
                testConfiguration.getSSHPorts().add(XWikiExecutor.resolvePort(index));
            }
        }

        // Expose ports for SSH port forwarding so that containers can communicate with the host using the
        // "host.testcontainers.internal" host name.
        Testcontainers.exposeHostPorts(Ints.toArray(testConfiguration.getSSHPorts()));

        // Initialize resolvers.
        RepositoryResolver repositoryResolver = new RepositoryResolver(testConfiguration.isOffline());
        ArtifactResolver artifactResolver = new ArtifactResolver(testConfiguration.isOffline(),
            testConfiguration.isVerbose(), repositoryResolver);
        MavenResolver mavenResolver =
            new MavenResolver(testConfiguration.getProfiles(), artifactResolver, repositoryResolver);

        // If the Servlet Engine is external then consider XWiki is already configured, provisioned and running. If the
        // XWiki instance has been prepared outside of the test framework, it's already configured and provisioned and
        // holds its database.
        if (!testConfiguration.getServletEngine().equals(ServletEngine.EXTERNAL)
            && testConfiguration.getInstanceDirectory() == null) {
            // Start the containers which are shared by all the XWiki instances.

            // Start the Database.
            // Note: We start the database before the XWiki WAR is created because we need the IP of the docker
            // container for the database when configuring the JDBC URL, in the case when the servlet container is
            // running outside of docker and thus outside of the shared docker network...
            startDatabase(testConfiguration, mavenResolver, extensionContext);

            // Start the Blob Store container (if needed)
            startBlobStore(testConfiguration, extensionContext);

            // Start the Solr container (if needed)
            startSolr(testConfiguration, mavenResolver, extensionContext);

            // Generate the extension repository of the test (if needed)
            generateTestExtensionRepository(testConfiguration);
        }

        for (int index = 0; index < testConfiguration.getXWikiInstances().value(); ++index) {
            if (testConfiguration.getServletEngine().equals(ServletEngine.EXTERNAL)) {
                beforeAllExternal(index, extensionContext);
            } else {
                startXWikiInstance(index, testConfiguration, artifactResolver, mavenResolver, repositoryResolver,
                    extensionContext);
            }
        }

        // Switch back to the first executor as current executor
        DockerTestUtils.setCurrentXWikiExecutor(0, extensionContext);

        // Start the Browser (this creates and initializes the PersistentTestContext, XWikiWebDriver objects)
        startBrowser(testConfiguration, extensionContext);
    }

    private void startXWikiInstance(int index, TestConfiguration testConfiguration, ArtifactResolver artifactResolver,
        MavenResolver mavenResolver, RepositoryResolver repositoryResolver, ExtensionContext extensionContext)
        throws Exception
    {
        ServletContainerExecutor containerExecutor = getServletContainerExecutor(index, testConfiguration,
            artifactResolver, mavenResolver, repositoryResolver, extensionContext);
        File targetWARDirectory = containerExecutor.getWARDirectory();

        // An XWiki instance prepared outside of the test framework already holds its WAR and its extensions.
        boolean isPrepared = testConfiguration.getInstanceDirectory() != null;

        if (isPrepared) {
            LOGGER.info("(*) Using the XWiki instance prepared in [{}]...", testConfiguration.getInstanceDirectory());
        } else {
            // Build the XWiki WAR
            LOGGER.info("(*) Building custom XWiki WAR...");
            WARBuilder builder = new WARBuilder(testConfiguration, targetWARDirectory, artifactResolver,
                mavenResolver, repositoryResolver);
            builder.build();
        }

        // Start the Servlet Engine
        LOGGER.info("(*) Starting Servlet container [{}]...", testConfiguration.getServletEngine());
        XWikiExecutor executor = containerExecutor.start(targetWARDirectory);

        // Store the XWikiExecutor in the context
        DockerTestUtils.addXWikiExecutor(extensionContext, executor);

        // Switch the context executor to the new one (so that extensions are provisioned on the right instance)
        DockerTestUtils.setCurrentXWikiExecutor(index, extensionContext);

        // The members of a cluster using the same remote blob store also share their extensions, so the ones
        // provisioned on the first instance are already installed when the others start.
        boolean isAlreadyProvisioned = index > 0 && testConfiguration.getBlobStore() == BlobStore.S3;

        if (!isPrepared && !isAlreadyProvisioned) {
            // Install required extensions
            provisionExtensions(artifactResolver, mavenResolver, extensionContext);
        }
    }

    private void beforeAllExternal(int index, ExtensionContext extensionContext)
    {
        // Create the XWikiExecutor
        XWikiExecutor executor = new XWikiExecutor(index, GenericContainer.INTERNAL_HOST_HOSTNAME, 8080,
            GenericContainer.INTERNAL_HOST_HOSTNAME, 8080, "localhost", 8080);

        LOGGER.info("XWiki is already started, using running instance at [{}] to execute the tests...",
            executor.getHttpClientBaseURL());

        // Store the XWikiExecutor in the context
        DockerTestUtils.addXWikiExecutor(extensionContext, executor);

        // Note: Provisioning is not done in this case, you're supposed to have an XWiki instance that contains
        // what's needed for the tests.
    }

    @Override
    public void beforeEach(ExtensionContext extensionContext)
    {
        try {
            beforeEachInternal(extensionContext);
        } catch (Exception e) {
            raiseException(e);
        }
    }

    private void enableVerboseLogs()
    {
        // Enable TC logs to get more info
        setLogbackLoggerLevel("org.testcontainers", Level.TRACE);
        setLogbackLoggerLevel("org.rnorth", Level.TRACE);
        setLogbackLoggerLevel("org.xwiki.test.docker.internal.junit5.browser", Level.TRACE);
        setLogbackLoggerLevel("com.github.dockerjava", Level.WARN);
        // Don't display the stack trace that TC displays when it cannot find a config file override
        // ("Testcontainers config override was found on file:/root/.testcontainers.properties but the file was not
        // found), since this is not a problem and it's optional.
        // See https://github.com/testcontainers/testcontainers-java/issues/2253
        setLogbackLoggerLevel("org.testcontainers.utility.TestcontainersConfiguration", Level.WARN);
        // Also enable some debug logs from our test framework
        setLogbackLoggerLevel("org.xwiki.test.docker", Level.DEBUG);
        setLogbackLoggerLevel("org.xwiki.test.extension", Level.DEBUG);
        // Get logs when starting the sshd container
        setLogbackLoggerLevel(DockerLoggerFactory.getLogger(
            TestcontainersConfiguration.getInstance().getSSHdImage()).getName(), Level.TRACE);
        // Get logs when starting the vnc container
        setLogbackLoggerLevel(DockerLoggerFactory.getLogger(
            TestcontainersConfiguration.getInstance().getVncRecordedContainerImage()).getName(), Level.TRACE);
    }

    private TestConfiguration computeTestConfiguration(ExtensionContext extensionContext)
    {
        // Note: TestConfiguration is created in evaluateExecutionCondition() which executes before beforeAll()
        TestConfiguration testConfiguration = loadTestConfiguration(extensionContext);
        mergeTestConfigurationInGlobalContext(testConfiguration, extensionContext);
        saveTestConfiguration(extensionContext, testConfiguration);
        return testConfiguration;
    }

    private void beforeEachInternal(ExtensionContext extensionContext) throws Exception
    {
        TestConfiguration testConfiguration = loadTestConfiguration(extensionContext);
        if (testConfiguration.vnc()) {
            LOGGER.info("(*) Starting VNC container...");

            BrowserWebDriverContainer<?> webDriverContainer = loadBrowserWebDriverContainer(extensionContext);

            // Use the maximum resolution available so that we have the maximum number of UI elements visible and
            // reduce the risks of false positives due to not visible elements.
            webDriverContainer.getWebDriver().manage().window().maximize();

            VncRecordingContainer vnc = new VncRecordingContainer(webDriverContainer);
            saveVNC(extensionContext, vnc);

            // TODO: Remove once we understand and fix flickerings when starting the VNC container on our CI agents.
            // If it fails to start, we just skip it. It means there'll be no screenshot taken and video recorded
            // but at least the tests will be able to execute.
            try {
                startContainer(vnc, testConfiguration);
                this.isVncStarted = true;
            } catch (Exception e) {
                LOGGER.warn("Failed to start the VNC container. Skipping it so that tests can execute. Root error [{}]",
                    ExceptionUtils.getRootCauseMessage(e));
                LOGGER.debug("Error when starting VNC container", e);
                this.isVncStarted = false;
            }
        }
        String testMethodName = extensionContext.getTestMethod().get().getName();
        TestUtils setup = loadPersistentTestContext(extensionContext).getUtil();

        // Make the wiki descriptor point to what the test expects, since that's what drives the URLs generated by
        // background threads, that is when there's no request to get the host/port from.
        WikiDescriptorTargetUpdater.apply(extensionContext, testConfiguration, setup);

        // Update the WCAG validation context.
        setup.getWCAGUtils().changeWCAGTestMethod(testMethodName);

        LOGGER.info("(*) Starting test [{}]", testMethodName);
    }

    @Override
    public void afterEach(ExtensionContext extensionContext)
    {
        LOGGER.info("(*) Stopping test [{}]", extensionContext.getTestMethod().get().getName());

        TestConfiguration testConfiguration = loadTestConfiguration(extensionContext);
        if (testConfiguration.vnc() && this.isVncStarted) {
            LOGGER.info("(*) Stopping VNC container...");
            VncRecordingContainer vnc = loadVNC(extensionContext);
            vnc.stop();

            // Note: We don't need to stop the BrowserWebDriverContainer since that's done automatically by
            // TestContainers. This allows the test to finish faster and thus provide faster results (because stopping
            // the container takes a bit of time).
        }

        // Reset current wiki to main wiki
        loadPersistentTestContext(extensionContext).getUtil().setCurrentWiki("xwiki");
    }

    @Override
    public void handleTestExecutionException(ExtensionContext extensionContext, Throwable throwable)
        throws Throwable
    {
        // An aborted test (e.g. a failed assumption) is not a failure and thus there's nothing to debug. Don't save
        // any screenshot or video for it, exactly as for a passing test.
        if (throwable instanceof TestAbortedException) {
            throw throwable;
        }

        try {
            saveScreenshotAndVideo(extensionContext);
        } catch (Exception e) {
            LOGGER.error("Failed to save the video", e);
        }

        // Display the current jenkins agent name to have debug information printed in the Jenkins page for the test.
        displayAgentName();

        throw throwable;
    }

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext)
    {
        Class<?> type = parameterContext.getParameter().getType();
        for (Class<?> supportedType : SUPPORTED_PARAMETER_TYPES) {
            if (supportedType.isAssignableFrom(type)) {
                return true;
            }
        }

        return false;
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext)
    {
        Class<?> type = parameterContext.getParameter().getType();
        Object result;
        if (XWikiWebDriver.class.isAssignableFrom(type)) {
            result = loadXWikiWebDriver(extensionContext);
        } else if (TestConfiguration.class.isAssignableFrom(type)) {
            result = loadTestConfiguration(extensionContext);
        } else if (ComponentManager.class.isAssignableFrom(type)) {
            result = loadComponentManager(extensionContext);
        } else if (ExtensionTestUtils.class.isAssignableFrom(type)) {
            result = loadExtensionTestUtils(extensionContext);
        } else if (ServletEngineFileManager.class.isAssignableFrom(type)) {
            result = new ServletEngineFileManager(loadServletContainerExecutor(0, extensionContext));
        } else {
            result = loadPersistentTestContext(extensionContext).getUtil();
        }
        return result;
    }

    @Override
    public void afterAll(ExtensionContext extensionContext) throws Exception
    {
        // If the current tests has parents and one of them has the @UITest annotation, it means the containers should
        // be stopped by the parent having the annotation.
        if (hasParentTestContainingUITestAnnotation(extensionContext)) {
            return;
        }

        PersistentTestContext testContext = loadPersistentTestContext(extensionContext);

        if (testContext != null) {
            // End the wcag validation process.
            testContext.getUtil().getWCAGUtils().endWCAGValidation();
        }

        TestConfiguration testConfiguration = loadTestConfiguration(extensionContext);

        // Check if we should keep XWiki running for manual inspection.
        if (Boolean.getBoolean(KEEP_RUNNING_PROPERTY)
            && !testConfiguration.getServletEngine().equals(ServletEngine.EXTERNAL)) {
            XWikiExecutor executor = DockerTestUtils.getCurrentXWikiExecutor(extensionContext);
            String url = executor.getHttpClientBaseURL();

            LOGGER.info("XWiki is kept running for manual inspection ([{}]=[{}]).", KEEP_RUNNING_PROPERTY, true);
            LOGGER.info("Access XWiki at: [{}]", url);
            if (testConfiguration.getInstanceDirectory() == null) {
                LOGGER.info("You can log in as [{}] with password [{}]", SUPERADMIN, SUPERADMIN_PASSWORD);
            } else {
                // The test framework doesn't configure an XWiki instance prepared outside of it.
                LOGGER.info("You can log in with the users of the XWiki instance prepared in [{}]",
                    testConfiguration.getInstanceDirectory());
            }

            // Wait for the user to create the file "stop.txt" in the current directory.
            Path target = Paths.get("").toAbsolutePath().normalize().resolve(STOP_FILENAME);
            LOGGER.info("Create a file [{}] to stop XWiki.", target);

            // Wait for the user to create the file.
            StopFileWatcher.waitForFileAndDeleteIfEmpty(target);
        }

        if (testContext != null) {
            // Shutdown the test context
            shutdownPersistentTestContext(testContext);
        }

        // Only stop DB and Servlet Engine if we have started them
        if (!testConfiguration.getServletEngine().equals(ServletEngine.EXTERNAL)) {
            // Stop the Servlet Engine
            LOGGER.info("(*) Stopping Servlet container(s) [{}]...", testConfiguration.getServletEngine());
            stopServletEngines(extensionContext);

            // Stop the Blob Store
            stopBlobStore(testConfiguration, extensionContext);

            // Stop the Solr instance
            stopSolr(testConfiguration, extensionContext);

            // Stop the DB
            stopDatabase(testConfiguration, extensionContext);
        }
    }

    private BrowserWebDriverContainer startBrowser(TestConfiguration testConfiguration,
        ExtensionContext extensionContext) throws Exception
    {
        BrowserContainerExecutor browserContainerExecutor = new BrowserContainerExecutor(testConfiguration);
        BrowserWebDriverContainer<?> webDriverContainer = browserContainerExecutor.start();

        // Store it so that we can retrieve it later on.
        // Note that we don't need to stop it as this is taken care of by TestContainers
        saveBrowserWebDriverContainer(extensionContext, webDriverContainer);

        // Construct the XWikiWebDriver instance and save it in case it needs to be injected as a test method parameter.
        XWikiWebDriver xwikiWebDriver = new XWikiWebDriver(webDriverContainer.getWebDriver());
        saveXWikiWebDriver(extensionContext, xwikiWebDriver);

        // Initialize the test context
        LOGGER.info("(*) Initialize Test Context...");
        PersistentTestContext testContext =
            new PersistentTestContext(DockerTestUtils.getXWikiExecutors(extensionContext), xwikiWebDriver);
        TestFrameworkInitializer.initialize(testContext);
        savePersistentTestContext(extensionContext, testContext);

        // Setup the wcag validation context.
        testContext.getUtil().getWCAGUtils().setupWCAGValidation(
            testConfiguration.isWCAG(),
            extensionContext.getTestClass().get().getName(),
            testConfiguration.shouldWCAGStopOnError());

        // Display logs after the container has been started so that we can see problems happening in the containers
        followOutput(webDriverContainer, getClass());

        // Cache the initial CSRF token since that token needs to be passed to all forms (this is done automatically
        // in TestUtils), including the login form. Whenever a new user logs in we need to recache.
        // Note that this requires a running XWiki instance.
        testContext.getUtil().recacheSecretToken();

        return webDriverContainer;
    }

    private void generateTestExtensionRepository(TestConfiguration testConfiguration) throws Exception
    {
        if (testConfiguration.isTestExtensionRepository()) {
            LOGGER.info("(*) Generating the extension repository of the test...");
            TestExtensionRepository.generate(testConfiguration);
        }
    }

    private void startDatabase(TestConfiguration testConfiguration, MavenResolver mavenResolver,
        ExtensionContext extensionContext) throws Exception
    {
        LOGGER.info("(*) Starting database [{}]...", testConfiguration.getDatabase());
        DatabaseContainerExecutor executor = new DatabaseContainerExecutor();
        // Keep the executor to stop its container once the test class is finished.
        DockerTestUtils.getStore(extensionContext).put(DatabaseContainerExecutor.class, executor);
        executor.start(testConfiguration, mavenResolver);
    }

    private void stopDatabase(TestConfiguration testConfiguration, ExtensionContext extensionContext)
    {
        DatabaseContainerExecutor executor = DockerTestUtils.getStore(extensionContext)
            .get(DatabaseContainerExecutor.class, DatabaseContainerExecutor.class);
        if (executor != null) {
            LOGGER.info("(*) Stopping database [{}]...", testConfiguration.getDatabase());
            executor.stop(testConfiguration);
        }
    }

    private void startBlobStore(TestConfiguration testConfiguration, ExtensionContext extensionContext)
        throws Exception
    {
        if (testConfiguration.getBlobStore() != null) {
            LOGGER.info("(*) Starting blob store [{}]...", testConfiguration.getBlobStore());

            BlobStoreContainerExecutor executor = new BlobStoreContainerExecutor();
            // Keep the executor to stop its container once the test class is finished.
            DockerTestUtils.getStore(extensionContext).put(BlobStoreContainerExecutor.class, executor);
            executor.start(testConfiguration);
        }
    }

    private void stopBlobStore(TestConfiguration testConfiguration, ExtensionContext extensionContext)
    {
        BlobStoreContainerExecutor executor = DockerTestUtils.getStore(extensionContext)
            .get(BlobStoreContainerExecutor.class, BlobStoreContainerExecutor.class);
        if (executor != null) {
            LOGGER.info("(*) Stopping blob store [{}]...", testConfiguration.getBlobStore());
            executor.stop(testConfiguration);
        }
    }

    private void startSolr(TestConfiguration testConfiguration, MavenResolver mavenResolver,
        ExtensionContext extensionContext) throws Exception
    {
        if (testConfiguration.getSolrMode() != null) {
            LOGGER.info("(*) Starting Solr [{}]...", testConfiguration.getSolrMode());

            SolrContainerExecutor executor = new SolrContainerExecutor();
            // Keep the executor to stop its container once the test class is finished.
            DockerTestUtils.getStore(extensionContext).put(SolrContainerExecutor.class, executor);
            executor.start(testConfiguration, mavenResolver);
        }
    }

    private void stopSolr(TestConfiguration testConfiguration, ExtensionContext extensionContext)
    {
        SolrContainerExecutor executor =
            DockerTestUtils.getStore(extensionContext).get(SolrContainerExecutor.class, SolrContainerExecutor.class);
        if (executor != null) {
            LOGGER.info("(*) Stopping Solr [{}]...", testConfiguration.getSolrMode());
            executor.stop(testConfiguration);
        }
    }

    private ServletContainerExecutor getServletContainerExecutor(int index, TestConfiguration testConfiguration,
        ArtifactResolver artifactResolver, MavenResolver mavenResolver, RepositoryResolver repositoryResolver,
        ExtensionContext extensionContext)
    {
        ServletContainerExecutor executor = loadServletContainerExecutor(index, extensionContext);
        if (executor == null) {
            executor = new ServletContainerExecutor(index, testConfiguration, artifactResolver, mavenResolver,
                repositoryResolver);
            addServletContainerExecutor(extensionContext, executor);
        }
        return executor;
    }

    private void stopServletEngines(ExtensionContext extensionContext)
    {
        List<ServletContainerExecutor> executors = loadServletContainerExecutors(extensionContext);
        if (executors != null) {
            for (ServletContainerExecutor executor : executors) {
                try {
                    executor.stop();
                } catch (Exception e) {
                    LOGGER.error("Failed to stop servlet container executor [{}]", executor, e);
                }
            }
        }
    }

    private void provisionExtensions(ArtifactResolver artifactResolver, MavenResolver mavenResolver,
        ExtensionContext context) throws Exception
    {
        LOGGER.info("(*) Provision extensions for test...");

        // Initialize an extension installer
        ExtensionInstaller extensionInstaller = new ExtensionInstaller(context, artifactResolver, mavenResolver);
        DockerTestUtils.setExtensionInstaller(context, extensionInstaller);

        // Install extensions in the running XWiki
        extensionInstaller.installExtensions(SUPERADMIN, SUPERADMIN_PASSWORD, SUPERADMIN);
    }

    private void saveScreenshotAndVideo(ExtensionContext extensionContext)
    {
        // Take screenshot
        takeScreenshot(extensionContext, loadTestConfiguration(extensionContext), loadXWikiWebDriver(extensionContext));

        // Save the video
        saveVideo(extensionContext);
    }

    private void saveVideo(ExtensionContext extensionContext)
    {
        TestConfiguration testConfiguration = loadTestConfiguration(extensionContext);
        if (testConfiguration.vnc()) {
            VncRecordingContainer vnc = loadVNC(extensionContext);
            File recordingFile = getResultFileLocation("flv", testConfiguration, extensionContext);
            vnc.saveRecordingToFile(recordingFile);
            LOGGER.info("VNC recording of test has been saved to [{}]", recordingFile);
        }
    }

    private void displayAgentName()
    {
        String agentName = getAgentName();
        if (agentName != null) {
            LOGGER.info("Jenkins Agent: [{}]", agentName);
        }
    }

    private void raiseException(Exception e)
    {
        String extraMessage = getAgentName() == null ? "" : String.format(" on agent [%s]", getAgentName());
        throw new RuntimeException(
            String.format("Error setting up the XWiki testing environment%s", extraMessage), e);
    }
}
