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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.test.docker.junit5.servletengine.ServletEngine;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link ServletContainerExecutor}.
 *
 * @version $Id$
 */
class ServletContainerExecutorTest
{
    @ParameterizedTest
    @CsvSource({
        "TOMCAT,,,latest",
        "TOMCAT,,25,jre25",
        "JETTY,,25,jdk25",
        "TOMCAT,latest,25,jre25",
        "TOMCAT,11-jdk25,,11-jdk25",
        "TOMCAT,11,21,11-jdk21",
        "TOMCAT,11-jdk25,21,11-jdk21",
        "TOMCAT,11-jre25,21,11-jre21",
        "TOMCAT,11-jdk25-temurin,21,11-jdk21-temurin",
        "JETTY,12.0-jdk21,25,12.0-jdk25"
    })
    void getDockerImageTag(ServletEngine servletEngine, String tag, String javaVersion, String expected)
    {
        assertEquals(expected, ServletContainerExecutor.getDockerImageTag(servletEngine, tag, javaVersion));
    }
}
