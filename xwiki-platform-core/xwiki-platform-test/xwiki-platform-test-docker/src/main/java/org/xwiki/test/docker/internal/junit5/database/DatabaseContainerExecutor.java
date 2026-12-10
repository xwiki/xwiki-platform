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
package org.xwiki.test.docker.internal.junit5.database;

import java.lang.module.ModuleDescriptor;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.containers.MariaDBContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.oracle.OracleContainer;
import org.xwiki.test.docker.internal.junit5.AbstractContainerExecutor;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.database.Database;
import org.xwiki.test.integration.maven.MavenResolver;
import org.xwiki.test.junit5.RuntimeUtils;

import static org.xwiki.test.docker.junit5.database.Database.MARIADB;
import static org.xwiki.test.docker.junit5.database.Database.MYSQL;

/**
 * Create and execute the Docker database container for the tests.
 *
 * @version $Id$
 * @since 10.9
 */
public class DatabaseContainerExecutor extends AbstractContainerExecutor
{
    /**
     * The name of the Oracle pluggable database in which XWiki stores its data. It's the one created by default in the
     * {@code gvenzl/oracle-free} image, since creating another one adds minutes to the container startup.
     *
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 18.4.10
     * @since 17.10.16
     * @since 16.10.20
     */
    public static final String ORACLE_DATABASE = "FREEPDB1";

    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseContainerExecutor.class);

    private static final String SHELL = "sh";

    private static final String SHELL_COMMAND_OPTION = "-c";

    private static final String ORACLE_FASTSTART_SUFFIX = "-faststart";

    private static final String DBNAME = "xwiki";

    private static final String DBUSERNAME = DBNAME;

    private static final String DBPASSWORD = DBUSERNAME;

    /**
     * The Oracle administration user, whose password is the one given to the Oracle container.
     */
    private static final String ORACLE_SYSTEM_USERNAME = "system";

    /**
     * The SQL statements executed as {@code SYSTEM} in the XWiki pluggable database once the Oracle container is
     * started, to make the database usable by XWiki.
     * <ul>
     * <li>Give enough open cursors to avoid {@code ORA-01000: maximum open cursors exceeded} errors.</li>
     * <li>Allow the XWiki user to create and drop users, since XWiki stores each subwiki in its own Oracle user
     * (schema).</li>
     * </ul>
     */
    private static final List<String> ORACLE_SETUP_STATEMENTS = List.of(
        "ALTER SYSTEM SET open_cursors = 3000 SCOPE = BOTH",
        String.format("GRANT DBA TO %s", DBUSERNAME));

    /**
     * The user created by default by HSQLDB in a new database.
     */
    private static final String HSQLDB_USERNAME = "sa";

    private static final String HSQLDB_PASSWORD = "";

    /**
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     * @param mavenResolver the resolver to use to resolve the database artifacts
     * @throws Exception if the container fails to start
     * @since 18.7.0RC1
     */
    public void start(TestConfiguration testConfiguration, MavenResolver mavenResolver) throws Exception
    {
        switch (testConfiguration.getDatabase()) {
            case MYSQL:
                startMySQLContainer(testConfiguration);
                break;
            case MARIADB:
                startMariaDBContainer(testConfiguration);
                break;
            case POSTGRESQL:
                startPostgreSQLContainer(testConfiguration);
                break;
            case ORACLE:
                startOracleContainer(testConfiguration);
                break;
            case HSQLDB:
                if (testConfiguration.isDatabaseEmbedded()) {
                    // We don't need a Docker image/container since HSQLDB can work in embedded mode.
                    // It's configured automatically in the custom XWiki WAR.
                    // Thus, nothing to do here!
                    testConfiguration.getDatabase().setIP("localhost");
                } else {
                    // An embedded HSQLDB cannot be shared by several XWiki instances, so start it in server mode.
                    startHSQLDBServerContainer(testConfiguration, mavenResolver);
                }
                break;
            default:
                throw new RuntimeException(String.format("Database [%s] is not yet supported!",
                    testConfiguration.getDatabase()));
        }
    }

    /**
     * @param testConfiguration the configuration to build (database, debug mode, etc)
     */
    public void stop(TestConfiguration testConfiguration)
    {
        stopContainers();
    }

    private void startMySQLContainer(TestConfiguration testConfiguration) throws Exception
    {
        // docker run --net=xwiki-nw --name mysql-xwiki -v /my/own/mysql:/var/lib/mysql
        //     -e MYSQL_ROOT_PASSWORD=xwiki -e MYSQL_USER=xwiki -e MYSQL_PASSWORD=xwiki
        //     -e MYSQL_DATABASE=xwiki -d mysql:5.7 --character-set-server=utf8 --collation-server=utf8_bin
        //     --explicit-defaults-for-timestamp=1
        JdbcDatabaseContainer<?> databaseContainer;
        if (testConfiguration.getDatabaseTag() != null) {
            databaseContainer = new MySQLContainer<>(String.format("mysql:%s", testConfiguration.getDatabaseTag()));
        } else {
            // No tag specific, use "latest"
            databaseContainer = new MySQLContainer<>("mysql:latest");
        }
        startMySQLContainer(databaseContainer, testConfiguration, MYSQL);
    }

    private void startMySQLContainer(JdbcDatabaseContainer<?> databaseContainer, TestConfiguration testConfiguration,
        Database database)
        throws Exception
    {
        databaseContainer
            .withDatabaseName(DBNAME)
            .withUsername(DBUSERNAME)
            .withPassword(DBPASSWORD);

        mountDatabaseDataIfNeeded(databaseContainer, "./target/mysql", "/var/lib/mysql", testConfiguration);

        // Note: the "explicit-defaults-for-timestamp" parameter has been introduced in MySQL 5.6.6+ only and using it
        // in older versions make MySQL fail to start.
        Properties commands = new Properties();
        commands.setProperty("character-set-server", "utf8mb4");
        commands.setProperty("collation-server", "utf8mb4_bin");

        databaseContainer.withCommand(mergeCommands(commands, testConfiguration.getDatabaseCommands()));

        startDatabaseContainer(databaseContainer, 3306, testConfiguration);

        // Allow the XWiki user to create databases (ie create subwikis)
        grantMySQLPrivileges(databaseContainer, database);
    }

    private void grantMySQLPrivileges(JdbcDatabaseContainer<?> databaseContainer, Database database) throws Exception
    {
        // Retry several times, as we're getting some flickering from time to time with the message:
        //   ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: YES)
        LOGGER.info("Setting MySQL permissions to create subwikis");
        int maxRetries = 3;
        for (int i = 0; i < maxRetries + 1; i++) {
            // In order to avoid "Warning: Using a password on the command line interface can be insecure.", we
            // put the credentials in a file.
            databaseContainer.execInContainer(SHELL, SHELL_COMMAND_OPTION,
                String.format("echo '[client]\nuser = root\npassword = %s' > credentials.cnf", DBPASSWORD));
            Container.ExecResult result = databaseContainer.execInContainer(getCommandName(database),
                "--defaults-extra-file=credentials.cnf", "--verbose", "-e",
                String.format("grant all privileges on *.* to '%s'@'%%'", DBUSERNAME));
            if (result.getExitCode() == 0) {
                break;
            } else {
                // Trying to debug the following error:
                //   ERROR 2002 (HY000): Can't connect to local MySQL server through socket
                //      '/var/run/mysqld/mysqld.sock'
                LOGGER.info(RuntimeUtils.run("ps -ef | grep mysql"));
                String errorMessage = result.getStderr().isEmpty() ? result.getStdout() : result.getStderr();
                if (i == maxRetries) {
                    throw new RuntimeException(String.format("Failed to grant all privileges to user [%s] on MySQL "
                        + "with return code [%d] and console logs [%s]", DBUSERNAME, result.getExitCode(),
                        errorMessage));
                } else {
                    LOGGER.info("Failed to set MySQL permissions, retrying ([{}]/[{}])... Error: [{}]", i + 1,
                        maxRetries, errorMessage);
                    // Wait longer at each retry to slightly increase the chance that the retry will work.
                    Thread.sleep(5000L * (i + 1));
                }
            }
        }
    }

    private void startMariaDBContainer(TestConfiguration testConfiguration) throws Exception
    {
        JdbcDatabaseContainer<?> databaseContainer;
        if (testConfiguration.getDatabaseTag() != null) {
            databaseContainer = new MariaDBContainer<>(String.format("mariadb:%s", testConfiguration.getDatabaseTag()));
        } else {
            // No tag specific, use "latest"
            databaseContainer = new MariaDBContainer<>("mariadb:latest");
        }
        startMySQLContainer(databaseContainer, testConfiguration, MARIADB);
    }

    private void startHSQLDBServerContainer(TestConfiguration testConfiguration, MavenResolver mavenResolver)
        throws Exception
    {
        // Note: the HSQLDB version is not defined by the image tag (it's defined by the HSQLDB JAR, i.e. by the
        // "hsqldb.version" property of the current POM or by the configured JDBC driver version). Thus, when a
        // database tag is specified, it's used as the tag of the JRE image in which the HSQLDB server is executed.
        String imageTag = testConfiguration.getDatabaseTag() != null ? testConfiguration.getDatabaseTag()
            : String.format("%s-jre", mavenResolver.getPropertyFromCurrentPOM("xwiki.java.version.support"));
        HSQLDBContainer databaseContainer =
            new HSQLDBContainer(String.format("eclipse-temurin:%s", imageTag),
                JDBCDriverResolver.resolve(testConfiguration, mavenResolver));
        databaseContainer
            .withDatabaseName(DBNAME)
            .withUsername(HSQLDB_USERNAME)
            .withPassword(HSQLDB_PASSWORD);

        mountDatabaseDataIfNeeded(databaseContainer, "./target/hsqldb", HSQLDBContainer.DATA_DIRECTORY,
            testConfiguration);

        startDatabaseContainer(databaseContainer, HSQLDBContainer.PORT, testConfiguration);
    }

    private void startPostgreSQLContainer(TestConfiguration testConfiguration) throws Exception
    {
        // docker run --net=xwiki-nw --name postgres-xwiki -v /my/own/postgres:/var/lib/postgresql/data
        //     -e POSTGRES_ROOT_PASSWORD=xwiki -e POSTGRES_USER=xwiki -e POSTGRES_PASSWORD=xwiki
        //     -e POSTGRES_DB=xwiki -e POSTGRES_INITDB_ARGS="--encoding=UTF8" -d postgres:9.5
        JdbcDatabaseContainer<?> databaseContainer;
        if (testConfiguration.getDatabaseTag() != null) {
            databaseContainer =
                new PostgreSQLContainer<>(String.format("postgres:%s", testConfiguration.getDatabaseTag()));
        } else {
            // No tag specific, use "latest"
            databaseContainer = new PostgreSQLContainer<>("postgres:latest");
        }
        databaseContainer
            .withDatabaseName(DBNAME)
            .withUsername(DBUSERNAME)
            .withPassword(DBPASSWORD);

        mountDatabaseDataIfNeeded(databaseContainer, "./target/postgres", "/var/lib/postgresql/data",
            testConfiguration);

        databaseContainer.addEnv("POSTGRES_ROOT_PASSWORD", DBPASSWORD);
        // Postgres 17 adds the builtin locale which we prefer over the libc locale as it is OS-independent.
        // See https://postgresql.verite.pro/blog/2024/07/01/pg17-utf8-collation.html for a longer discussion.
        ModuleDescriptor.Version builtinVersion = ModuleDescriptor.Version.parse("17");
        String localeArgument;
        // Check if the database tag starts with a number and that version is below 17, otherwise assume that the
        // version is at least 17 (e.g., when "latest" is specified).
        if (NumberUtils.isCreatable(StringUtils.substring(testConfiguration.getDatabaseTag(), 0, 1))
            && ModuleDescriptor.Version.parse(testConfiguration.getDatabaseTag()).compareTo(builtinVersion) < 0)
        {
            localeArgument = "--locale=C.utf8";
        } else {
            localeArgument = "--locale-provider=builtin --locale=C.UTF-8";
        }
        databaseContainer.addEnv("POSTGRES_INITDB_ARGS", "--encoding=UTF8 " + localeArgument);

        startDatabaseContainer(databaseContainer, 5432, testConfiguration);
    }

    private void mountDatabaseDataIfNeeded(JdbcDatabaseContainer<?> databaseContainer, String hostPath,
        String containerPath, TestConfiguration testConfiguration)
    {
        if (testConfiguration.isDatabaseDataSaved()) {
            // Note 1: This allows re-running the test with the database already provisioned without having to redo
            // the provisioning. Running "mvn clean" will remove the database data.
            // Note 2: This won't work in the DOOD use case. For that to work we would need to copy the data instead
            // of mounting the volume but the time to do that would be counter productive and cost in execution time
            // when the goal is to win time...
            databaseContainer.withFileSystemBind(hostPath, containerPath);
        }
    }

    private void startOracleContainer(TestConfiguration testConfiguration) throws Exception
    {
        // Oracle Database Free images, see https://hub.docker.com/r/gvenzl/oracle-free.
        // No tag specified, use "latest".
        String tag = testConfiguration.getDatabaseTag() != null ? testConfiguration.getDatabaseTag() : "latest";
        // Always use the "faststart" variant of the requested image, which contains an already initialized database
        // instead of creating it when the container is started for the first time, which is always the case in tests.
        if (!tag.endsWith(ORACLE_FASTSTART_SUFFIX)) {
            tag += ORACLE_FASTSTART_SUFFIX;
        }
        OracleContainer databaseContainer = new OracleContainer(String.format("gvenzl/oracle-free:%s", tag));
        // The user is created in the default pluggable database (see ORACLE_DATABASE).
        databaseContainer
            .withUsername(DBUSERNAME)
            .withPassword(DBPASSWORD)
            // The Oracle container waits for a log message with a 60s timeout, which is not enough on a busy agent.
            .withStartupTimeout(Duration.ofSeconds(900));

        startDatabaseContainer(databaseContainer, 1521, testConfiguration);

        setupOracle(databaseContainer);
    }

    private void setupOracle(OracleContainer databaseContainer) throws SQLException
    {
        LOGGER.info("Setting up the Oracle database for XWiki");
        // Use standard SQL through JDBC (rather than tools or mechanisms specific to the Docker image), connected to
        // the XWiki pluggable database (the one of the JDBC URL).
        try (Connection connection = DriverManager.getConnection(databaseContainer.getJdbcUrl(),
            ORACLE_SYSTEM_USERNAME, databaseContainer.getPassword());
            Statement statement = connection.createStatement()) {
            for (String sql : ORACLE_SETUP_STATEMENTS) {
                statement.execute(sql);
            }
        }
    }

    private void startDatabaseContainer(JdbcDatabaseContainer<?> databaseContainer, int port,
        TestConfiguration testConfiguration) throws Exception
    {
        // Note: default startup and connect timeout are at 120s (2mn) but we've noticed cases when it was taking
        // a lot longer than that and thus our SQL code in grantMySQLPrivileges() is failing because after the timeout
        // is reached, TC considers that the DB container is started and thus our SQL code is executed even though the
        // DB is not started, and this, it fails. We've increased the timeouts to 15mn which is a lot and we might need
        // to debug to find out why MySQL is taking so long to start in these cases.
        databaseContainer
            .withExposedPorts(port)
            .withNetwork(Network.SHARED)
            .withNetworkAliases("xwikidb")
            .withStartupTimeoutSeconds(900)
            .withConnectTimeoutSeconds(900);

        start(databaseContainer, testConfiguration);

        if (testConfiguration.getServletEngine().isOutsideDocker()) {
            testConfiguration.getDatabase().setIP(databaseContainer.getHost());
            testConfiguration.getDatabase().setPort(databaseContainer.getMappedPort(port));
        } else {
            testConfiguration.getDatabase().setIP(databaseContainer.getNetworkAliases().get(0));
            testConfiguration.getDatabase().setPort(port);
        }
    }

    /**
     * Since mariadb 11.0, the {@code mysql} executable is not available in the mariadb container. Consequently, we need
     * to use the {@code mariadb} executable instead. This is safe since the {@code mysql} executable previously
     * available was just a symbolic link to the {@code mariadb} executable.
     *
     * @param database the database to use for the selection of the command
     * @return the name of the command to use to execute the SQL commands ({@code mysql} for mysql, {@code mariadb} for
     *     mariadb)
     */
    private static String getCommandName(Database database)
    {
        String command = "mysql";
        if (database == MARIADB) {
            command = "mariadb";
        }
        return command;
    }
}
