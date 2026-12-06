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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.test.docker.internal.junit5.UITestTestConfigurationResolver;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.UITest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link JettyStandaloneExecutor} and for the Jetty standalone part of {@link ServletContainerExecutor}.
 *
 * @version $Id$
 */
class JettyStandaloneExecutorTest
{
    @UITest
    class DefaultAnnotation
    {
    }

    private TestConfiguration configuration;

    @BeforeEach
    void setUp()
    {
        System.clearProperty("xwiki.test.ui.instanceDirectory");
        System.clearProperty("xwiki.test.ui.servletEngine");
        this.configuration =
            new UITestTestConfigurationResolver().resolve(DefaultAnnotation.class.getAnnotation(UITest.class));
    }

    @Test
    void getWARDirectory()
    {
        // The test framework builds the WAR in its own Jetty packaging, in the output directory of the test.
        File expected = new File(this.configuration.getOutputDirectory(), "jetty/webapps/xwiki").getAbsoluteFile();
        assertEquals(expected, new JettyStandaloneExecutor(0, this.configuration, null, null).getWARDirectory()
            .getAbsoluteFile());
        assertEquals(expected, new ServletContainerExecutor(0, this.configuration, null, null, null).getWARDirectory());
    }

    @Test
    void getWARDirectoryWhenInstanceDirectory()
    {
        // A prepared XWiki instance is started from where it has been prepared.
        this.configuration.setInstanceDirectory("target/prepared");

        File expected = new File("target/prepared/webapps/xwiki").getAbsoluteFile();
        assertEquals(expected, new JettyStandaloneExecutor(0, this.configuration, null, null).getWARDirectory());
        assertEquals(expected, new ServletContainerExecutor(0, this.configuration, null, null, null).getWARDirectory());
    }
}
