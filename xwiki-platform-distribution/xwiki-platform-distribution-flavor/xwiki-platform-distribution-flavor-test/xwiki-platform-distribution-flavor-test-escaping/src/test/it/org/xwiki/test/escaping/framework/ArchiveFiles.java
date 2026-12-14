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
package org.xwiki.test.escaping.framework;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Creates one automatic escaping test for each file of an archive (e.g. a WAR) or a directory that the test supports.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public final class ArchiveFiles
{
    private ArchiveFiles()
    {
        // Utility class.
    }

    /**
     * @param path the path to the archive or to the directory
     * @param testFactory creates a new (not initialized) test
     * @param <T> the type of test
     * @return the tests initialized with the files they support (see
     *     {@link AbstractEscapingTest#initialize(String, Reader)}), sorted by file name, the file name being the path
     *     of the file inside the archive or directory, with {@code /} as separator
     * @throws IOException when the archive or the directory can't be read
     */
    public static <T extends AbstractEscapingTest> List<T> createTests(String path, Supplier<T> testFactory)
        throws IOException
    {
        File archive = new File(path);
        assertTrue(archive.exists(), String.format("[%s] doesn't exist", path));

        List<T> tests = new ArrayList<>();
        if (archive.isDirectory()) {
            Path root = archive.toPath();
            List<Path> files;
            try (Stream<Path> stream = Files.walk(root)) {
                files = stream.filter(Files::isRegularFile).sorted().toList();
            }
            for (Path file : files) {
                String name = root.relativize(file).toString().replace(File.separatorChar, '/');
                try (Reader reader = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8)) {
                    addTest(tests, testFactory, name, reader);
                }
            }
        } else {
            try (ZipFile zip = new ZipFile(archive)) {
                List<? extends ZipEntry> entries = zip.stream().filter(entry -> !entry.isDirectory())
                    .sorted(Comparator.comparing(ZipEntry::getName)).toList();
                for (ZipEntry entry : entries) {
                    try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                        addTest(tests, testFactory, entry.getName(), reader);
                    }
                }
            }
        }
        // Don't let the tests pass without testing anything if the archive isn't the expected one, unless the files to
        // test are restricted on the command line (-Dpattern=regex), which can leave no file for some test classes.
        if (System.getProperty("pattern") == null) {
            assertFalse(tests.isEmpty(), String.format("No file to test found in [%s]", path));
        }
        return tests;
    }

    private static <T extends AbstractEscapingTest> void addTest(List<T> tests, Supplier<T> testFactory, String name,
        Reader reader)
    {
        T test = testFactory.get();
        if (test.initialize(name, reader)) {
            tests.add(test);
        }
    }
}
