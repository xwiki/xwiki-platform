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

import org.xwiki.test.docker.junit5.DockerTestException;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;

/**
 * Verifies that a test configuration asking to start an XWiki instance prepared outside of the test framework (see
 * {@link TestConfiguration#getInstanceDirectory()}) can be honored, so that the test fails with a clear message before
 * anything is started rather than with an obscure error later on.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
public final class InstanceDirectoryValidator
{
    private InstanceDirectoryValidator()
    {
        // Utility class
    }

    /**
     * @param testConfiguration the test configuration to verify
     * @throws DockerTestException if an instance directory is configured but the configuration cannot start it
     */
    public static void validate(TestConfiguration testConfiguration) throws DockerTestException
    {
        String instanceDirectory = testConfiguration.getInstanceDirectory();
        if (instanceDirectory == null) {
            return;
        }

        // The prepared instance is started with its own start script, which only the Jetty standalone engine uses:
        // the other engines deploy the WAR built by the test framework in a container.
        if (testConfiguration.getServletEngine() != ServletEngine.JETTY_STANDALONE) {
            throw newException(instanceDirectory, String.format("the servlet engine is [%s] instead of [%s]",
                testConfiguration.getServletEngine(), ServletEngine.JETTY_STANDALONE));
        }

        // A single directory holds a single instance, with its own data.
        if (testConfiguration.isCluster()) {
            throw newException(instanceDirectory, String.format("[%s] XWiki instances are configured instead of 1",
                testConfiguration.getXWikiInstances().value()));
        }

        // No database container is started: the prepared instance must hold its database itself.
        if (!testConfiguration.isDatabaseEmbedded()) {
            throw newException(instanceDirectory, String.format("the database is [%s] instead of [%s]",
                testConfiguration.getDatabase(), Database.HSQLDB));
        }

        if (!new File(instanceDirectory).isDirectory()) {
            throw newException(instanceDirectory, "it isn't an existing directory");
        }
    }

    private static DockerTestException newException(String instanceDirectory, String reason)
    {
        return new DockerTestException(
            String.format("Cannot start the XWiki instance prepared in [%s] since %s.", instanceDirectory, reason));
    }
}
