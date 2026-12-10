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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.lang3.StringUtils;

/**
 * What the axe-core Node.js bridge needs to run: a Node.js executable, and the bundled bridge script.
 * <p>
 * The bridge script is bundled with its dependencies (jsdom, axe-core) in the jar of
 * {@code xwiki-platform-test-page}, and extracted into {@code target/wcag-node/bridge} of the module under test.
 * <p>
 * The Node.js executable is located, in this order:
 * <ul>
 *   <li>the {@code xwiki.testPage.wcag.nodeBinary} system property</li>
 *   <li>the Node.js archive (a bare {@code node.exe} on Windows) the frontend-maven-plugin downloaded into the
 *       local Maven repository, for the Node.js version of the build of {@code xwiki-platform-test-page} and the
 *       current platform; it is extracted into {@code target/wcag-node} of the module under test, and reused by
 *       later runs</li>
 *   <li>a {@code node} executable from the {@code PATH}</li>
 * </ul>
 *
 * @param node the Node.js executable
 * @param script the bundled bridge script, extracted from the jar
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
record AxeBridgeEnvironment(Path node, Path script)
{
    private static final String NODE_BINARY_PROPERTY = "xwiki.testPage.wcag.nodeBinary";

    private static final String RESOURCES = "/org/xwiki/test/page/accessibility/";

    private static final String BRIDGE_SCRIPT = "axe-bridge.cjs";

    /**
     * The files of the bridge bundle: the script, and the jsdom files it reads next to it.
     */
    private static final List<String> BRIDGE_FILES =
        List.of(BRIDGE_SCRIPT, "default-stylesheet.css", "xhr-sync-worker.js");

    private static final String OS_NAME = System.getProperty("os.name").toLowerCase(Locale.ROOT);

    private static final boolean WINDOWS = OS_NAME.startsWith("windows");

    private static final String LINUX = "linux";

    private static final String ARM64 = "arm64";

    private static final String NODE_NAME = "node";

    private static final String NODE_EXECUTABLE = WINDOWS ? NODE_NAME + ".exe" : NODE_NAME;

    /**
     * Resolves the environment to spawn the axe-core Node.js bridge with.
     *
     * @return the resolved environment
     * @throws IOException with a human readable message explaining what is missing
     */
    static AxeBridgeEnvironment resolve() throws IOException
    {
        return new AxeBridgeEnvironment(resolveNode(), extractBridge());
    }

    private static Path resolveNode() throws IOException
    {
        String property = System.getProperty(NODE_BINARY_PROPERTY);
        if (property != null) {
            Path node = Path.of(property);
            if (!Files.isExecutable(node)) {
                throw new IOException(String.format("The Node.js executable [%s] set by the [%s] system property "
                    + "does not exist or is not executable", node, NODE_BINARY_PROPERTY));
            }
            return node;
        }

        String version = readNodeVersion();
        String platform = getPlatform();
        Path archive = null;
        if (platform != null) {
            String archiveRoot = String.format("node-v%s-%s", version, platform);
            Path extractedNode = getWorkDirectory().resolve(archiveRoot).resolve(NODE_EXECUTABLE);
            if (Files.isExecutable(extractedNode)) {
                return extractedNode;
            }
            // On Windows, the frontend-maven-plugin only downloads the executable, not the archive.
            archive = getLocalRepository().resolve(Path.of("com", "github", "eirslett", NODE_NAME, version,
                String.format("node-%s-%s.%s", version, platform, WINDOWS ? "exe" : "tar.gz")));
            if (Files.isRegularFile(archive)) {
                return extractNode(archive, archiveRoot, extractedNode);
            }
        }

        Path node = findOnPath();
        if (node != null) {
            return node;
        }
        throw new IOException(String.format("No Node.js executable found to run the WCAG validation. Looked for "
            + "the [%s] system property, the Node.js [%s] archive of the local Maven repository [%s] (built by any "
            + "module using the frontend-maven-plugin), and a [%s] executable on the PATH", NODE_BINARY_PROPERTY,
            version, archive != null ? archive : "unsupported platform", NODE_EXECUTABLE));
    }

    static String readNodeVersion() throws IOException
    {
        Properties properties = new Properties();
        try (InputStream stream = openResource("node.properties")) {
            properties.load(stream);
        }
        // The frontend-maven-plugin stores the archives under the version without its "v" prefix.
        return StringUtils.removeStart(properties.getProperty("node.version"), "v");
    }

    /**
     * @return the platform the way the Node.js archives name it (e.g. {@code linux-x64}), or {@code null} when
     *     the current one is not supported
     */
    static String getPlatform()
    {
        String os;
        if (OS_NAME.startsWith(LINUX)) {
            os = LINUX;
        } else if (OS_NAME.startsWith("mac")) {
            os = "darwin";
        } else if (WINDOWS) {
            os = "win";
        } else {
            return null;
        }

        String arch = switch (System.getProperty("os.arch").toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64", ARM64 -> ARM64;
            default -> null;
        };

        return arch != null ? os + '-' + arch : null;
    }

    private static Path getLocalRepository()
    {
        String property = System.getProperty("maven.repo.local");
        if (property != null) {
            return Path.of(property);
        }
        return Path.of(System.getProperty("user.home"), ".m2", "repository");
    }

    private static Path extractNode(Path archive, String archiveRoot, Path node) throws IOException
    {
        String entryName = archiveRoot + "/bin/" + NODE_EXECUTABLE;
        writeAtomically(node, extracted -> {
            if (WINDOWS) {
                Files.copy(archive, extracted, StandardCopyOption.REPLACE_EXISTING);
            } else if (!extractTarEntry(archive, entryName, extracted)) {
                throw new IOException(String.format("The Node.js archive [%s] has no [%s] entry", archive,
                    entryName));
            }
            if (!extracted.toFile().setExecutable(true)) {
                throw new IOException(String.format("Failed to make [%s] executable", extracted));
            }
        });
        return node;
    }

    @FunctionalInterface
    private interface FileWriter
    {
        void write(Path file) throws IOException;
    }

    /**
     * Writes a file through a temporary file moved in place, so that concurrent runs writing the same file always
     * leave one complete copy.
     */
    private static void writeAtomically(Path target, FileWriter writer) throws IOException
    {
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            writer.write(temporary);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean extractTarEntry(Path archive, String entryName, Path target) throws IOException
    {
        try (TarArchiveInputStream tar =
            new TarArchiveInputStream(new GzipCompressorInputStream(Files.newInputStream(archive)))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (entryName.equals(entry.getName())) {
                    Files.copy(tar, target, StandardCopyOption.REPLACE_EXISTING);
                    return true;
                }
            }
        }
        return false;
    }

    private static Path findOnPath()
    {
        String path = System.getenv("PATH");
        if (path != null) {
            for (String directory : path.split(File.pathSeparator)) {
                Path node = Path.of(directory, NODE_EXECUTABLE);
                if (Files.isExecutable(node)) {
                    return node;
                }
            }
        }
        return null;
    }

    /**
     * @return the directory holding what the bridge needs in the module under test, removed by {@code mvn clean}
     */
    private static Path getWorkDirectory()
    {
        return Path.of(System.getProperty("user.dir"), "target", "wcag-node");
    }

    private static Path extractBridge() throws IOException
    {
        // Extracted on each run, so that a module never runs the bridge of another version of the framework.
        Path directory = getWorkDirectory().resolve("bridge");
        for (String file : BRIDGE_FILES) {
            writeAtomically(directory.resolve(file), extracted -> {
                try (InputStream stream = openResource("bridge/" + file)) {
                    Files.copy(stream, extracted, StandardCopyOption.REPLACE_EXISTING);
                }
            });
        }
        return directory.resolve(BRIDGE_SCRIPT);
    }

    private static InputStream openResource(String name) throws IOException
    {
        InputStream stream = AxeBridgeEnvironment.class.getResourceAsStream(RESOURCES + name);
        if (stream == null) {
            throw new IOException(String.format("The [%s] resource of the WCAG validation is missing from the "
                + "classpath", RESOURCES + name));
        }
        return stream;
    }
}
