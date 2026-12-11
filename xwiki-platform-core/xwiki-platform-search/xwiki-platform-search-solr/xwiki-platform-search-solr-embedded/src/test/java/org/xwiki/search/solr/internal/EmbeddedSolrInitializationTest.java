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
package org.xwiki.search.solr.internal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.input.CloseShieldInputStream;
import org.apache.lucene.util.Version;
import org.apache.solr.core.CoreContainer;
import org.apache.solr.core.SolrCore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.environment.Environment;
import org.xwiki.search.solr.Solr;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.test.annotation.AfterComponent;
import org.xwiki.test.annotation.AllComponents;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Test the initialization of the Solr instance.
 * 
 * @version $Id$
 */
@AllComponents
@ComponentTest
class EmbeddedSolrInitializationTest
{
    private static final String SOLRHOME_PROPERTY = String.format("%s.%s.%s", "solr", EmbeddedSolr.TYPE, "home");

    private static final String SEARCH_SOLRCORE = SolrClientInstance.CORE_NAME + '_' + Version.LATEST.major;

    @XWikiTempDir
    private File permanentDirectory;

    private ConfigurationSource mockXWikiProperties;

    private Environment mockEnvironment;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @AfterComponent
    public void afterComponent() throws Exception
    {
        this.mockXWikiProperties =
            this.componentManager.registerMockComponent(ConfigurationSource.class, "xwikiproperties");
        this.mockEnvironment = this.componentManager.registerMockComponent(Environment.class);
    }

    @BeforeEach
    void beforeEach() throws Exception
    {
        when(this.mockEnvironment.getPermanentDirectory()).thenReturn(this.permanentDirectory);

        FileUtils.deleteDirectory(this.permanentDirectory);
        this.permanentDirectory.mkdirs();

        when(this.mockXWikiProperties.getProperty(eq(SOLRHOME_PROPERTY), anyString())).then(new Answer<String>()
        {
            @Override
            public String answer(InvocationOnMock invocation) throws Throwable
            {
                return invocation.getArgument(1);
            }
        });
    }

    private void getInstanceAndAssertHomeDirectory(String expected) throws Exception
    {
        Solr instance = this.componentManager.getInstance(Solr.class, EmbeddedSolr.TYPE);
        assertNotNull(instance);

        EmbeddedSolr implementation = ((EmbeddedSolr) instance);
        CoreContainer container = implementation.getContainer();

        if (expected == null) {
            SolrConfiguration configuration = this.componentManager.getInstance(SolrConfiguration.class);
            expected = configuration.getDefaultHomeDirectory();
        }

        assertEquals(expected, container.getSolrHome());
        assertEquals(List.of(SEARCH_SOLRCORE), container.getLoadedCoreNames());
        SolrCore core = container.getCore(container.getLoadedCoreNames().get(0));
        File coreBaseDirectory = new File(container.getSolrHome(), core.getName());
        File configDirectory = new File(coreBaseDirectory, DefaultSolrConfiguration.CONF_DIRECTORY);
        assertTrue(new File(configDirectory, core.getSchemaResource()).exists());
        assertTrue(new File(configDirectory, core.getConfigResource()).exists());
    }

    // returns the search core directory
    private File useStandardSolrHome(File solrHomeDirectory) throws Exception
    {
        solrHomeDirectory.mkdirs();
        FileUtils.write(new File(solrHomeDirectory, "solr.xml"), "<solr/>", StandardCharsets.UTF_8);
        File solrSearchCoreDirectory = new File(solrHomeDirectory, SEARCH_SOLRCORE);
        SolrConfiguration solrConfiguration = this.componentManager.getInstance(SolrConfiguration.class);
        InputStream stream = solrConfiguration.getSearchCoreDefaultContent();
        try (ZipInputStream zstream = new ZipInputStream(stream)) {
            for (ZipEntry entry = zstream.getNextEntry(); entry != null; entry = zstream.getNextEntry()) {
                if (entry.isDirectory()) {
                    File destinationDirectory = new File(solrSearchCoreDirectory, entry.getName());
                    destinationDirectory.mkdirs();
                } else {
                    File destinationFile = new File(solrSearchCoreDirectory, entry.getName());
                    FileUtils.copyInputStreamToFile(CloseShieldInputStream.wrap(zstream), destinationFile);
                }
            }
        }
        return solrSearchCoreDirectory;
    }

    // Tests

    @Test
    void testInitializationWhenValid() throws Exception
    {
        File solrHomeDirectory = new File(this.permanentDirectory, "store/solr");
        File solrSearchCoreDirectory = useStandardSolrHome(solrHomeDirectory);

        // Modify the configuration file of the existing, valid core
        File solrconfigFile = new File(solrSearchCoreDirectory, "conf/solrconfig.xml");
        String originalContent = FileUtils.readFileToString(solrconfigFile, StandardCharsets.UTF_8);
        FileUtils.write(solrconfigFile, originalContent + "\n", StandardCharsets.UTF_8);

        // Customize another configuration file and remove one
        File synonymsFile = new File(solrSearchCoreDirectory, "conf/synonyms.txt");
        FileUtils.write(synonymsFile, "wiki,xwiki\n", StandardCharsets.UTF_8);
        File stopwordsFile = new File(solrSearchCoreDirectory, "conf/stopwords.txt");
        String stopwords = FileUtils.readFileToString(stopwordsFile, StandardCharsets.UTF_8);
        assertTrue(stopwordsFile.delete());

        // Add an index file to check that the index is kept
        File indexMarker = new File(getSearchCoreDataDirectory(solrSearchCoreDirectory), "marker");
        FileUtils.write(indexMarker, "index", StandardCharsets.UTF_8);

        getInstanceAndAssertHomeDirectory(solrHomeDirectory.toString());

        // The configuration is the one of the current version, the customized configuration file is kept and the
        // missing one is restored
        assertEquals(originalContent, FileUtils.readFileToString(solrconfigFile, StandardCharsets.UTF_8));
        assertEquals("wiki,xwiki\n", FileUtils.readFileToString(synonymsFile, StandardCharsets.UTF_8));
        assertEquals(stopwords, FileUtils.readFileToString(stopwordsFile, StandardCharsets.UTF_8));
        assertTrue(indexMarker.exists());
    }

    @Test
    void testInitializationReplacesLibrariesWithoutLibraryList() throws Exception
    {
        File solrHomeDirectory = new File(this.permanentDirectory, "store/solr");
        File solrSearchCoreDirectory = useStandardSolrHome(solrHomeDirectory);
        File libDirectory = new File(solrSearchCoreDirectory, "lib");
        List<String> packageLibraries = List.of(libDirectory.list());
        assertFalse(packageLibraries.isEmpty());

        // Simulate a core created by an older version, with an older version of the packaged libraries, and a library
        // added by an administrator
        File packagedLibrary = new File(libDirectory, packageLibraries.get(0));
        String libraryName = packagedLibrary.getName().replaceFirst("-\\d.*$", "");
        File oldLibrary = new File(libDirectory, libraryName + "-1.0.jar");
        assertTrue(packagedLibrary.renameTo(oldLibrary));
        File customLibrary = new File(libDirectory, "custom-1.0.jar");
        FileUtils.write(customLibrary, "custom", StandardCharsets.UTF_8);

        getInstanceAndAssertHomeDirectory(solrHomeDirectory.toString());

        assertFalse(oldLibrary.exists());
        assertTrue(customLibrary.exists());
        assertEquals(new TreeSet<>(packageLibraries), new TreeSet<>(getLibraryList(solrSearchCoreDirectory)));
        List<String> expectedLibraries = new ArrayList<>(packageLibraries);
        expectedLibraries.add(customLibrary.getName());
        assertEquals(new TreeSet<>(expectedLibraries), new TreeSet<>(List.of(libDirectory.list())));
    }

    @Test
    void testInitializationRemovesPreviouslyCopiedLibraries() throws Exception
    {
        File solrHomeDirectory = new File(this.permanentDirectory, "store/solr");
        File solrSearchCoreDirectory = useStandardSolrHome(solrHomeDirectory);
        File libDirectory = new File(solrSearchCoreDirectory, "lib");
        List<String> packageLibraries = List.of(libDirectory.list());

        // Simulate a library that was copied by a previous version but isn't part of the package anymore, and a
        // library added by an administrator
        File removedLibrary = new File(libDirectory, "removed-1.0.jar");
        FileUtils.write(removedLibrary, "removed", StandardCharsets.UTF_8);
        File customLibrary = new File(libDirectory, "custom-1.0.jar");
        FileUtils.write(customLibrary, "custom", StandardCharsets.UTF_8);
        // A modified list must not allow deleting files outside the lib directory
        File outsideFile = new File(solrSearchCoreDirectory, "outside.txt");
        FileUtils.write(outsideFile, "outside", StandardCharsets.UTF_8);
        List<String> previousLibraries = new ArrayList<>(packageLibraries);
        previousLibraries.add(removedLibrary.getName());
        previousLibraries.add("../outside.txt");
        FileUtils.writeLines(new File(solrSearchCoreDirectory, "xwiki-libraries.txt"), previousLibraries);

        getInstanceAndAssertHomeDirectory(solrHomeDirectory.toString());

        assertFalse(removedLibrary.exists());
        assertTrue(customLibrary.exists());
        assertTrue(outsideFile.exists());
        assertEquals(new TreeSet<>(packageLibraries), new TreeSet<>(getLibraryList(solrSearchCoreDirectory)));
    }

    private List<String> getLibraryList(File solrSearchCoreDirectory) throws Exception
    {
        return FileUtils.readLines(new File(solrSearchCoreDirectory, "xwiki-libraries.txt"), StandardCharsets.UTF_8);
    }

    private File getSearchCoreDataDirectory(File solrSearchCoreDirectory) throws Exception
    {
        Properties properties = new Properties();
        try (FileInputStream in = new FileInputStream(new File(solrSearchCoreDirectory, "core.properties"))) {
            properties.load(in);
        }
        String dataDir = properties.getProperty("dataDir");
        return new File(solrSearchCoreDirectory, Objects.requireNonNullElse(dataDir, "data"));
    }

    @Test
    void testInitializationWhenInvalid() throws Exception
    {
        File solrHomeDirectory = new File(this.permanentDirectory, "store/solr");
        File solrSearchCoreDirectory = useStandardSolrHome(solrHomeDirectory);

        // Make the configuration too old
        File solrconfigFile = new File(solrSearchCoreDirectory, "conf/solrconfig.xml");
        String modifiedContent = FileUtils.readFileToString(solrconfigFile, StandardCharsets.UTF_8)
            .replaceAll("<luceneMatchVersion>.*</luceneMatchVersion>", "<luceneMatchVersion>old</luceneMatchVersion>");
        FileUtils.write(solrconfigFile, modifiedContent, StandardCharsets.UTF_8);

        assertEquals(modifiedContent, FileUtils.readFileToString(solrconfigFile, StandardCharsets.UTF_8));

        getInstanceAndAssertHomeDirectory(solrHomeDirectory.toString());

        assertNotEquals(modifiedContent, FileUtils.readFileToString(solrconfigFile, StandardCharsets.UTF_8));
    }

    @Test
    void testInstantiationWhenDoesNotExist() throws Exception
    {
        String newHome = new File(this.permanentDirectory, "doesNotExist").getAbsolutePath();
        when(this.mockXWikiProperties.getProperty(eq(SOLRHOME_PROPERTY), anyString())).thenReturn(newHome);

        getInstanceAndAssertHomeDirectory(newHome);
    }

    /**
     * This looks for a regression where the file.seperator on windows was not properly escaped. in the
     * ""xwiki\store\solr\search\core.properties" file.
     */
    @Test
    void testCacheHomeProperlyEscapedOnWindows() throws Exception
    {
        String newHome = new File(this.permanentDirectory, "doesNotExist").getAbsolutePath();
        when(this.mockXWikiProperties.getProperty(eq(SOLRHOME_PROPERTY), anyString())).thenReturn(newHome);

        Solr instance = this.componentManager.getInstance(Solr.class, EmbeddedSolr.TYPE);
        EmbeddedSolr implementation = ((EmbeddedSolr) instance);
        CoreContainer container = implementation.getContainer();
        SolrCore core = container.getCore(container.getLoadedCoreNames().get(0));
        File coreBaseDirectory = new File(container.getSolrHome(), core.getName());

        File file = new File(coreBaseDirectory, "core.properties");
        assertTrue(file.exists(), "Couldn't find solr cache properties file: " + file.toString());
        Properties properties = new Properties();
        try (BufferedReader in = new BufferedReader(new FileReader(file, StandardCharsets.UTF_8));) {
            properties.load(in);
        }
        String dataDir = properties.getProperty("dataDir");
        assertNotNull(dataDir, "dataDir property from properties file was null: " + file.toString());
        assertTrue(dataDir.contains(File.separator), "File separators were not escaped properly in the "
            + "cache path!: \"" + dataDir + "\" does not contain '" + File.separator + "'!");

    }

    /**
     * Check that the cleanup for XWIKI-22741 deletes the cache directory in the wrong location during initialization.
     * When this happens the search core should also get created fixing the core.properties value. We execute this test
     * only on Windows since that's the only system on which it make sense.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void testRemoveBadCacheLocation() throws Exception
    {
        File solrHomeDirectory = new File(this.permanentDirectory, "store/solr");
        File solrSearchCoreDirectory = useStandardSolrHome(solrHomeDirectory);
        File corePropertiesFile = new File(solrSearchCoreDirectory, "core.properties");
        assertTrue(corePropertiesFile.exists(),
            "Core properties file is missing: " + corePropertiesFile.getAbsolutePath());

        // now simulate the bug even if we aren't on windows
        String propertyValue = "..\\..\\..\\cache\\solr\\" + SEARCH_SOLRCORE;
        String badCacheFolderPath = "......cachesolr" + SEARCH_SOLRCORE;
        String goodCacheFolderPath = "..\\..\\..\\cache\\solr\\" + SEARCH_SOLRCORE;

        // when you write the property like this without the Properties.store() method the '\\' becomes an
        // escape on windows when read properly
        try (PrintWriter out = new PrintWriter(corePropertiesFile)) {
            out.println("dataDir=" + propertyValue);
        }

        File goodCacheLocation = new File(solrSearchCoreDirectory, propertyValue);
        File badCacheLocation = new File(solrSearchCoreDirectory, badCacheFolderPath);

        // now let's simulate some cache files in the wrong location.
        File badCacheFolder = new File(badCacheLocation, "childFolder");
        {
            assertTrue(badCacheFolder.mkdirs());
            File badCacheFile1 = new File(badCacheLocation, "testFile1.txt");
            try (PrintWriter out = new PrintWriter(badCacheFile1)) {
                out.println("whatever");
            }
            File badCacheFile2 = new File(badCacheFolder, "testFile2.txt");
            try (PrintWriter out = new PrintWriter(badCacheFile2)) {
                out.println("whatever");
            }
            assertTrue(badCacheFile1.exists());
            assertTrue(badCacheFile2.exists());
        }

        getInstanceAndAssertHomeDirectory(solrHomeDirectory.toString());

        // we created cache files in the wrong location but a new cache should have have gotten reinitialized at the
        // right location.
        assertTrue(goodCacheLocation.exists(),
            "Expected to find cache at the right location but did not: " + goodCacheLocation.getAbsoluteFile());
        // the old bad location should be cleaned up
        assertFalse(badCacheLocation.exists(),
            "Expected not to find a cache at the bad location (yet) but did: " + badCacheLocation.getAbsolutePath());

        Properties coreProperties = new Properties();
        try (FileInputStream in = new FileInputStream(corePropertiesFile);) {
            coreProperties.load(in);
        }
        // we set the dataDir property to the bad value, but it should be fixed.
        assertEquals(coreProperties.get("dataDir"), goodCacheFolderPath, "Cache location should be: \""
            + goodCacheFolderPath + "\" but was \"" + coreProperties.getProperty("dataDir") + "\"!");
    }
}
