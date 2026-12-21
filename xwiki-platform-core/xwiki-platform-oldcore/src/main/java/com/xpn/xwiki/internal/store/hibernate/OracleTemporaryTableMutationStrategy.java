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

import org.hibernate.dialect.temptable.TemporaryTable;
import org.hibernate.dialect.temptable.TemporaryTableKind;
import org.hibernate.metamodel.mapping.EntityMappingType;
import org.hibernate.metamodel.spi.RuntimeModelCreationContext;
import org.hibernate.query.sqm.mutation.internal.temptable.GlobalTemporaryTableMutationStrategy;

/**
 * Executes the HQL update and delete statements targeting an entity stored in several tables on Oracle, using global
 * temporary tables that can be used from the schema of any wiki (see {@link OracleTemporaryTables}).
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class OracleTemporaryTableMutationStrategy extends GlobalTemporaryTableMutationStrategy
{
    /**
     * @param rootEntityDescriptor the root entity of the statements executed with this strategy
     * @param creationContext the context in which the strategy is created
     */
    public OracleTemporaryTableMutationStrategy(EntityMappingType rootEntityDescriptor,
        RuntimeModelCreationContext creationContext)
    {
        super(TemporaryTable.createIdTable(
            creationContext.getBootModel().getEntityBinding(rootEntityDescriptor.getEntityName()),
            OracleTemporaryTables.getNameAdjuster(TemporaryTable.ID_TABLE_PREFIX, creationContext),
            TemporaryTableKind.GLOBAL, creationContext.getDialect(), creationContext),
            creationContext.getSessionFactory());
    }
}
