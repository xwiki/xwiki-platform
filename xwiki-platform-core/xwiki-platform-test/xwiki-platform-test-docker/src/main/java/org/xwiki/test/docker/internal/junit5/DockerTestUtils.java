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

import java.io.EOFException;
import java.io.File;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.FrameConsumerResultCallback;
import org.testcontainers.containers.output.OutputFrame;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.utility.DockerLoggerFactory;
import org.testcontainers.utility.ResourceReaper;
import org.xwiki.component.embed.EmbeddableComponentManager;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.extension.test.junit5.ExtensionTestUtils;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.integration.XWikiExecutor;
import org.xwiki.test.ui.PersistentTestContext;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.LogContainerCmd;
import com.github.dockerjava.api.command.SyncDockerCmd;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Container;

import ch.qos.logback.classic.Level;

import static org.testcontainers.containers.output.OutputFrame.OutputType.STDERR;
import static org.testcontainers.containers.output.OutputFrame.OutputType.STDOUT;

/**
 * Utility methods for setting up the test framework.
 *
 * @version $Id$
 * @since 10.10RC1
 */
public final class DockerTestUtils
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DockerTestUtils.class);

    private static final boolean IN_A_CONTAINER = new File("/.dockerenv").exists();

    private static final String DEFAULT = "default";

    private static final char DASH = '-';

    private static final Pattern REPETITION_PATTERN = Pattern.compile("\\[test-template-invocation:#(.*)\\]");

    /**
     * How often to pull the images that we don't build ourselves, in milliseconds (once a day, to avoid the pull rate
     * limit of dockerhub).
     */
    static final long PULL_INTERVAL = 1000L * 60L * 60L * 24L;

    private static List<String> pulledImages = new ArrayList<>();

    private static final ExtensionContext.Namespace NAMESPACE =
        ExtensionContext.Namespace.create(XWikiDockerExtension.class);

    private DockerTestUtils()
    {
        // Prevents instantiation.
    }

    /**
     * Start following a docker container's logs from the moment this API is called.
     *
     * @param container the container for which to follow the logs
     * @param loggingClass the SLF4J logging class to use for logging
     */
    public static void followOutput(GenericContainer<?> container, Class<?> loggingClass)
    {
        LogContainerCmd cmd =
            container.getDockerClient().logContainerCmd(container.getContainerId()).withFollowStream(true).withTail(0);

        FrameConsumerResultCallback callback = new FrameConsumerResultCallback();
        Consumer<OutputFrame> consumer = new Slf4jLogConsumer(LoggerFactory.getLogger(loggingClass));
        callback.addConsumer(STDOUT, consumer);
        cmd.withStdOut(true);
        callback.addConsumer(STDERR, consumer);
        cmd.withStdErr(true);

        cmd.exec(callback);
    }

    /**
     * Captures a screenshot of the browser window.
     *
     * @param extensionContext the test context from which to extract the failing test name
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @param driver the Selenium Web Driver instance to use to take the screenshot
     */
    public static void takeScreenshot(ExtensionContext extensionContext, TestConfiguration testConfiguration,
        WebDriver driver)
    {
        if (!(driver instanceof TakesScreenshot)) {
            LOGGER.warn("The WebDriver that is currently used doesn't support taking screenshots.");
            return;
        }

        String testName = extensionContext.getTestMethod().get().getName();

        try {
            File sourceFile = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE);
            File screenshotFile = DockerTestUtils.getResultFileLocation("png", testConfiguration, extensionContext);
            screenshotFile.getParentFile().mkdirs();
            FileUtils.copyFile(sourceFile, screenshotFile);
            LOGGER.info("Screenshot for test [{}] saved at [{}].", testName, screenshotFile.getAbsolutePath());
        } catch (Exception e) {
            LOGGER.error("Failed to take screenshot for test [{}].", testName, e);
        }
    }

    /**
     * @param container the container to start
     * @param testConfiguration the configuration to build (database, debug mode, etc). Used to verify if we're online
     *            to pull the image
     * @throws Exception if the container fails to start
     */
    public static void startContainer(GenericContainer<?> container, TestConfiguration testConfiguration)
        throws Exception
    {
        // Get the latest image in case the tag has been updated on dockerhub.
        String dockerImageName = container.getDockerImageName();

        // Pull the selenium FF and Chrome docker images at most once a day, since the pull policy set below doesn't
        // apply to them. Remove once https://github.com/testcontainers/testcontainers-java/issues/4608 is fixed
        BrowserTestUtils.pullBrowserImages(container, testConfiguration);

        // Don't pull if:
        // - we're offline
        // - we've already pulled this image in this test run
        // - the container corresponds to an image that's been dynamically built by the test and thus that doesn't
        // exists on dockerhub.
        if (!testConfiguration.isOffline() && !pulledImages.contains(dockerImageName)
            && !(container instanceof XWikiLocalGenericContainer)) {
            // Pull images once every day (to avoid the 200 pull rate limit of dockerhub when authenticated).
            container.withImagePullPolicy(new DurationImagePullPolicy(PULL_INTERVAL));
            pulledImages.add(dockerImageName);
        }

        // Get container debug logs to try to diagnose container failing errors
        //
        // TODO: We should only log this in debug mode normally but because of
        // https://github.com/testcontainers/testcontainers-java/issues/2483 we want to see the retry debug message
        // from TC so that when the container fails to start on the first try but succeed on the following tries, we
        // can know that the displayed stack trace is not a sign of a problem and should be ignored.
        if (testConfiguration.isVerbose()) {
            setLogbackLoggerLevel(DockerLoggerFactory.getLogger(container.getDockerImageName()).getName(), Level.DEBUG);
        }

        // Try to work around the following issue: https://github.com/testcontainers/testcontainers-java/issues/2208
        try {
            startContainerInternal(container, testConfiguration);
        } catch (Exception e) {
            if (ExceptionUtils.getRootCause(e) instanceof EOFException) {
                // Retry once after waiting 5 seconds to increase the odds ;)
                LOGGER.info("Error starting docker container [{}]. Retrying once", container.getDockerImageName(), e);
                Thread.sleep(5000L);
                startContainerInternal(container, testConfiguration);
            } else {
                throw new Exception(String.format("Failed to start container from image [%s], on agent [%s]",
                    dockerImageName, getAgentName()), e);
            }
        }
    }

    private static void startContainerInternal(GenericContainer<?> container, TestConfiguration testConfiguration)
    {
        // Try to debug a timeout error starting BrowserWebDriverContainer:
        // ...
        // Caused by: org.testcontainers.containers.ContainerLaunchException: Container startup failed
        // ...
        // Caused by: org.rnorth.ducttape.RetryCountExceededException: Retry limit hit with exception
        // ...
        // Caused by: org.testcontainers.containers.ContainerLaunchException: Could not create/start container
        // ...
        // Caused by: org.rnorth.ducttape.TimeoutException: org.rnorth.ducttape.TimeoutException: java.util
        // .concurrent.TimeoutException
        // ...
        // Caused by: org.rnorth.ducttape.TimeoutException: java.util.concurrent.TimeoutException
        // ...
        // Caused by: java.util.concurrent.TimeoutException
        // ...
        // We noticed that several BrowserWebDriverContainer are started when it fails and we need to find out which
        // code starts them.
        if (testConfiguration.isVerbose()) {
            LOGGER.info("XWiki starting container type/image: [{}]/[{}]", container.getClass().getName(),
                container.getDockerImageName());
        }
        container.start();
    }

    /**
     * @param loggingContextName the logger's context (i.e. name) for which to set the level
     * @param loggingLevel the level to set
     */
    public static void setLogbackLoggerLevel(String loggingContextName, Level loggingLevel)
    {
        ch.qos.logback.classic.Logger logger =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(loggingContextName);
        logger.setLevel(loggingLevel);
    }

    /**
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @return the directory where screenshots and video should be saved
     */
    public static File getScreenshotsDirectory(TestConfiguration testConfiguration)
    {
        // Save screenshots and videos directly under the Maven build directory (and not under the
        // configuration-specific output directory returned by getOutputDirectory()) so that they always end up in
        // "<maven.build.dir>/screenshots". This keeps a stable, predictable location for the CI pipeline that attaches
        // them to failing tests. The configuration name is still part of the file name (see getResultFileLocation()) so
        // that artifacts stay unique when Jenkins flattens them during archiving.
        File directory = new File(String.format("%s/screenshots", testConfiguration.getMavenBuildDirectory()));
        directory.mkdirs();
        return directory;
    }

    /**
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @return the string representation identifying the current configuration
     */
    public static String getTestConfigurationName(TestConfiguration testConfiguration)
    {
        StringBuilder builder = new StringBuilder();
        builder.append(testConfiguration.getDatabase().name());
        builder.append(DASH);
        builder.append(testConfiguration.getDatabaseTag() != null ? testConfiguration.getDatabaseTag() : DEFAULT);
        builder.append(DASH);
        builder.append(
            testConfiguration.getJDBCDriverVersion() != null ? testConfiguration.getJDBCDriverVersion() : DEFAULT);
        builder.append(DASH);
        builder.append(testConfiguration.getServletEngine().name());
        builder.append(DASH);
        builder.append(
            testConfiguration.getServletEngineTag() != null ? testConfiguration.getServletEngineTag() : DEFAULT);
        if (testConfiguration.getJavaVersion() != null) {
            builder.append("-java").append(testConfiguration.getJavaVersion());
        }
        builder.append(DASH);
        builder.append(testConfiguration.getBrowser().name());
        return builder.toString().toLowerCase();
    }

    /**
     * @param fileSuffix the suffix of the file to create
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @param extensionContext the test execution context from which to extract the test class and test name used to
     *            compute the name of the new file
     * @return the file object in which to save a result
     */
    public static File getResultFileLocation(String fileSuffix, TestConfiguration testConfiguration,
        ExtensionContext extensionContext)
    {
        // Note: There's currently a limitation in Jenkins when archiving artifacts: they are copied without caring
        // about their locations. And since we run the same test several times but with different configurations,
        // the test name is not enough to uniquely point to a given test in a given configuration. Thus we also
        // need to prefix the file name with the configuration name so that artifacts stay unique across
        // configurations once Jenkins has flattened them.
        File newDir = DockerTestUtils.getScreenshotsDirectory(testConfiguration);
        // Tests could be repeated and if they are we need to compute a file name that takes into account the repetition
        // There seems to be no easy way to get them right now, see https://github.com/junit-team/junit5/issues/1884
        // Thus we currently extract the repetition index from the display name which is like:
        // ...[test-template-invocation:#2]
        String repetitionIndex = getRepetitionIndex(extensionContext);
        return new File(newDir,
            String.format("%s-%s-%s%s.%s", DockerTestUtils.getTestConfigurationName(testConfiguration),
                extensionContext.getRequiredTestClass().getName(), extensionContext.getRequiredTestMethod().getName(),
                repetitionIndex, fileSuffix));
    }

    /**
     * @return true if the test framework is running inside a Docker container (DOOD pattern)
     * @since 11.3RC1
     */
    public static boolean isInAContainer()
    {
        return IN_A_CONTAINER;
    }

    /**
     * @return true if the test framework is executing locally on developer's machines
     * @since 11.3RC1
     */
    public static boolean isLocal()
    {
        return !DockerTestUtils.isInAContainer();
    }

    private static String getRepetitionIndex(ExtensionContext extensionContext)
    {
        String repetitionIndex;
        Matcher matcher = REPETITION_PATTERN.matcher(extensionContext.getUniqueId());
        if (matcher.find()) {
            repetitionIndex = matcher.group(1);
        } else {
            repetitionIndex = "";
        }
        return repetitionIndex;
    }

    /**
     * @return the current host name
     * @since 11.9RC1
     */
    public static String getHostName()
    {
        String hostname;
        try {
            InetAddress ip = InetAddress.getLocalHost();
            hostname = ip.getHostName();
        } catch (Exception e) {
            LOGGER.warn("Failed to get hostname", e);
            hostname = "Unknown";
        }
        return hostname;
    }

    /**
     * @return the CI agent on which the test is executing
     * @since 12.5RC1
     */
    public static String getAgentName()
    {
        return System.getProperty("jenkinsAgentName");
    }

    /**
     * Each top level test class has its own store, shared with its nested test classes and its test methods. This
     * allows several top level test classes to be executed in the same JVM, each with its own XWiki instances,
     * browser, etc.
     *
     * @param context the context where to find the store
     * @return the store of the top level test class of the passed context (or the store of the root context when the
     *     passed context is the root context)
     * @since 14.5
     */
    public static ExtensionContext.Store getStore(ExtensionContext context)
    {
        ExtensionContext topLevelContext = context;
        while (topLevelContext.getParent().flatMap(ExtensionContext::getParent).isPresent()) {
            topLevelContext = topLevelContext.getParent().get();
        }
        return topLevelContext.getStore(NAMESPACE);
    }

    /**
     * @param context the context where to find the store
     * @param xwikiExecutor the current {@link XWikiExecutor}
     * @since 18.3.0RC1
     */
    public static void addXWikiExecutor(ExtensionContext context, XWikiExecutor xwikiExecutor)
    {
        List<XWikiExecutor> executors = getXWikiExecutors(context);

        if (executors == null) {
            executors = new ArrayList<>();
            ExtensionContext.Store store = DockerTestUtils.getStore(context);
            store.put(XWikiExecutor.class, executors);
        }

        executors.add(xwikiExecutor);
    }

    /**
     * @param context the context where to find the store
     * @return the executors
     * @since 18.3.0RC1
     */
    public static List<XWikiExecutor> getXWikiExecutors(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        return store.get(XWikiExecutor.class, List.class);
    }

    /**
     * @param index the index of the {@link XWikiExecutor}
     * @param context the context where to find the store
     * @return the requested {@link XWikiExecutor}
     * @since 18.3.0RC1
     */
    public static XWikiExecutor getXWikiExecutor(int index, ExtensionContext context)
    {
        return getXWikiExecutors(context).get(index);
    }

    /**
     * @param context the context where to find the store
     * @return the current {@link XWikiExecutor}
     * @since 18.3.0RC1
     */
    public static XWikiExecutor getCurrentXWikiExecutor(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        int index = store.getOrDefault("executor.current", Integer.class, 0);

        return getXWikiExecutor(index, context);
    }

    /**
     * @param index the index of the {@link XWikiExecutor} to set as current
     * @param context the context where to find the store
     * @since 18.3.0RC1
     */
    public static void setCurrentXWikiExecutor(int index, ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        store.put("executor.current", index);
    }

    /**
     * @param context the context where to find the store
     * @return the helper to create wikis
     * @since 14.5
     */
    public static WikiCreator getWikiCreator(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);

        WikiCreator creator = store.get(WikiCreator.class, WikiCreator.class);

        if (creator == null) {
            creator = new WikiCreator(context);
            store.put(WikiCreator.class, creator);
        }

        return creator;
    }

    /**
     * @param context the context where to find the store
     * @return the component manager
     * @since 14.5
     */
    public static ComponentManager getComponentManager(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);

        EmbeddableComponentManager componentManager =
            store.get(EmbeddableComponentManager.class, EmbeddableComponentManager.class);

        if (componentManager == null) {
            // Initialize XWiki Component system
            componentManager = new EmbeddableComponentManager();
            componentManager.initialize(Thread.currentThread().getContextClassLoader());
            store.put(EmbeddableComponentManager.class, componentManager);
        }

        return componentManager;
    }

    /**
     * @param context the context where to find the store
     * @return the component manager
     * @since 18.3.0RC1
     */
    public static ExtensionTestUtils getExtensionTestUtils(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);

        ExtensionTestUtils extensionUtils = store.get(ExtensionTestUtils.class, ExtensionTestUtils.class);

        if (extensionUtils == null) {
            extensionUtils = new ExtensionTestUtils(getPersistentTestContext(context).getUtil());
            store.put(ExtensionTestUtils.class, extensionUtils);
        }

        return extensionUtils;
    }

    /**
     * @param context the context where to find the store
     * @return the component manager
     * @since 18.3.0RC1
     */
    public static PersistentTestContext getPersistentTestContext(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);

        return store.get(PersistentTestContext.class, PersistentTestContext.class);
    }

    /**
     * @param context the context where to find the store
     * @return the helper to install extensions
     * @since 14.5
     */
    public static ExtensionInstaller getExtensionInstaller(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);

        return store.get(ExtensionInstaller.class, ExtensionInstaller.class);
    }

    /**
     * @param context the context where to find the store
     * @param installer the helper to install extensions
     * @since 14.5
     */
    public static void setExtensionInstaller(ExtensionContext context, ExtensionInstaller installer)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        store.put(ExtensionInstaller.class, installer);
    }

    /**
     * @param context the context where to find the store
     * @param configuration the test configuration
     */
    public static void setTestConfiguration(ExtensionContext context, TestConfiguration configuration)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        store.put(TestConfiguration.class, configuration);
    }

    /**
     * @param context the context where to find the store
     * @return the test configuration
     */
    public static TestConfiguration getTestConfiguration(ExtensionContext context)
    {
        ExtensionContext.Store store = DockerTestUtils.getStore(context);
        return store.get(TestConfiguration.class, TestConfiguration.class);
    }

    /**
     * This method is usually called before test execution in order to:
     * <ul>
     * <li>Cleanup the existing Docker containers with the specified labels (they might be from a previous test
     * execution)</li>
     * <li>Cleanup the future Docker containers with the specified labels, after the test execution.</li>
     * </ul>
     * 
     * @param labels the labels used to match the Docker containers to cleanup
     * @since 14.9
     */
    public static void cleanupContainersWithLabels(Map<String, String> labels)
    {
        // Cleanup the future Docker containers with the specified labels after the tests are executed.
        ResourceReaper.instance().registerLabelsFilterForCleanup(labels);

        // Cleanup the existing Docker containers with the specified labels.
        List<Container> containers = exec(DockerClientFactory.lazyClient().listContainersCmd().withLabelFilter(labels));
        containers.stream().map(Container::getId).forEach(DockerTestUtils::cleanupContainer);
    }

    private static void cleanupContainer(String containerId)
    {
        DockerClient dockerClient = DockerClientFactory.lazyClient();
        try {
            exec(dockerClient.removeContainerCmd(containerId).withForce(true).withRemoveVolumes(true));
        } catch (NotFoundException e) {
            // Do nothing (the container doesn't exist anymore).
        }
    }

    private static <T> T exec(SyncDockerCmd<T> command)
    {
        // Can't write simply try(command) because spoon complains about "Variable resource not allowed here for source
        // level below 9".
        try (SyncDockerCmd<T> cmd = command) {
            return cmd.exec();
        }
    }
}
