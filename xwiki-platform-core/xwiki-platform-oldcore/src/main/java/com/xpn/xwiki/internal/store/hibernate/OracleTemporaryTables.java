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

import java.util.function.Function;

import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.temptable.TemporaryTableStrategy;
import org.hibernate.metamodel.spi.RuntimeModelCreationContext;

/**
 * Names the temporary tables that Hibernate uses on Oracle to execute the HQL statements targeting an entity stored in
 * several tables (e.g. {@code update StringProperty ...}, a {@code StringProperty} being stored in
 * {@code xwikiproperties} and {@code xwikistrings}).
 * <p>
 * Oracle uses global temporary tables, created when the session factory is created. Each wiki has its own schema, and
 * an unqualified table name refers to the schema of the current wiki, where these tables don't exist. The names are
 * thus qualified with the schema of the connection used to create the session factory (the schema of the database
 * user), so that the same tables are used whatever the current wiki. The rows of a global temporary table are private
 * to the transaction which inserts them, so sharing the tables between the wikis is safe.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
final class OracleTemporaryTables
{
    private OracleTemporaryTables()
    {
        // Utility class
    }

    /**
     * @param prefix the prefix that Hibernate adds to the name of the table of the entity
     * @param creationContext the context in which the temporary tables are created
     * @return the function computing the qualified name of the temporary table of an entity from the name of its table
     */
    static Function<String, String> getNameAdjuster(String prefix, RuntimeModelCreationContext creationContext)
    {
        Dialect dialect = creationContext.getDialect();
        TemporaryTableStrategy strategy = dialect.getGlobalTemporaryTableStrategy();
        Identifier schema = creationContext.getJdbcServices().getJdbcEnvironment().getCurrentSchema();

        return baseName -> {
            String name = prefix + baseName;
            if (strategy != null) {
                name = strategy.adjustTemporaryTableName(name);
            }
            // When the schema is unknown (e.g. when Hibernate is configured not to access the database metadata), keep
            // the unqualified name, which works in the schema of the main wiki
            return schema != null ? schema.render(dialect) + '.' + name : name;
        };
    }
}
