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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.test.docker.junit5.DockerTestException;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.XWikiInstances;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link InstanceDirectoryValidator}.
 *
 * @version $Id$
 */
@ExtendWith(XWikiTempDirExtension.class)
class InstanceDirectoryValidatorTest
{
    @UITest
    class DefaultAnnotation
    {
    }

    @UITest(xwikiInstances = @XWikiInstances(2))
    class ClusterAnnotation
    {
    }

    @XWikiTempDir
    private File instanceDirectory;

    private final UITestTestConfigurationResolver resolver = new UITestTestConfigurationResolver();

    @BeforeEach
    void setUp()
    {
        System.clearProperty("xwiki.test.ui.instanceDirectory");
        System.clearProperty("xwiki.test.ui.servletEngine");
        System.clearProperty("xwiki.test.ui.database");
    }

    @Test
    void validateWhenNoInstanceDirectory()
    {
        TestConfiguration configuration = resolve(DefaultAnnotation.class);
        // Nothing to verify: the test framework builds the instance itself, whatever the configuration.
        configuration.setServletEngine(ServletEngine.TOMCAT);

        assertDoesNotThrow(() -> InstanceDirectoryValidator.validate(configuration));
    }

    @Test
    void validateWhenSupported()
    {
        TestConfiguration configuration = resolveWithInstanceDirectory(DefaultAnnotation.class);

        assertDoesNotThrow(() -> InstanceDirectoryValidator.validate(configuration));
    }

    @Test
    void validateWhenNotJettyStandalone()
    {
        TestConfiguration configuration = resolveWithInstanceDirectory(DefaultAnnotation.class);
        configuration.setServletEngine(ServletEngine.TOMCAT);

        assertValidationError("the servlet engine is [TOMCAT] instead of [JETTY_STANDALONE]", configuration);
    }

    @Test
    void validateWhenCluster()
    {
        TestConfiguration configuration = resolveWithInstanceDirectory(ClusterAnnotation.class);

        assertValidationError("[2] XWiki instances are configured instead of 1", configuration);
    }

    @Test
    void validateWhenDatabaseNotEmbedded()
    {
        TestConfiguration configuration = resolveWithInstanceDirectory(DefaultAnnotation.class);
        configuration.setDatabase(Database.MYSQL);

        assertValidationError("the database is [MYSQL] instead of [HSQLDB]", configuration);
    }

    @Test
    void validateWhenDirectoryDoesNotExist()
    {
        TestConfiguration configuration = resolveWithInstanceDirectory(DefaultAnnotation.class);
        configuration.setInstanceDirectory(new File(this.instanceDirectory, "missing").getPath());

        assertValidationError("it isn't an existing directory", configuration);
    }

    private TestConfiguration resolve(Class<?> testClass)
    {
        return this.resolver.resolve(testClass.getAnnotation(UITest.class));
    }

    private TestConfiguration resolveWithInstanceDirectory(Class<?> testClass)
    {
        TestConfiguration configuration = resolve(testClass);
        configuration.setInstanceDirectory(this.instanceDirectory.getPath());
        return configuration;
    }

    private void assertValidationError(String expectedReason, TestConfiguration configuration)
    {
        Throwable exception =
            assertThrows(DockerTestException.class, () -> InstanceDirectoryValidator.validate(configuration));
        assertEquals(String.format("Cannot start the XWiki instance prepared in [%s] since %s.",
            configuration.getInstanceDirectory(), expectedReason), exception.getMessage());
    }
}
