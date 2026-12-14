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
package org.xwiki.test.page.accessibility;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests of the way {@link AxeBridgeEnvironment} locates the Node.js executable and the bridge script.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
@ExtendWith(XWikiTempDirExtension.class)
class AxeBridgeEnvironmentTest
{
    private static final String NODE_BINARY_PROPERTY = "xwiki.testPage.wcag.nodeBinary";

    private static final String LOCAL_REPOSITORY_PROPERTY = "maven.repo.local";

    private static final String USER_DIR_PROPERTY = "user.dir";

    @XWikiTempDir
    private File tmpDir;

    private final Map<String, String> savedProperties = new HashMap<>();

    @BeforeEach
    void setUp()
    {
        for (String property : List.of(NODE_BINARY_PROPERTY, LOCAL_REPOSITORY_PROPERTY, USER_DIR_PROPERTY)) {
            this.savedProperties.put(property, System.getProperty(property));
        }
    }

    @AfterEach
    void tearDown()
    {
        // Restore the properties as they were, other tests of the JVM may depend on them.
        this.savedProperties.forEach((property, value) -> {
            if (value == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, value);
            }
        });
    }

    @Test
    void failWhenNodeBinaryIsNotExecutable()
    {
        System.setProperty(NODE_BINARY_PROPERTY, new File(this.tmpDir, "no-node").getPath());

        IOException error = assertThrows(IOException.class, AxeBridgeEnvironment::resolve);

        assertTrue(error.getMessage().contains(NODE_BINARY_PROPERTY), error.getMessage());
    }

    @Test
    void extractNodeFromLocalRepository() throws Exception
    {
        String platform = AxeBridgeEnvironment.getPlatform();
        // The Windows archives are zip files, and the Node.js executable stays at their root.
        assumeTrue(platform != null && !platform.startsWith("win"));
        String version = AxeBridgeEnvironment.readNodeVersion();

        Path repository = this.tmpDir.toPath().resolve("repository");
        Path archive = repository.resolve(Path.of("com", "github", "eirslett", "node", version,
            String.format("node-%s-%s.tar.gz", version, platform)));
        String nodeContent = "#!/bin/sh\necho fake node\n";
        createTarGz(archive, String.format("node-v%s-%s/bin/node", version, platform), nodeContent);
        Path module = this.tmpDir.toPath().resolve("module");
        // The property, when set for the build, takes precedence over the local repository.
        System.clearProperty(NODE_BINARY_PROPERTY);
        System.setProperty(LOCAL_REPOSITORY_PROPERTY, repository.toString());
        System.setProperty(USER_DIR_PROPERTY, module.toString());

        AxeBridgeEnvironment environment = AxeBridgeEnvironment.resolve();

        Path expectedNode = module.resolve(Path.of("target", "wcag-node",
            String.format("node-v%s-%s", version, platform), "node"));
        assertEquals(expectedNode, environment.node());
        assertTrue(Files.isExecutable(expectedNode));
        assertEquals(nodeContent, Files.readString(expectedNode));
        // The bundled script is extracted next to Node.js, along with the jsdom files it reads next to it.
        assertEquals(module.resolve(Path.of("target", "wcag-node", "bridge", "axe-bridge.cjs")), environment.script());
        assertTrue(Files.isRegularFile(environment.script()));
        assertTrue(Files.isRegularFile(environment.script().resolveSibling("default-stylesheet.css")));
        assertTrue(Files.isRegularFile(environment.script().resolveSibling("xhr-sync-worker.js")));

        // Later runs reuse the extracted executable, even without the archive.
        Files.delete(archive);
        assertEquals(expectedNode, AxeBridgeEnvironment.resolve().node());
    }

    private static void createTarGz(Path archive, String entryName, String content) throws IOException
    {
        Files.createDirectories(archive.getParent());
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        try (OutputStream file = Files.newOutputStream(archive);
            TarArchiveOutputStream tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(file))) {
            TarArchiveEntry entry = new TarArchiveEntry(entryName);
            entry.setSize(bytes.length);
            tar.putArchiveEntry(entry);
            tar.write(bytes);
            tar.closeArchiveEntry();
        }
    }
}
