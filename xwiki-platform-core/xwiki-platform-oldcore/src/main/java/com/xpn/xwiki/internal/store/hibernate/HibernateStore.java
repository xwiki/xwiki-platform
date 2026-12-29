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
package com.xpn.xwiki.internal.store.hibernate;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TimeZone;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import jakarta.persistence.GenerationType;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.FlushMode;
import org.hibernate.HibernateException;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataBuilder;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.cfgxml.internal.ConfigLoader;
import org.hibernate.boot.cfgxml.spi.LoadedConfig;
import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.relational.QualifiedSequenceName;
import org.hibernate.boot.registry.BootstrapServiceRegistry;
import org.hibernate.boot.registry.BootstrapServiceRegistryBuilder;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.hibernate.cfg.MappingSettings;
import org.hibernate.cfg.QuerySettings;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.jdbc.Size;
import org.hibernate.engine.jdbc.connections.spi.JdbcConnectionAccess;
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment;
import org.hibernate.engine.jdbc.spi.JdbcServices;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.id.enhanced.LegacyNamingStrategy;
import org.hibernate.jdbc.Work;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.KeyValue;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.mapping.Property;
import org.hibernate.query.NativeQuery;
import org.hibernate.tool.schema.extract.spi.ExtractionContext;
import org.hibernate.tool.schema.extract.spi.SequenceInformation;
import org.hibernate.type.WrapperArrayHandling;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.DisposePriority;
import org.xwiki.component.manager.ComponentLifecycleException;
import org.xwiki.component.phase.Disposable;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.environment.Environment;
import org.xwiki.logging.LoggerConfiguration;
import org.xwiki.store.hibernate.HibernateAdapter;
import org.xwiki.store.hibernate.HibernateAdapterFactory;
import org.xwiki.store.hibernate.HibernateStoreException;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;
import org.xwiki.wiki.manager.WikiManagerException;

import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.internal.store.hibernate.legacy.LegacySessionImplementor;
import com.xpn.xwiki.store.DatabaseProduct;
import com.xpn.xwiki.store.XWikiHibernateBaseStore;
import com.xpn.xwiki.store.migration.DataMigrationManager;

/**
 * Instance shared by all hibernate based stores.
 * 
 * @version $Id$
 * @since 9.10RC1
 */
@Component(roles = HibernateStore.class)
@Singleton
// Make sure the Hibernate store is disposed at the end in case some components needs it for their own dispose
@DisposePriority(10000)
public class HibernateStore implements Disposable, Initializable
{
    private static final String CONTEXT_SESSION = "hibsession";

    private static final String CONTEXT_TRANSACTION = "hibtransaction";

    /**
     * The name of the property for configuring the environment permanent directory.
     */
    private static final String PROPERTY_PERMANENTDIRECTORY = "environment.permanentDirectory";

    /**
     * The name of the property for configuring the current timezone.
     */
    private static final String PROPERTY_TIMEZONE_VARIABLE = "${timezone}";

    /**
     * The transaction isolation level to use when the Hibernate configuration doesn't set one. Loading a document
     * resolves the XClass of each of its objects in a nested read executed inside the transaction opened for that
     * load. At {@code REPEATABLE READ} (the InnoDB default, so MySQL and MariaDB) such a read is answered from the
     * snapshot taken when the load started, which makes an XClass committed by another thread in the meantime
     * invisible, and the document cache then keeps that "does not exist" verdict with no expiry.
     */
    private static final String DEFAULT_ISOLATION = String.valueOf(Connection.TRANSACTION_READ_COMMITTED);

    /**
     * The strategy used to name the sequences of the {@code native} identifier generators when the Hibernate
     * configuration doesn't set one. With the {@code legacy} strategy, all these generators share the
     * {@code hibernate_sequence} sequence with an increment of 1, which is what existing databases contain. With the
     * default {@code standard} strategy, each table would get its own {@code <table>_SEQ} sequence (incremented by
     * 50), which would be created empty on an existing database and generate identifiers already in use.
     */
    private static final String DEFAULT_ID_NAMING_STRATEGY = LegacyNamingStrategy.STRATEGY_NAME;

    /**
     * The handling of the {@code Byte[]} and {@code Character[]} properties when the Hibernate configuration doesn't
     * set one. With the {@code legacy} handling, they are stored like {@code byte[]} and {@code char[]} (and mappings
     * can keep using the {@code wrapper-binary} and {@code wrapper-characters} types), while by default Hibernate
     * rejects these mappings.
     */
    private static final String DEFAULT_WRAPPER_ARRAY_HANDLING = WrapperArrayHandling.LEGACY.name();

    /**
     * The strategy used on Oracle to execute the HQL update and delete statements targeting an entity stored in several
     * tables when the Hibernate configuration doesn't set one. Hibernate's default strategy refers to its temporary
     * tables with an unqualified name, which doesn't resolve in the schema of a wiki other than the main one.
     */
    private static final String ORACLE_MUTATION_STRATEGY = OracleTemporaryTableMutationStrategy.class.getName();

    /**
     * The strategy used on Oracle to execute the HQL insert statements targeting an entity stored in several tables
     * when the Hibernate configuration doesn't set one, for the same reason as {@link #ORACLE_MUTATION_STRATEGY}.
     */
    private static final String ORACLE_INSERT_STRATEGY = OracleTemporaryTableInsertStrategy.class.getName();

    @Inject
    private Logger logger;

    /**
     * Initialize migration manager lazily to avoid cross dependency issue.
     */
    @Inject
    @Named(XWikiHibernateBaseStore.HINT)
    private Provider<DataMigrationManager> dataMigrationManagerProvider;

    @Inject
    private Execution execution;

    @Inject
    private HibernateConfiguration hibernateConfiguration;

    @Inject
    private Environment environment;

    @Inject
    private LoggerConfiguration loggerConfiguration;

    @Inject
    private List<HibernateAdapterFactory> adapterFactories;

    @Inject
    private WikiDescriptorManager wikis;

    @Inject
    private Provider<HibernateAdapter> defaultHibernateAdapterProvider;

    private DataMigrationManager dataMigrationManager;

    private MetadataSources metadataSources;

    private HibernateStoreConfiguration configuration;

    private BootstrapServiceRegistry bootstrapServiceRegistry;

    private StandardServiceRegistry standardRegistry;

    private Dialect dialect;

    private DatabaseProduct databaseProductCache = DatabaseProduct.UNKNOWN;

    private HibernateAdapter adapter;

    private SessionFactory sessionFactory;

    private Metadata configuredMetadata;

    private String configurationCatalog;

    private ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private URL configurationURL;

    private DataMigrationManager getDataMigrationManager()
    {
        if (this.dataMigrationManager == null) {
            this.dataMigrationManager = this.dataMigrationManagerProvider.get();
        }

        return this.dataMigrationManager;
    }

    private URL getHibernateConfigurationURL()
    {
        String path = this.hibernateConfiguration.getPath();

        if (path == null) {
            return null;
        }

        File file = new File(path);
        try {
            if (file.exists()) {
                return file.toURI().toURL();
            }
        } catch (Exception e) {
            // Probably running under -security, which prevents calling File.exists()
            this.logger.debug("Failed to load resource [{}] using a file path", path, e);
        }

        try {
            URL res = this.environment.getResource(path);
            if (res != null) {
                return res;
            }
        } catch (Exception e) {
            this.logger.debug("Failed to load resource [{}] using the application context", path, e);
        }

        URL url = Thread.currentThread().getContextClassLoader().getResource(path);
        if (url == null) {
            this.logger.error("Failed to find hibernate configuration file corresponding to path [{}]",
                this.hibernateConfiguration.getPath());
        }

        return url;
    }

    @Override
    public void initialize() throws InitializationException
    {
        // Search for the base configuration file
        this.configurationURL = getHibernateConfigurationURL();

        // For retro compatibility reasons we have to create an old Configuration object since it's exposed in the API
        this.configuration = new HibernateStoreConfiguration(this.configurationURL);
        replaceVariables(this.configuration.getProperties());
        setDefaultIsolation(this.configuration);
        setDefaultSettings(this.configuration.getProperties());
    }

    private void disposeSessionFactory()
    {
        Session session = getCurrentSession();
        closeSession(session);

        if (this.sessionFactory != null) {
            this.sessionFactory.close();
        }
        if (this.standardRegistry != null) {
            this.standardRegistry.close();
        }
        if (this.bootstrapServiceRegistry != null) {
            this.bootstrapServiceRegistry.close();
        }

        this.adapter = null;
    }

    private void createSessionFactory()
    {
        this.bootstrapServiceRegistry = new BootstrapServiceRegistryBuilder().build();

        // Load the base configuration file
        ConfigLoader configLoader = new ConfigLoader(this.bootstrapServiceRegistry);
        LoadedConfig baseConfiguration = configLoader.loadConfigXmlUrl(this.configurationURL);
        // Resolve some variables
        replaceVariables(baseConfiguration.getConfigurationValues());
        // Make sure a transaction isolation level is set, whatever the database defaults to
        setDefaultIsolation(baseConfiguration);
        // Keep the behaviors that existing databases and mappings rely on
        setDefaultSettings(baseConfiguration.getConfigurationValues());
        // Tell LongTextTypeContributor whether the deprecated usages are logged. The configuration is read here and not
        // when the component is initialized because it may read the wiki preferences, which need the store: this
        // thread holds the build lock, so the configuration sources don't try to load documents from the store.
        baseConfiguration.getConfigurationValues().put(LongTextTypeContributor.DEPRECATED_LOG_ENABLED,
            String.valueOf(this.loggerConfiguration.isDeprecatedLogEnabled()));

        StandardServiceRegistryBuilder standardRegistryBuilder =
            new StandardServiceRegistryBuilder(this.bootstrapServiceRegistry);
        standardRegistryBuilder.configure(baseConfiguration);
        this.standardRegistry = standardRegistryBuilder.build();

        this.metadataSources = new MetadataSources(this.standardRegistry);

        // Copy the extended configuration
        this.configuration.copy(this.metadataSources);

        MetadataBuilder metadataBuilder = this.metadataSources.getMetadataBuilder();
        this.configuredMetadata = metadataBuilder.build();

        Identifier catalog = this.configuredMetadata.getDatabase().getJdbcEnvironment().getCurrentCatalog();
        if (catalog != null) {
            this.configurationCatalog = catalog.getCanonicalName();
        }

        this.sessionFactory = this.configuredMetadata.getSessionFactoryBuilder().build();
    }

    /**
     * @since 11.5RC1
     */
    public void initHibernate()
    {
        build();
    }

    private String resolveURL(String url)
    {
        // Replace variables
        if (StringUtils.isNotEmpty(url) && url.matches(".*\\$\\{.*\\}.*")) {
            String newURL = StringUtils.replace(url, String.format("${%s}", PROPERTY_PERMANENTDIRECTORY),
                this.environment.getPermanentDirectory().getAbsolutePath());

            try {
                return StringUtils.replace(newURL, PROPERTY_TIMEZONE_VARIABLE,
                    URLEncoder.encode(TimeZone.getDefault().getID(), "UTF-8"));
            } catch (UnsupportedEncodingException e) {
                this.logger.error("Failed to encode the current timezone id", e);
            }
        }

        return null;
    }

    /**
     * Replace variables defined in Hibernate properties using the <code>${variable}</code> notation. Note that right
     * now the only variables being replaced are {@link #PROPERTY_PERMANENTDIRECTORY}, replaced with the value coming
     * from the XWiki configuration, and {@link #PROPERTY_TIMEZONE_VARIABLE}, in the JDBC URL.
     *
     * @param settings the Hibernate settings to modify
     */
    private void replaceVariables(Map<? super String, Object> settings)
    {
        HibernateConnectionSetting.URL.replaceValues(settings, this::resolveURL)
            .forEach((name, newURL) -> this.logger.debug("Resolved Hibernate property [{}] to [{}]", name, newURL));
    }

    /**
     * Set the transaction isolation level to {@link #DEFAULT_ISOLATION} unless the configuration already contains one,
     * so that the store doesn't silently inherit the isolation level the database happens to default to.
     *
     * @param hibernateConfiguration the Hibernate configuration to complete
     */
    private void setDefaultIsolation(Configuration hibernateConfiguration)
    {
        if (StringUtils.isBlank(hibernateConfiguration.getProperty(org.hibernate.cfg.JdbcSettings.ISOLATION))) {
            hibernateConfiguration.setProperty(org.hibernate.cfg.JdbcSettings.ISOLATION, DEFAULT_ISOLATION);
        }
    }

    /**
     * Set the transaction isolation level to {@link #DEFAULT_ISOLATION} unless the configuration already contains one,
     * so that the store doesn't silently inherit the isolation level the database happens to default to.
     *
     * @param hibernateConfiguration the Hibernate configuration to complete
     */
    private void setDefaultIsolation(LoadedConfig hibernateConfiguration)
    {
        Map values = hibernateConfiguration.getConfigurationValues();
        Object isolation = values.get(org.hibernate.cfg.JdbcSettings.ISOLATION);
        if (isolation == null || StringUtils.isBlank(isolation.toString())) {
            values.put(org.hibernate.cfg.JdbcSettings.ISOLATION, DEFAULT_ISOLATION);
            this.logger.debug("No Hibernate transaction isolation level configured, defaulting to [{}]",
                DEFAULT_ISOLATION);
        }
    }

    /**
     * Set the strategy used to name the sequences of the identifier generators to {@link #DEFAULT_ID_NAMING_STRATEGY},
     * the handling of the wrapper arrays to {@link #DEFAULT_WRAPPER_ARRAY_HANDLING} and, on Oracle, the strategies used
     * to execute the statements targeting several tables to {@link #ORACLE_MUTATION_STRATEGY} and
     * {@link #ORACLE_INSERT_STRATEGY}, unless the configuration already sets them.
     *
     * @param settings the Hibernate settings to complete
     */
    private void setDefaultSettings(Map<? super String, Object> settings)
    {
        setDefaultSetting(settings, MappingSettings.ID_DB_STRUCTURE_NAMING_STRATEGY, DEFAULT_ID_NAMING_STRATEGY);
        setDefaultSetting(settings, MappingSettings.WRAPPER_ARRAY_HANDLING, DEFAULT_WRAPPER_ARRAY_HANDLING);

        String connectionURL = HibernateConnectionSetting.URL.getValue(settings);
        if (StringUtils.startsWith(connectionURL, "jdbc:")
            && DatabaseProduct.toProduct(extractJDBCConnectionURLScheme(connectionURL)) == DatabaseProduct.ORACLE)
        {
            setDefaultSetting(settings, QuerySettings.QUERY_MULTI_TABLE_MUTATION_STRATEGY, ORACLE_MUTATION_STRATEGY);
            setDefaultSetting(settings, QuerySettings.QUERY_MULTI_TABLE_INSERT_STRATEGY, ORACLE_INSERT_STRATEGY);
        }
    }

    private void setDefaultSetting(Map<? super String, Object> settings, String name, String defaultValue)
    {
        Object value = settings.get(name);
        if (value == null || StringUtils.isBlank(value.toString())) {
            settings.put(name, defaultValue);
        }
    }

    /**
     * Reload the Hibernate setup.
     * <p>
     * This method is synchronized to make sure that it's only executed once at a time.
     * 
     * @since 11.5RC1
     */
    public void build()
    {
        this.lock.writeLock().lock();

        try {
            // Check if it's a reload
            if (this.sessionFactory != null) {
                disposeSessionFactory();
            }

            createSessionFactory();
        } finally {
            this.lock.writeLock().unlock();
        }
    }

    /**
     * Indicate whether the current thread is initializing (or reloading, see {@link #build()}) the store, in which case
     * the store can't be used yet: loading a document from this thread would initialize it again.
     *
     * @return {@code true} if the current thread is initializing the store
     * @since 19.0.0RC1
     */
    public boolean isInitializing()
    {
        return this.lock.isWriteLockedByCurrentThread();
    }

    @Override
    public void dispose() throws ComponentLifecycleException
    {
        disposeSessionFactory();
    }

    /**
     * @return the Hibernate configuration
     */
    public Configuration getConfiguration()
    {
        return this.configuration;
    }

    /**
     * Retrieve the current database product name.
     * <p>
     * Note that the database product name is cached for improved performances.
     * </p>
     *
     * @return the database product name, see {@link DatabaseProduct}
     * @since 4.0M1
     */
    public DatabaseProduct getDatabaseProductName()
    {
        if (this.databaseProductCache == DatabaseProduct.UNKNOWN) {
            if (getSessionFactory() != null) {
                DatabaseMetaData metaData = getDatabaseMetaData();
                if (metaData != null) {
                    try {
                        this.databaseProductCache = DatabaseProduct.toProduct(metaData.getDatabaseProductName());
                    } catch (SQLException ignored) {
                        // do not care, return UNKNOWN
                    }
                } else {
                    // do not care, return UNKNOWN
                }
            } else {
                // Not initialized yet so we can't use the actual database product, try to deduce it from the configured
                // driver
                String connectionURL = HibernateConnectionSetting.URL.getValue(this.configuration);
                this.databaseProductCache = DatabaseProduct.toProduct(extractJDBCConnectionURLScheme(connectionURL));
            }
        }

        return this.databaseProductCache;
    }

    /**
     * @return the Hibernate adapter
     * @throws HibernateException when failing to get the adapter
     */
    public HibernateAdapter getAdapter() throws HibernateException
    {
        if (this.adapter == null) {
            this.adapter = createHibernateAdapter();
        }

        return this.adapter;
    }

    private synchronized HibernateAdapter createHibernateAdapter()
    {
        // Gather metadata about the database
        DatabaseMetaData metadata = getDatabaseMetaData();

        // Ask the various factories for adapters matching the metadata and configuration
        for (HibernateAdapterFactory factory : this.adapterFactories) {
            Optional<HibernateAdapter> newAdapter = factory.createHibernateAdapter(metadata, getConfiguration());

            // If a matching adapter was found, stop searching
            if (newAdapter.isPresent()) {
                return newAdapter.get();
            }
        }

        // Fallback on the default adapter if no specific one could be found
        return this.defaultHibernateAdapterProvider.get();
    }

    private String extractJDBCConnectionURLScheme(String fullConnectionURL)
    {
        // Format of a JDBC URL is always: "jdbc:<db scheme>:..."
        return StringUtils.split(fullConnectionURL, ':')[1];
    }

    /**
     * Retrieve metadata about the database used (name, version, etc).
     * <p>
     * Note that the database metadata is not cached and it's retrieved at each call. If all you need is the database
     * product name you should use {@link #getDatabaseProductName()} instead, which is cached.
     * </p>
     *
     * @return the database meta data or null if an error occurred
     * @since 6.1M1
     */
    public DatabaseMetaData getDatabaseMetaData()
    {
        try (SessionImplementor session = (SessionImplementor) getSessionFactory().openSession()) {
            JdbcConnectionAccess jdbcConnectionAccess = session.getJdbcConnectionAccess();

            try (Connection connection = jdbcConnectionAccess.obtainConnection()) {
                return connection.getMetaData();
            } catch (SQLException e) {
                // Log something ?
            }
        }

        return null;
    }

    /**
     * @return the {@link Metadata} corresponding to the configuration
     * @since 11.5RC1
     */
    public Metadata getConfigurationMetadata()
    {
        return this.configuredMetadata;
    }

    /**
     * @since 11.5RC1
     */
    public void setWiki(MetadataBuilder builder, String wikiId)
    {
        String databaseName = getAdapter().getDatabaseFromWikiName(wikiId);

        if (getAdapter().isCatalog()) {
            builder.applyImplicitCatalogName(databaseName);
        } else {
            builder.applyImplicitSchemaName(databaseName);
        }
    }

    /**
     * @since 11.5RC1
     */
    public Metadata getMetadata(String className, String customMapping, String wikiId)
    {
        MetadataSources builder = new MetadataSources();

        builder.addInputStream(
            new ByteArrayInputStream(makeMapping(className, customMapping).getBytes(StandardCharsets.UTF_8)));

        MetadataBuilder metadataBuilder = builder.getMetadataBuilder();

        if (wikiId != null) {
            setWiki(metadataBuilder, wikiId);
        }

        return metadataBuilder.build();
    }

    /**
     * Build a new XML string to define the provided mapping. Since 4.0M1, the ids are longs, and a conditional mapping
     * is made for Oracle.
     *
     * @param className the name of the class to map.
     * @param customMapping the custom mapping
     * @return a XML definition for the given mapping, using XWO_ID column for the object id.
     * @since 11.5RC1
     */
    public String makeMapping(String className, String customMapping)
    {
        DatabaseProduct databaseProduct = getDatabaseProductName();

        return new StringBuilder(2000).append("<?xml version=\"1.1\" encoding=\"UTF-8\"?>\n")
            .append("<!DOCTYPE hibernate-mapping PUBLIC\n").append("\t\"-//Hibernate/Hibernate Mapping DTD//EN\"\n")
            .append("\t\"http://www.hibernate.org/dtd/hibernate-mapping-3.0.dtd\">\n").append("<hibernate-mapping>")
            .append("<class entity-name=\"").append(className).append("\" table=\"")
            .append(toDynamicMappingTableName(className)).append("\">\n")
            .append(" <id name=\"id\" type=\"long\" unsaved-value=\"any\">\n")
            .append("   <column name=\"XWO_ID\" not-null=\"true\" ")
            .append((databaseProduct == DatabaseProduct.ORACLE) ? "sql-type=\"integer\" " : "")
            .append("/>\n   <generator class=\"assigned\" />\n").append(" </id>\n").append(customMapping)
            .append("</class>\n</hibernate-mapping>").toString();
    }

    /**
     * Return the name generated for a dynamic mapped object.
     *
     * @param className the classname of the object.
     * @return a name in the form xwikicustom_space_class
     * @since 11.5RC1
     */
    public String toDynamicMappingTableName(String className)
    {
        return "xwikicustom_" + className.replace(".", "_");
    }

    /**
     * @return a singleton instance of the configured {@link Dialect}
     */
    public Dialect getDialect()
    {
        if (this.dialect == null) {
            JdbcServices jdbcServices = this.standardRegistry.getService(JdbcServices.class);
            this.dialect = jdbcServices.getDialect();
        }

        return this.dialect;
    }

    /**
     * Set the current wiki in the passed session.
     * 
     * @param session the Hibernate session
     * @throws XWikiException when failing to switch wiki
     */
    public void setWiki(Session session) throws XWikiException
    {
        setWiki(session, this.wikis.getCurrentWikiId());
    }

    /**
     * Set the passed wiki in the passed session
     *
     * @param session the Hibernate session
     * @param wikiId the id of the wiki to switch to
     * @throws XWikiException when failing to switch wiki
     */
    public void setWiki(Session session, String wikiId) throws XWikiException
    {
        try {
            this.logger.debug("Set the right catalog in the session [{}]", wikiId);

            // Switch the database only if we did not switched on it last time
            if (wikiId != null) {
                String databaseName = getAdapter().getDatabaseFromWikiName(wikiId);
                String escapedDatabaseName = getAdapter().escapeDatabaseName(databaseName);

                DatabaseProduct product = getDatabaseProductName();
                if (DatabaseProduct.ORACLE == product) {
                    executeStatement("alter session set current_schema = " + escapedDatabaseName, session);
                } else if (DatabaseProduct.DERBY == product || DatabaseProduct.HSQLDB == product
                    || DatabaseProduct.DB2 == product || DatabaseProduct.H2 == product) {
                    executeStatement("SET SCHEMA " + escapedDatabaseName, session);
                } else if (DatabaseProduct.POSTGRESQL == product && getAdapter().isConfiguredInSchemaMode()) {
                    executeStatement("SET search_path TO " + escapedDatabaseName, session);
                } else {
                    session.doWork(connection -> {
                        String catalog = connection.getCatalog();
                        catalog = (catalog == null) ? null : catalog.replace('_', '-');
                        if (!databaseName.equals(catalog)) {
                            connection.setCatalog(databaseName);
                        }
                    });
                }

                session.setProperty("xwiki.database", databaseName);
            }
        } catch (Exception e) {
            // close session with rollback to avoid further usage
            endTransaction(false);

            Object[] args = {wikiId};
            throw new XWikiException(XWikiException.MODULE_XWIKI_STORE,
                XWikiException.ERROR_XWIKI_STORE_HIBERNATE_SWITCH_DATABASE, "Exception while switching to wiki {0}", e,
                args);
        }
    }

    /**
     * @return the current {@link Session} or null
     */
    public Session getCurrentSession()
    {
        ExecutionContext context = this.execution.getContext();

        if (context != null) {
            Session session = (Session) context.getProperty(CONTEXT_SESSION);

            // Make sure we are in this mode
            try {
                if (session != null) {
                    session.setHibernateFlushMode(FlushMode.COMMIT);
                }
            } catch (org.hibernate.SessionException ex) {
                session = null;
            }

            return session;
        }

        return null;
    }

    /**
     * @param session the new current {@link Session}
     */
    public void setCurrentSession(Session session)
    {
        ExecutionContext context = this.execution.getContext();

        if (session == null) {
            context.removeProperty(CONTEXT_SESSION);
        } else {
            context.setProperty(CONTEXT_SESSION, session);
        }
    }

    /**
     * @return the current {@link Transaction} or null
     */
    public Transaction getCurrentTransaction()
    {
        ExecutionContext context = this.execution.getContext();

        return (Transaction) context.getProperty(CONTEXT_TRANSACTION);
    }

    /**
     * @param transaction the new current {@link Transaction}
     */
    public void setCurrentTransaction(Transaction transaction)
    {
        ExecutionContext context = this.execution.getContext();

        if (transaction == null) {
            context.removeProperty(CONTEXT_TRANSACTION);
        } else {
            context.setProperty(CONTEXT_TRANSACTION, transaction);
        }
    }

    /**
     * Begins a transaction with a specific SessionFactory.
     *
     * @return true if a new transaction has been created, false otherwise.
     * @throws XWikiException if an error occurs while retrieving or creating a new session and transaction.
     */
    public boolean beginTransaction() throws XWikiException
    {
        return beginTransaction(null);
    }

    /**
     * Begins a transaction with a specific SessionFactory.
     *
     * @param sfactory the session factory used to begin a new session if none are available
     * @return true if a new transaction has been created, false otherwise.
     * @throws XWikiException if an error occurs while retrieving or creating a new session and transaction.
     */
    public boolean beginTransaction(SessionFactory sfactory) throws XWikiException
    {
        Transaction transaction = getCurrentTransaction();
        Session session = getCurrentSession();

        // XWiki uses a new Session for a new Transaction so we need to keep both in sync and thus we check if that's
        // the case. If it isn't it means some code is faulty somewhere.
        if (((session == null) && (transaction != null)) || ((transaction == null) && (session != null))) {
            this.logger.warn("Incompatible session [{}] and transaction [{}] status", session, transaction);

            // TODO: Fix this problem, don't ignore it!
            return false;
        }

        String contextWikiId = this.wikis.getCurrentWikiId();

        if (session != null) {
            String sessionDatabase = (String) session.getProperties().get("xwiki.database");
            String contextDatabase = getAdapter().getDatabaseFromWikiName(contextWikiId);

            // The current context is trying to manipulate a database different from the one in the current session
            if (!Objects.equals(sessionDatabase, contextDatabase)) {
                Object[] args = {contextWikiId};
                throw new XWikiException(XWikiException.MODULE_XWIKI_STORE,
                    XWikiException.ERROR_XWIKI_STORE_HIBERNATE_SWITCH_DATABASE,
                    "Cannot switch to database {0} in an existing session", null, args);
            }

            this.logger.debug("Taking session from context [{}]", session);
            this.logger.debug("Taking transaction from context [{}]", transaction);

            return false;
        }

        // We should not try to access the schema/database which is not a registered wiki
        try {
            if (!this.wikis.isMainWiki(contextWikiId) && this.wikis.getById(contextWikiId) == null) {
                throw new XWikiException(XWikiException.MODULE_XWIKI, XWikiException.ERROR_XWIKI_DOES_NOT_EXIST,
                    "No wiki with id [" + contextWikiId + "] could be found");
            }
        } catch (WikiManagerException e) {
            throw new XWikiException("Failed to load the wiki descriptor", e);
        }

        // Makes sure the database is initialized/migrated
        // Doing it before creating a new session because:
        // * we don't need one for that
        // * it seems MySQL does not like having changes in the tables structure during a session (even if those change
        // are not done as part of this session, just at the same time)
        try {
            getDataMigrationManager().checkDatabase();
        } catch (Exception e) {
            throw new XWikiException(XWikiException.MODULE_XWIKI_STORE,
                XWikiException.ERROR_XWIKI_STORE_HIBERNATE_SWITCH_DATABASE, "Exception while initializing the database",
                e);
        }

        // session is obviously null here
        this.logger.debug("Trying to get session from pool");
        if (sfactory == null) {
            session = getSessionFactory().openSession();
        } else {
            session = sfactory.openSession();
        }

        this.logger.debug("Taken session from pool [{}]", session);

        // Put back legacy feature to the Hibernate session
        if (session instanceof SessionImplementor sessionImplementor) {
            session = new LegacySessionImplementor(sessionImplementor, this.loggerConfiguration);
        }

        transaction = openTransaction(session);

        setCurrentSession(session);
        setCurrentTransaction(transaction);

        // during #setDatabase, the transaction and the session will be closed if the database could not be
        // safely accessed due to version mismatch
        setWiki(session);

        return true;
    }

    /**
     * @since 11.5RC1
     */
    public SessionFactory getSessionFactory()
    {
        this.lock.readLock().lock();

        try {
            return this.sessionFactory;
        } finally {
            this.lock.readLock().unlock();
        }
    }

    private Transaction openTransaction(Session session)
    {
        this.logger.debug("Trying to open transaction");

        try {
            Transaction transaction = session.beginTransaction();

            this.logger.debug("Opened transaction [{}]", transaction);

            return transaction;
        } catch (RuntimeException e) {
            // The caller never gets that session, so nobody else is going to close it
            closeSession(session);

            throw e;
        }
    }

    /**
     * Ends a transaction and close the session.
     *
     * @param commit should we commit or not
     */
    public void endTransaction(boolean commit)
    {
        Session session = null;
        try {
            session = getCurrentSession();
            Transaction transaction = getCurrentTransaction();
            setCurrentSession(null);
            setCurrentTransaction(null);

            if (transaction != null) {
                this.logger.debug("Releasing hibernate transaction [{}]", transaction);

                if (commit) {
                    if (transaction.getRollbackOnly()) {
                        throw new HibernateException(
                            "The transaction [" + transaction + "] has been unexpectedly marked as rollback only");
                    }

                    transaction.commit();
                } else {
                    transaction.rollback();
                }
            }
        } catch (HibernateException e) {
            // Ensure the original cause will get printed.
            throw new HibernateException(
                "Failed to commit or rollback transaction. Root cause [" + getExceptionMessage(e) + "]", e);
        } finally {
            closeSession(session);
        }
    }

    /**
     * Hibernate and JDBC will wrap the exception thrown by the trigger in another exception (the
     * java.sql.BatchUpdateException) and this exception is sometimes wrapped again. Also the
     * java.sql.BatchUpdateException stores the underlying trigger exception in the nextException and not in the cause
     * property. The following method helps you to get to the underlying trigger message.
     */
    private String getExceptionMessage(Throwable t)
    {
        StringBuilder sb = new StringBuilder();
        Throwable next = null;
        for (Throwable current = t; current != null; current = next) {
            next = current.getCause();
            if (next == current) {
                next = null;
            }
            if (current instanceof SQLException sx) {
                while (sx.getNextException() != null) {
                    sx = sx.getNextException();
                    sb.append("\nSQL next exception = [").append(sx).append(']');
                }
            }
        }

        return sb.toString();
    }

    /**
     * Allows to shut down the hibernate configuration Closing all pools and connections.
     * 
     * @deprecated automatically done when the component is disposed
     */
    @Deprecated
    public void shutdownHibernate()
    {
        // Close all connections
        disposeSessionFactory();
    }

    /**
     * Closes the hibernate session.
     *
     * @param session the sessions to close
     * @throws HibernateException
     */
    private void closeSession(Session session)
    {
        if (session != null) {
            session.close();
        }
    }

    /**
     * Execute an SQL statement using Hibernate.
     *
     * @param sql the SQL statement to execute
     * @param session the Hibernate Session in which to execute the statement
     */
    private void executeStatement(final String sql, Session session)
    {
        session.doWork(new Work()
        {
            @Override
            public void execute(Connection connection) throws SQLException
            {
                try (Statement stmt = connection.createStatement()) {
                    stmt.execute(sql);
                }
            }
        });
    }

    /**
     * Automatically update the current database schema to contains what's defined in standard metadata.
     * 
     * @throws HibernateStoreException when failing to update the database
     * @since 11.6RC1
     */
    public void updateDatabase(String wikiId) throws HibernateStoreException
    {
        MetadataBuilder metadataBuilder = this.metadataSources.getMetadataBuilder();

        // Associate the metadata with a specific wiki
        setWiki(metadataBuilder, wikiId);

        getAdapter().updateDatabase(metadataBuilder.build());

        // Workaround Hibernate bug which does not create the required sequence in some databases
        createSequenceIfMissing(wikiId);
    }

    private <T, E> T executeNative(String sqlString, Class<E> resultClass, Function<NativeQuery<E>, T> function)
    {
        try (Session session = getSessionFactory().openSession()) {
            NativeQuery<E> query = session.createNativeQuery(sqlString, resultClass);

            return function.apply(query);
        }
    }

    private Iterable<SequenceInformation> getSchemaSequences(String schemaName) throws SQLException
    {
        try (SessionImplementor session = (SessionImplementor) getSessionFactory().openSession()) {
            JdbcConnectionAccess jdbcConnectionAccess = session.getJdbcConnectionAccess();

            try (Connection connection = jdbcConnectionAccess.obtainConnection()) {
                JdbcEnvironment jdbcEnvironment = this.standardRegistry.getService(JdbcEnvironment.class);

                ExtractionContext extractionContext = new ExtractionContext.EmptyExtractionContext()
                {
                    @Override
                    public Connection getJdbcConnection()
                    {
                        return connection;
                    }

                    @Override
                    public JdbcEnvironment getJdbcEnvironment()
                    {
                        return jdbcEnvironment;
                    }

                    @Override
                    public Identifier getDefaultSchema()
                    {
                        return Identifier.toIdentifier(schemaName);
                    }
                };

                return getDialect().getSequenceInformationExtractor().extractMetadata(extractionContext);
            }
        }
    }

    private List<String> getOracleSequences(String schemaName)
    {
        return executeNative(
            String.format("select SEQUENCE_NAME from all_sequences where SEQUENCE_OWNER = '%s'",
                schemaName.toUpperCase()),
            String.class, NativeQuery::getResultList);
    }

    /**
     * In the Hibernate mapping file for XWiki we use a "native" generator for some tables (deleted document and deleted
     * attachments for example - The reason we use generated ids and not custom computed ones is because we don't need
     * to address rows from these tables). For a lot of databases engines the Dialect uses an Identity Generator (when
     * the DB supports it). PostgreSQL and Oracle don't support it and Hibernate defaults to a Sequence Generator which
     * uses a sequence named "hibernate_sequence" by default. Hibernate will normally create such a sequence
     * automatically when updating the schema (see #getSchemaUpdateScript) but because of
     * https://hibernate.atlassian.net/browse/HHH-13464 if the sequence exist on any schema it won't create it.
     * 
     * @param wikiId the identifier of the wiki
     */
    private void createSequenceIfMissing(String wikiId)
    {
        // There's no issue with catalog based databases, only with schemas.
        if (!getAdapter().isCatalog()
            && getDialect().getNativeValueGenerationStrategy() == GenerationType.SEQUENCE) {
            String schemaName = getAdapter().getDatabaseFromWikiName(wikiId);

            boolean ignoreError = false;

            // Check if the sequence already exist
            try {
                DatabaseProduct product = getDatabaseProductName();
                if (product == DatabaseProduct.ORACLE) {
                    // Oracle does not provide any information about the sequence schema when using standard Hibernate
                    // API
                    List<String> sequences = getOracleSequences(schemaName);

                    if (sequences.contains("HIBERNATE_SEQUENCE")) {
                        // The sequence already exist, no need to create it
                        return;
                    }
                } else {
                    Iterable<SequenceInformation> sequences = getSchemaSequences(schemaName);

                    for (SequenceInformation sequence : sequences) {
                        QualifiedSequenceName sequenceName = sequence.getSequenceName();
                        if ("hibernate_sequence".equalsIgnoreCase(sequenceName.getSequenceName().getCanonicalName())
                            && sequenceName.getSchemaName() != null
                            && sequenceName.getSchemaName().getCanonicalName().equals(schemaName)) {
                            // The sequence already exist, no need to create it
                            return;
                        }
                    }
                }
            } catch (Exception e) {
                this.logger.warn(
                    "Failed to get the sequences of the schema [{}]: [{}]. Trying to create hibernate_sequence anyway.",
                    schemaName, ExceptionUtils.getRootCauseMessage(e));

                // Ignore errors in the log during the creation of the sequence since we know it can fail and we
                // don't want to show false positives to the user.
                ignoreError = true;
            }

            // Try to create the Hibernate sequence
            try (Session session = getSessionFactory().openSession()) {
                Transaction transaction = session.beginTransaction();
                session.createNativeMutationQuery(String.format("create sequence %s.hibernate_sequence", schemaName))
                    .executeUpdate();
                transaction.commit();
            } catch (Exception e) {
                if (!ignoreError) {
                    this.logger.error("Failed to create the hibernate_sequence", e);
                }
            }
        }
    }

    /**
     * Allows to update the schema to match the Hibernate mapping
     *
     * @param wikiId the identifier of the wiki to update
     * @param force defines whether or not to force the update despite the xwiki.cfg settings
     * @throws HibernateStoreException when failing to update the database
     * @since 11.6RC1
     */
    public synchronized void updateDatabase(String wikiId, boolean force) throws HibernateStoreException
    {
        // We don't update the database if the XWiki hibernate config parameter says not to update
        if (!force && !this.hibernateConfiguration.isUpdateSchema()) {
            this.logger.debug("Database update deactivated for wiki [{}]", wikiId);
            return;
        }

        this.logger.info("Updating database for wiki [{}]...", wikiId);

        try {
            updateDatabase(wikiId);
        } finally {
            this.logger.info("Database update for wiki [{}] done", wikiId);
        }
    }

    /**
     * @since 11.6RC1
     */
    public String getConfiguredColumnName(PersistentClass persistentClass, String propertyName)
    {
        String columnName = null;

        if (propertyName != null) {
            // FIXME: remove when https://hibernate.atlassian.net/browse/HHH-14627
            // (org.hibernate.mapping.PersistentClass#getProperty does not support composite ids) is fixed
            KeyValue identifier = persistentClass.getIdentifier();
            if (identifier instanceof org.hibernate.mapping.Component component) {
                for (Property property : component.getProperties()) {
                    if (property.getName().equals(propertyName)) {
                        return getConfiguredColumnName(property);
                    }
                }
            }

            return getConfiguredColumnName(persistentClass.getProperty(propertyName));
        }

        return columnName;
    }

    /**
     * @since 13.4
     * @since 12.10.8
     */
    public String getConfiguredColumnName(Property property)
    {
        Column column = property.getColumns().get(0);

        return getConfiguredColumnName(column);
    }

    /**
     * @since 13.2RC1
     */
    public String getConfiguredColumnName(Column column)
    {
        // The case of the column name in the database depends on the database (whatever the case used in the mapping)
        return getAdapter().getColumnName(column.getName());
    }

    /**
     * Execute the passed function with the {@link DatabaseMetaData} {@link ResultSet} corresponding to the passed
     * entity and property.
     * 
     * @param <R> the type of the return
     * @param entityType the mapping
     * @param propertyName the name of the property in the class (can be null to get a {@link ResultSet} of the table)
     * @param def the default value to return
     * @param function the function to execute
     * @return the result of the function execution
     * @since 11.6RC1
     */
    public <R> R metadataTableOrColumn(Class<?> entityType, String propertyName, R def, ResultSetFunction<R> function)
    {
        // retrieve the database name from the context
        final String databaseName = getAdapter().getDatabaseFromWikiName();

        PersistentClass persistentClass = getConfigurationMetadata().getEntityBinding(entityType.getName());

        final String tableName = getAdapter().getTableName(persistentClass);

        final String columnName = getConfiguredColumnName(persistentClass, propertyName);

        return metadata(def, (databaseMetaData, session) -> {
            ResultSet resultSet;

            String name = databaseName;

            if (columnName != null) {
                if (getAdapter().isCatalog()) {
                    resultSet = databaseMetaData.getColumns(name, null, tableName, columnName);
                } else {
                    resultSet = databaseMetaData.getColumns(null, name, tableName, columnName);
                }
            } else {
                if (getAdapter().isCatalog()) {
                    resultSet = databaseMetaData.getTables(name, null, tableName, null);
                } else {
                    resultSet = databaseMetaData.getTables(null, name, tableName, null);
                }
            }

            try {
                // next will return false if the resultSet is empty.
                if (resultSet.next()) {
                    return function.apply(resultSet);
                }
            } finally {
                resultSet.close();
            }

            return def;
        });
    }

    /**
     * Execute the passed function with the {@link DatabaseMetaData}.
     * 
     * @param <R> the type of the return
     * @param def the default value to return
     * @param function the function to execute
     * @return the result of the function execution
     * @since 11.6RC1
     */
    public <R> R metadata(R def, DatabaseMetaDataFunction<R> function)
    {
        R result = def;

        try (SessionImplementor session = (SessionImplementor) getSessionFactory().openSession()) {
            JdbcConnectionAccess jdbcConnectionAccess = session.getJdbcConnectionAccess();

            try (Connection connection = jdbcConnectionAccess.obtainConnection()) {
                DatabaseMetaData databaseMetaData = connection.getMetaData();

                return function.apply(databaseMetaData, session);
            }
        } catch (SQLException e) {
            this.logger.error("Error while extracting metadata", e);
        }

        return result;
    }

    /**
     * @param column the column
     * @return the length of the column, or the Hibernate default length if none is explicitly set
     * @since 19.0.0RC1
     */
    public static int getLength(Column column)
    {
        Long length = column.getLength();

        return length != null ? length.intValue() : (int) Size.DEFAULT_LENGTH;
    }

    public int getLimitSize(Class<?> entityType, String propertyName)
    {
        int result = metadataTableOrColumn(entityType, propertyName, -1, resultSet -> resultSet.getInt("COLUMN_SIZE"));

        if (result == -1) {
            PersistentClass persistentClass = getConfigurationMetadata().getEntityBinding(entityType.getName());
            Column column2 = persistentClass.getProperty(propertyName).getColumns().get(0);
            result = getLength(column2);
            this.logger.warn(
                "Error while getting the size limit for entity [{}] and propertyName [{}]. "
                    + "The length value set by hibernate [{}] will be used.",
                entityType.getName(), propertyName, result);
        }

        return result;
    }

    /**
     * @since 11.5RC1
     */
    public boolean tableExists(Class<?> entityClass)
    {
        return metadataTableOrColumn(entityClass, null, false, resultSet -> true);
    }

    /**
     * @since 11.6RC1
     */
    public boolean isWikiDatabaseExist(String wikiName)
    {
        final String databaseName = getAdapter().getDatabaseFromWikiName(wikiName);

        if (getAdapter().isCatalog()) {
            return isCatalogExist(databaseName);
        } else {
            return isSchemaExist(databaseName);
        }
    }

    /**
     * @since 11.6RC1
     */
    public boolean isCatalogExist(String catalogName)
    {
        return metadata(false, (metadata, session) -> {
            try (ResultSet catalogs = metadata.getCatalogs()) {
                while (catalogs.next()) {
                    if (catalogName.equalsIgnoreCase(catalogs.getString("TABLE_CAT"))) {
                        return true;
                    }
                }
            }

            return false;
        });
    }

    /**
     * @since 11.6RC1
     */
    public boolean isSchemaExist(String schemaName)
    {
        return metadata(false, (metadata, session) -> {
            try (ResultSet schemas = this.configurationCatalog != null
                ? metadata.getSchemas(this.configurationCatalog, null) : metadata.getSchemas()) {
                while (schemas.next()) {
                    if (schemaName.equalsIgnoreCase(schemas.getString("TABLE_SCHEM"))) {
                        return true;
                    }
                }
            }

            return false;
        });
    }
}
