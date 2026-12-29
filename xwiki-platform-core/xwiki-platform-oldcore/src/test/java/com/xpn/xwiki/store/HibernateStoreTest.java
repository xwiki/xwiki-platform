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
package com.xpn.xwiki.store;

import java.lang.reflect.Field;
import java.sql.SQLException;
import java.util.Properties;

import org.hibernate.HibernateException;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.hibernate.mapping.Column;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.component.util.ReflectionUtils;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.environment.Environment;
import org.xwiki.logging.LoggerConfiguration;
import org.xwiki.store.hibernate.HibernateAdapter;
import org.xwiki.test.annotation.AfterComponent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;

import com.xpn.xwiki.internal.store.hibernate.HibernateConfiguration;
import com.xpn.xwiki.internal.store.hibernate.HibernateStore;
import com.xpn.xwiki.internal.store.hibernate.LongTextTypeContributor;
import com.xpn.xwiki.internal.store.hibernate.OracleTemporaryTableInsertStrategy;
import com.xpn.xwiki.internal.store.hibernate.OracleTemporaryTableMutationStrategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ComponentTest
class HibernateStoreTest
{
    @InjectMockComponents
    private HibernateStore store;

    @MockComponent
    private Execution execution;

    @MockComponent
    private Environment environment;

    @MockComponent
    private HibernateConfiguration configuration;

    @MockComponent
    private LoggerConfiguration loggerConfiguration;

    @MockComponent
    private WikiDescriptorManager wikis;

    @Mock
    private Transaction transaction;

    @AfterComponent
    void afterComponent()
    {
        when(this.configuration.getPath()).thenReturn("/WEB-INF/hibernate.cfg.xml");
        when(this.environment.getResource("/WEB-INF/hibernate.cfg.xml")).thenReturn(getClass().getResource("/hibernate.cfg.xml"));
        when(this.loggerConfiguration.isDeprecatedLogEnabled()).thenReturn(true);
    }

    @BeforeEach
    void before()
    {
        ExecutionContext executionContext = mock(ExecutionContext.class);
        when(this.execution.getContext()).thenReturn(executionContext);
        when(executionContext.getProperty("hibtransaction")).thenReturn(this.transaction);
    }

    @Test
    void endTransactionWhenSQLBatchUpdateExceptionThrown()
    {
        SQLException sqlException2 = new SQLException("sqlexception2");
        sqlException2.setNextException(new SQLException("nextexception2"));

        SQLException sqlException1 = new SQLException("sqlexception1");
        sqlException1.initCause(sqlException2);
        sqlException1.setNextException(new SQLException("nextexception1"));

        doThrow(new HibernateException("exception1", sqlException1)).when(this.transaction).commit();

        Throwable exception = assertThrows(HibernateException.class, () -> {
            this.store.endTransaction(true);
        });
        assertEquals("Failed to commit or rollback transaction. Root cause [\n"
            + "SQL next exception = [java.sql.SQLException: nextexception1]\n"
            + "SQL next exception = [java.sql.SQLException: nextexception2]]", exception.getMessage());
    }

    @Test
    void beginTransactionWhenTheTransactionCannotBeOpened()
    {
        ExecutionContext executionContext = new ExecutionContext();
        when(this.execution.getContext()).thenReturn(executionContext);
        when(this.wikis.getCurrentWikiId()).thenReturn("wiki");
        when(this.wikis.isMainWiki("wiki")).thenReturn(true);
        HibernateException exception = new HibernateException("No connection");
        Session session = mock();
        when(session.beginTransaction()).thenThrow(exception);
        SessionFactory sessionFactory = mock();
        when(sessionFactory.openSession()).thenReturn(session);

        HibernateException actual =
            assertThrows(HibernateException.class, () -> this.store.beginTransaction(sessionFactory));

        assertSame(exception, actual);
        // The session is closed and forgotten
        assertNull(this.store.getCurrentSession());
        assertNull(this.store.getCurrentTransaction());
        verify(session).close();
    }

    @Test
    void getDatabaseProductNameWhenNoSessionFactory() throws Exception
    {
        Field field = ReflectionUtils.getField(this.store.getClass(), "configuration");
        field.setAccessible(true);
        Configuration storeConfiguration = (Configuration) field.get(this.store);
        Properties properties = new Properties();
        properties.setProperty("hibernate.connection.url", "jdbc:mysql://localhost/xwiki?useSSL=false");
        storeConfiguration.addProperties(properties);

        assertEquals(DatabaseProduct.MYSQL, this.store.getDatabaseProductName());
    }

    @Test
    void getDatabaseProductNameWhenNoSessionFactoryAndStandardSetting() throws Exception
    {
        Field field = ReflectionUtils.getField(this.store.getClass(), "configuration");
        field.setAccessible(true);
        Configuration storeConfiguration = (Configuration) field.get(this.store);
        Properties properties = new Properties();
        properties.setProperty("jakarta.persistence.jdbc.url", "jdbc:postgresql://localhost/xwiki");
        storeConfiguration.addProperties(properties);

        assertEquals(DatabaseProduct.POSTGRESQL, this.store.getDatabaseProductName());
    }

    @Test
    void getConfiguredColumnNameUsesTheCaseOfTheDatabase()
    {
        HibernateAdapter adapter = mock(HibernateAdapter.class);
        when(adapter.getColumnName("ase_page")).thenReturn("ASE_PAGE");
        ReflectionUtils.setFieldValue(this.store, "adapter", adapter);

        assertEquals("ASE_PAGE", this.store.getConfiguredColumnName(new Column("ase_page")));
    }

    @Test
    void initializeUsesTheLegacySequenceNamingStrategyByDefault()
    {
        // Existing databases contain a single hibernate_sequence sequence, incremented by 1
        assertEquals("legacy",
            this.store.getConfiguration().getProperty("hibernate.id.db_structure_naming_strategy"));
    }

    @Test
    void buildPassesTheDeprecatedLogConfigurationToLongTextTypeContributor() throws Exception
    {
        when(this.environment.getResource("/WEB-INF/hibernate.cfg.xml"))
            .thenReturn(getClass().getResource("/hibernate-hsqldb.cfg.xml"));
        this.store.initialize();

        // The configuration may read the wiki preferences, which can't be loaded before the store is built
        verify(this.loggerConfiguration, never()).isDeprecatedLogEnabled();

        this.store.build();

        try {
            assertEquals("true",
                this.store.getSessionFactory().getProperties().get(LongTextTypeContributor.DEPRECATED_LOG_ENABLED));
        } finally {
            this.store.dispose();
        }
    }

    @Test
    void initializeUsesTheLegacyWrapperArrayHandlingByDefault()
    {
        // Byte[] and Character[] properties (wrapper-binary and wrapper-characters types) are stored like byte[] and
        // char[]
        assertEquals("LEGACY", this.store.getConfiguration().getProperty("hibernate.type.wrapper_array_handling"));
    }

    @Test
    void initializeUsesTheOracleTemporaryTableStrategiesOnOracle() throws Exception
    {
        when(this.environment.getResource("/WEB-INF/hibernate.cfg.xml"))
            .thenReturn(getClass().getResource("/hibernate-oracle.cfg.xml"));
        this.store.initialize();

        // The temporary tables must be found from the schema of any wiki
        assertEquals(OracleTemporaryTableMutationStrategy.class.getName(),
            this.store.getConfiguration().getProperty("hibernate.query.mutation_strategy"));
        assertEquals(OracleTemporaryTableInsertStrategy.class.getName(),
            this.store.getConfiguration().getProperty("hibernate.query.insert_strategy"));
    }

    @Test
    void initializeKeepsTheDefaultMutationStrategiesOnOtherDatabases()
    {
        // The test configuration uses HSQLDB, whose default strategies create their temporary tables when needed
        assertNull(this.store.getConfiguration().getProperty("hibernate.query.mutation_strategy"));
        assertNull(this.store.getConfiguration().getProperty("hibernate.query.insert_strategy"));
    }
}
