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
package org.xwiki.test.integration.maven;

import java.util.List;

import org.apache.maven.model.Model;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link MavenResolver}.
 *
 * @version $Id$
 */
class MavenResolverTest
{
    private final MavenResolver resolver = new MavenResolver(List.of(), null, null);

    @Test
    void getDefaultVersionOnABranchWithItsOwnVersion()
    {
        Model model = new Model();
        model.setVersion("19.0.0-feature-deploy-foo-SNAPSHOT");
        model.addProperty("commons.version", "19.0.0-SNAPSHOT");
        model.addProperty("rendering.version", "19.0.1-SNAPSHOT");

        assertEquals("19.0.0-SNAPSHOT", this.resolver.getDefaultVersion("org.xwiki.commons", model));
        assertEquals("19.0.1-SNAPSHOT", this.resolver.getDefaultVersion("org.xwiki.rendering", model));
        assertEquals("19.0.0-feature-deploy-foo-SNAPSHOT",
            this.resolver.getDefaultVersion("org.xwiki.platform", model));
    }

    @Test
    void getDefaultVersionInAnExtensionWithItsOwnVersion()
    {
        Model model = new Model();
        model.setVersion("2.3.1-SNAPSHOT");
        model.addProperty("commons.version", "18.10.0");
        model.addProperty("rendering.version", "18.10.0");
        model.addProperty("platform.version", "18.10.0");

        assertEquals("18.10.0", this.resolver.getDefaultVersion("org.xwiki.commons", model));
        assertEquals("18.10.0", this.resolver.getDefaultVersion("org.xwiki.rendering", model));
        assertEquals("18.10.0", this.resolver.getDefaultVersion("org.xwiki.platform", model));
        assertEquals("2.3.1-SNAPSHOT", this.resolver.getDefaultVersion("org.xwiki.contrib", model));
    }

    @Test
    void getDefaultVersionWithoutVersionProperties()
    {
        Model model = new Model();
        model.setVersion("1.0");

        assertEquals("1.0", this.resolver.getDefaultVersion("org.xwiki.commons", model));
        assertEquals("1.0", this.resolver.getDefaultVersion("org.xwiki.rendering", model));
        assertEquals("1.0", this.resolver.getDefaultVersion("org.xwiki.platform", model));
    }
}
