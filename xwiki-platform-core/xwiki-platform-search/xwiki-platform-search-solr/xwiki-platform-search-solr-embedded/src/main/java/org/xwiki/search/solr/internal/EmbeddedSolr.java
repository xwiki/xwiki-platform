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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamReader;

import org.apache.commons.collections.MapUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.input.CloseShieldInputStream;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.lucene.util.Version;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.core.CoreContainer;
import org.apache.solr.core.CoreContainer.CoreLoadFailure;
import org.apache.solr.core.CoreDescriptor;
import org.apache.solr.core.SolrCore;
import org.apache.solr.servlet.SolrDispatchFilter;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.DisposePriority;
import org.xwiki.component.phase.Disposable;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.environment.Environment;
import org.xwiki.search.solr.AbstractSolrCoreInitializer;
import org.xwiki.search.solr.SolrCoreInitializer;
import org.xwiki.search.solr.SolrException;
import org.xwiki.search.solr.XWikiSolrCore;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.search.SearchCoreInitializer;

/**
 * Embedded Solr server running in the same JVM.
 * 
 * @version $Id$
 * @since 12.2
 */
@Component
@Named(EmbeddedSolr.TYPE)
@Singleton
// Make sure the Solr store is disposed at the end in case some components needs it for their own dispose
@DisposePriority(10000)
public class EmbeddedSolr extends AbstractSolr implements Disposable, Initializable
{
    /**
     * Solr instance type for this implementation.
     */
    public static final String TYPE = "embedded";

    private static final String SOLRCONFIG_PATH = "conf/solrconfig.xml";

    private static final String SCHEMA_PATH = "conf/managed-schema.xml";

    private static final String LIB_DIRECTORY = "lib/";

    /**
     * The file listing the libraries copied to the {@code lib/} directory of the search core from the search core
     * package. It's not in the {@code lib/} directory as Solr adds every file of that directory to the class path.
     */
    private static final String LIBRARIES_FILENAME = "xwiki-libraries.txt";

    /**
     * Matches the version at the end of a library file name, e.g., {@code -1.2.3.jar} in {@code library-1.2.3.jar}.
     */
    private static final Pattern LIBRARY_VERSION_PATTERN = Pattern.compile("-\\d.*$");

    private static final long SEARCH_CORE_MAJOR_VERSION = AbstractSolrCoreInitializer.SCHEMA_VERSION_18_10;

    private static final String CORE_PROPERTIES_FILENAME = "core.properties";

    private static final String DATA_DIR_PROPERTY = "dataDir";

    /**
     * Solr configuration.
     */
    @Inject
    private SolrConfiguration solrConfiguration;

    /**
     * Environment used to get the xwiki permanent directory.
     */
    @Inject
    private Environment environment;

    private CoreContainer container;

    private Path solrHomePath;

    private Path solrSearchCorePath;

    @Override
    public boolean canCreateCore()
    {
        return true;
    }

    @Override
    public void initialize() throws InitializationException
    {
        this.solrHomePath = Paths.get(this.solrConfiguration.getHomeDirectory()).toAbsolutePath();
        this.solrSearchCorePath = this.solrHomePath.resolve(toSolrCoreName(SolrClientInstance.CORE_NAME));

        try {
            // Create the Solr home if it does not already exist
            if (!Files.exists(this.solrHomePath)) {
                createHomeDirectory();
            } else {
                updateHomeDirectory();
            }

            // Solr expects the Solr home path to be indicated as system property
            System.setProperty(SolrDispatchFilter.SOLR_INSTALL_DIR_ATTRIBUTE, this.solrHomePath.toString());

            // Validate and create the search core
            if (Files.exists(this.solrSearchCorePath)) {

                // Make sure the core setup is up to date
                if (!isSearchCoreValid()) {
                    // Recreate the home folder
                    recreateSearchCore();
                } else {
                    // Apply the configuration and libraries of the current version
                    updateSearchCore();
                }
            } else {
                // Remove search cores from previous locations
                Path pre1601Path = this.solrHomePath.resolve(SolrClientInstance.CORE_NAME);
                if (Files.exists(pre1601Path)) {
                    FileUtils.deleteDirectory(pre1601Path.toFile());
                }

                // Create the new search core
                createSearchCore();
            }

            // Start embedded Solr server.
            this.logger.info("Starting embedded Solr server...");
            this.logger.info("Using Solr home directory: [{}]", this.solrHomePath);

            // Initialize the SOLR back-end using an embedded server.
            this.container = createCoreContainer();

            this.logger.info("Started embedded Solr server.");
        } catch (Exception e) {
            throw new InitializationException(String.format(
                "Failed to initialize the Solr embedded server with home directory set to [%s]", this.solrHomePath), e);
        }
    }

    private CoreContainer createCoreContainer() throws SolrServerException
    {
        CoreContainer coreContainer = XWikiCoreContainer.createAndLoad(this.solrHomePath);
        Map<String, CoreLoadFailure> failures = coreContainer.getCoreInitFailures();
        if (MapUtils.isNotEmpty(failures)) {
            for (Map.Entry<String, CoreLoadFailure> failure : failures.entrySet()) {
                this.logger.error("Failed to initialize Solr core with id [{}]", failure.getKey(),
                    failure.getValue().exception);
            }

            if (coreContainer.getLoadedCoreNames().isEmpty()) {
                throw new SolrServerException(
                    "Failed to initialize the Solr core. Please check previous log messages.");
            }
        }

        return coreContainer;
    }

    @Override
    protected XWikiSolrCore getCore(String xwikiCoreName, int solrMajorVersion) throws SolrException
    {
        // Resolve the real Solr core name
        String solrCoreName = toSolrCoreName(xwikiCoreName, solrMajorVersion);

        // Release the core right away since the client gets it from the container when it needs it (otherwise a
        // reloaded core would stay open forever)
        try (SolrCore core = this.container.getCore(solrCoreName)) {
            return core != null
                ? new DefaultXWikiSolrCore(xwikiCoreName, solrCoreName, new EmbeddedClient(core), solrMajorVersion)
                : null;
        }
    }

    @Override
    protected void reloadCore(XWikiSolrCore core) throws SolrException
    {
        try {
            this.container.reload(core.getSolrName());
        } catch (Exception e) {
            throw new SolrException("Failed to reload the Solr core [" + core.getSolrName() + "]", e);
        }
    }

    @Override
    protected XWikiSolrCore createCore(String xwikiCoreName, boolean isCache) throws SolrException
    {
        int coreMajorVersion = getCoreMajorVersion();

        // Resolve the real Solr core name
        String solrCoreName = toSolrCoreName(xwikiCoreName, coreMajorVersion);

        // Prepare the filesystem
        // TODO: get rid of that when we find out how to have Solr fully create the core as it should...
        Path corePath;
        try {
            corePath = prepareCore(solrCoreName);
        } catch (IOException e) {
            throw new SolrException("Failed to prepare the Solr core storage", e);
        }

        Map<String, String> parameters = new HashMap<>();

        // Indicate the path of the data
        if (isCache) {
            parameters.put(CoreDescriptor.CORE_DATADIR, getCacheCoreDataDir(corePath, solrCoreName).toString());
        }

        // Don't load the core on startup to workaround a possible dead lock during Solr init
        parameters.put(CoreDescriptor.CORE_LOADONSTARTUP, "false");

        // Create the actual core
        SolrCore core = this.container.create(solrCoreName, parameters);

        // Return a usable SolrClient instance
        return new DefaultXWikiSolrCore(xwikiCoreName, solrCoreName, new EmbeddedClient(core), coreMajorVersion);
    }

    private Path prepareCore(String solrCoreName) throws IOException
    {
        Path corePath = this.container.getConfig().getCoreRootDirectory().resolve(solrCoreName);

        // Create the core directory
        Files.createDirectory(corePath);

        // Copy configuration
        try (InputStream stream = this.solrConfiguration.getMinimalCoreDefaultContent()) {
            copyCoreConfiguration(stream, corePath, null);
        }

        return corePath;
    }

    @Override
    public void dispose()
    {
        super.dispose();

        if (this.container != null) {
            this.container.shutdown();
        }
    }

    @Override
    public int getSolrMajorVersion()
    {
        return Version.LATEST.major;
    }

    /**
     * Useful when testing.
     * 
     * @return the container
     */
    protected CoreContainer getContainer()
    {
        return this.container;
    }

    private Version getLuceneVersion(File solrconfigFile)
    {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        // Prevent any XXE attack by disabling DOCTYPE declarations (even though we control the solr config file and
        // thus the risk is almost non-existent. The user would need to find a way to replace it).
        // Note that all solrconfig files checked didn't contain any DOCTYPE so that should be good.
        // This will also prevent SonarQube from complaining every time this file is modified.
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        try (FileReader reader = new FileReader(solrconfigFile)) {
            XMLStreamReader xmlReader = factory.createXMLStreamReader(reader);

            for (xmlReader.nextTag(); xmlReader.isStartElement(); xmlReader.nextTag()) {
                if ("luceneMatchVersion".equals(xmlReader.getLocalName())) {
                    return Version.parse(xmlReader.getElementText());
                }
            }
        } catch (Exception e) {
            this.logger.warn("Failed to parse Solr configuration at [{}]: [{}]", solrconfigFile,
                ExceptionUtils.getRootCauseMessage(e));
        }

        // Not the right version or invalid configuration
        return null;
    }

    private long getCoreVersion(File schemaFile)
    {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        // Prevent any XXE attack by disabling DOCTYPE declarations (even though we control the solr config file and
        // thus the risk is almost non-existent. The user would need to find a way to replace it).
        // Note that all solrconfig files checked didn't contain any DOCTYPE so that should be good.
        // This will also prevent SonarQube from complaining every time this file is modified.
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        try (FileReader reader = new FileReader(schemaFile)) {
            XMLStreamReader xmlReader = factory.createXMLStreamReader(reader);

            for (xmlReader.nextTag(); xmlReader.hasNext(); xmlReader.next()) {
                if (xmlReader.isStartElement() && "fieldType".equals(xmlReader.getLocalName())
                    && SolrSchemaUtils.SOLR_TYPENAME_CVERSION.equals(xmlReader.getAttributeValue(null, "name"))) {
                    String version = xmlReader.getAttributeValue(null, SolrSchemaUtils.SOLR_VERSIONFIELDTYPE_VALUE);
                    if (version == null) {
                        version = xmlReader.getAttributeValue(null, SolrSchemaUtils.SOLR_VERSIONFIELDTYPE_VALUE_LEGACY);
                    }
                    if (version != null) {
                        return NumberUtils.createLong(version);
                    }

                    break;
                }
            }
        } catch (Exception e) {
            this.logger.warn("Failed to parse Solr configuration at [{}]: [{}]", schemaFile,
                ExceptionUtils.getRootCauseMessage(e));
        }

        // Not the right version or invalid configuration
        return -1;
    }

    private boolean isSearchCoreValid() throws IOException
    {

        // Due to https://jira.xwiki.org/browse/XWIKI-22741 the cache on windows was
        // being put in the wrong place. Let's check and clean it up if we find it
        {

            File corePropertiesFile = getCacheCorePropertiesFile(this.solrSearchCorePath);
            if (corePropertiesFile.exists()) {
                Properties properties = new Properties();
                try (FileInputStream in = new FileInputStream(corePropertiesFile)) {
                    properties.load(in);
                }

                String dataDirPropertyValue = properties.getProperty(DATA_DIR_PROPERTY);
                if (dataDirPropertyValue != null && !dataDirPropertyValue.contains(File.separator)) {
                    this.logger.warn("The Solr search core index is configured to be stored at the wrong location [{}]",
                        dataDirPropertyValue);
                    File badCacheLocation = new File(corePropertiesFile.getParent(), dataDirPropertyValue);
                    if (badCacheLocation.exists()) {
                        this.logger.info("Removing the old Solr search core index files from [{}]",
                            badCacheLocation.getAbsolutePath());
                        FileUtils.deleteDirectory(badCacheLocation);
                    }
                    return false;
                }
            }
        }

        // Exists but is unusable.
        if (!Files.isDirectory(this.solrSearchCorePath) || !Files.isWritable(this.solrSearchCorePath)
            || !Files.isReadable(this.solrSearchCorePath)) {
            throw new IllegalArgumentException(String
                .format("The given path [%s] must be a readable and writable directory", this.solrSearchCorePath));
        }

        // Check solrconfig.xml
        File solrconfigFile = this.solrSearchCorePath.resolve(SOLRCONFIG_PATH).toFile();
        if (!solrconfigFile.exists() || !Version.LATEST.equals(getLuceneVersion(solrconfigFile))) {
            return false;
        }

        // Check the version of the schema
        File schemaFile = this.solrSearchCorePath.resolve(SCHEMA_PATH).toFile();

        // Everything seems to have as expected
        return schemaFile.exists() && SEARCH_CORE_MAJOR_VERSION <= getCoreVersion(schemaFile);
    }

    private void recreateSearchCore() throws IOException
    {
        // Delete search core
        if (Files.exists(this.solrSearchCorePath)) {
            this.logger.warn("The Solr search core directory at [{}] is invalid. Deleting it and creating a new one.",
                this.solrSearchCorePath);

            // Delete the core directory
            FileUtils.deleteDirectory(this.solrSearchCorePath.toFile());

            // Delete the data directory
            FileUtils.deleteDirectory(resolveCacheCoreDataPath(toSolrCoreName(SolrClientInstance.CORE_NAME)).toFile());
        }

        // Recreate
        createSearchCore();
    }

    private void writeHomeConfiguration() throws IOException
    {
        StringBuilder builder = new StringBuilder();
        builder.append("<solr>");
        // Disable the log watcher until Solr support SLF4J 2
        // FIXME: remove when Solr upgrade SLF4J (or stop logging a stack trace at least)
        builder.append("<logging><str name=\"enabled\">false</str></logging>");
        builder.append("</solr>");
        FileUtils.write(this.solrHomePath.resolve("solr.xml").toFile(), builder.toString(), StandardCharsets.UTF_8);
    }

    private void createHomeDirectory() throws IOException
    {
        // Initialize the Solr Home with the default configuration files if the folder does not already exist.
        // Add the configuration files required by Solr.

        this.logger.info("Generating a new Solr home directory at [{}]", this.solrHomePath);

        // Create the home directory
        Files.createDirectories(this.solrHomePath);

        // Write the default solr.xml configuration file
        writeHomeConfiguration();

        // [RETRO COMPATIBILITY for < 12.3]
        // Check if the solr home is not already at the old location (/solr) and move things
        File oldHome = new File(this.environment.getPermanentDirectory(), "solr");
        if (oldHome.exists()) {
            // Move old cores to the new location
            for (File file : oldHome.listFiles()) {
                // We don't care about the "xwiki" core since it needs to be recreated anyway
                if (file.isDirectory() && !"xwiki".equals(file.getName()) && !"META-INF".equals(file.getName())) {
                    // Move the folder in the new location
                    FileUtils.moveDirectoryToDirectory(file, this.solrHomePath.toFile(), false);
                }
            }
        }
    }

    private void updateHomeDirectory() throws IOException
    {
        // Make sure the Solr Home contains expected configuration

        this.logger.info("Updating Solr home directory at [{}]", this.solrHomePath);

        // Reset the solr.xml configuration file
        writeHomeConfiguration();

        // Make sure cores have the expected configuration
        try (Stream<Path> stream = Files.list(this.solrHomePath)) {
            stream.filter(Files::isDirectory).forEach(this::updateCore);
        }
    }

    private void updateCore(Path corePath)
    {
        try {
            String xwikiCoreName = toXWikiCoreName(corePath.getFileName().toString());

            // Make sure minimal package based Solr cores have the right solrconfig
            if (this.componentManager.hasComponent(SolrCoreInitializer.class, xwikiCoreName)
                && !SearchCoreInitializer.CORE_NAME.equals(xwikiCoreName)) {
                Path solrconfig = corePath.resolve(SOLRCONFIG_PATH);

                // If Solr was upgraded, reset the solrconfig.xml
                if (Files.exists(solrconfig)) {
                    Version luceneVersion = getLuceneVersion(solrconfig.toFile());

                    // But only if it's the same major version (otherwise it needs to be migrated to a totally different
                    // core)
                    if (luceneVersion == null || getSolrMajorVersion() == luceneVersion.major) {
                        // Reset solr configuration
                        try (InputStream stream = this.solrConfiguration.getMinimalCoreDefaultContent()) {
                            copyCoreConfiguration(stream, corePath, Set.of(SOLRCONFIG_PATH));
                        }
                    }
                }
            }
        } catch (Exception e) {
            this.logger.error("Failed to update Solr core located at [{}]", corePath, e);
        }
    }

    private void copyCoreConfiguration(InputStream stream, Path corePath, Set<String> force) throws IOException
    {
        try (ZipInputStream zstream = new ZipInputStream(stream)) {
            for (ZipEntry entry = zstream.getNextEntry(); entry != null; entry = zstream.getNextEntry()) {
                Path targetPath = corePath.resolve(entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else if ((force != null && force.contains(entry.getName()))
                    || (!Files.exists(targetPath) && !entry.getName().equals(CORE_PROPERTIES_FILENAME))) {
                    FileUtils.copyInputStreamToFile(CloseShieldInputStream.wrap(zstream), targetPath.toFile());
                }
            }
        }
    }

    private void createSearchCore() throws IOException
    {
        // Copy configuration
        Files.createDirectories(this.solrSearchCorePath);
        updateSearchCore();

        // Indicate the path of the data
        createCacheCore(this.solrSearchCorePath, toSolrCoreName(SolrClientInstance.CORE_NAME));
    }

    /**
     * Apply the search core package of the current version to the search core without touching the index: replace
     * {@code solrconfig.xml} and the libraries copied from the package, and add the missing configuration files. The
     * schema is kept as the search core migrations update it in place, and the other configuration files are kept as
     * administrators may have customized them (e.g., the synonyms). Administrators can customize
     * {@code solrconfig.xml} through {@code conf/configoverlay.json} and add their own libraries to {@code lib/}.
     */
    private void updateSearchCore() throws IOException
    {
        Set<String> libraries = new TreeSet<>();

        try (ZipInputStream zstream = new ZipInputStream(this.solrConfiguration.getSearchCoreDefaultContent())) {
            for (ZipEntry entry = zstream.getNextEntry(); entry != null; entry = zstream.getNextEntry()) {
                String name = entry.getName();
                Path targetPath = this.solrSearchCorePath.resolve(name).normalize();
                if (!targetPath.startsWith(this.solrSearchCorePath.normalize())) {
                    throw new IOException(
                        String.format("The entry [%s] of the search core package is outside of the core", name));
                }
                boolean isLibrary = name.startsWith(LIB_DIRECTORY);
                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else if (isLibrary || name.equals(SOLRCONFIG_PATH)) {
                    if (isLibrary) {
                        libraries.add(targetPath.getFileName().toString());
                    }
                    Files.createDirectories(targetPath.getParent());
                    Files.copy(zstream, targetPath, StandardCopyOption.REPLACE_EXISTING);
                } else if (!name.equals(CORE_PROPERTIES_FILENAME) && !Files.exists(targetPath)) {
                    Files.createDirectories(targetPath.getParent());
                    Files.copy(zstream, targetPath);
                }
            }
        }

        removePreviousLibraries(libraries);

        Files.write(this.solrSearchCorePath.resolve(LIBRARIES_FILENAME), libraries, StandardCharsets.UTF_8);
    }

    private void removePreviousLibraries(Set<String> libraries) throws IOException
    {
        Path libPath = this.solrSearchCorePath.resolve(LIB_DIRECTORY);
        Path librariesFile = this.solrSearchCorePath.resolve(LIBRARIES_FILENAME);

        List<String> previousLibraries;
        if (Files.exists(librariesFile)) {
            previousLibraries = Files.readAllLines(librariesFile, StandardCharsets.UTF_8);
        } else if (Files.isDirectory(libPath)) {
            // The libraries weren't recorded by the version that created the core. As the file names of the
            // libraries contain their version, consider the libraries with the same name but another version as
            // previously copied, the other ones might have been added by an administrator.
            Set<String> libraryNames =
                libraries.stream().map(EmbeddedSolr::getLibraryName).collect(Collectors.toSet());
            try (Stream<Path> stream = Files.list(libPath)) {
                previousLibraries = stream.map(path -> path.getFileName().toString())
                    .filter(fileName -> libraryNames.contains(getLibraryName(fileName))).toList();
            }
        } else {
            previousLibraries = List.of();
        }

        for (String previousLibrary : previousLibraries) {
            Path previousLibraryPath = libPath.resolve(previousLibrary).normalize();
            // Only remove files from the lib directory, even if the list of libraries has been modified
            if (!libraries.contains(previousLibrary) && libPath.equals(previousLibraryPath.getParent())
                && Files.deleteIfExists(previousLibraryPath)) {
                this.logger.info("Removed the outdated library [{}] from the Solr search core", previousLibraryPath);
            }
        }
    }

    private static String getLibraryName(String fileName)
    {
        return LIBRARY_VERSION_PATTERN.matcher(fileName).replaceFirst("");
    }

    private File getCacheCorePropertiesFile(Path corePath)
    {
        return corePath.resolve(CORE_PROPERTIES_FILENAME).toFile();
    }

    private void createCacheCore(Path corePath, String solrCoreName) throws IOException
    {
        Path dataDir = getCacheCoreDataDir(corePath, solrCoreName);
        File corePropertiesFile = getCacheCorePropertiesFile(corePath);
        Properties coreProperties = new Properties();
        coreProperties.setProperty(DATA_DIR_PROPERTY, dataDir.toString());
        // we recreate this file every time this gets called.
        try (FileOutputStream out = new FileOutputStream(corePropertiesFile, false);) {
            coreProperties.store(out, "");
        }
    }

    private Path getCacheCoreDataDir(Path corePath, String solrCoreName)
    {
        return corePath.relativize(resolveCacheCoreDataPath(solrCoreName));

    }

    private Path resolveCacheCoreDataPath(String solrCoreName)
    {
        return this.environment.getPermanentDirectory().toPath().resolve("cache/solr/" + solrCoreName).toAbsolutePath();
    }
}
