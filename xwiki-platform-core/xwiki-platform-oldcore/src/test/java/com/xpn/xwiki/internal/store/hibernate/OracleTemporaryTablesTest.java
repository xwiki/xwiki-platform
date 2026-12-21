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

import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.dialect.OracleDialect;
import org.hibernate.metamodel.spi.RuntimeModelCreationContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Validate {@link OracleTemporaryTables}.
 *
 * @version $Id$
 */
class OracleTemporaryTablesTest
{
    private RuntimeModelCreationContext createContext(Identifier currentSchema)
    {
        RuntimeModelCreationContext context = mock(RuntimeModelCreationContext.class, RETURNS_DEEP_STUBS);
        when(context.getDialect()).thenReturn(new OracleDialect());
        when(context.getJdbcServices().getJdbcEnvironment().getCurrentSchema()).thenReturn(currentSchema);
        return context;
    }

    @Test
    void getNameAdjusterQualifiesWithTheCurrentSchema()
    {
        RuntimeModelCreationContext context = createContext(Identifier.toIdentifier("XWIKI"));

        assertEquals("XWIKI.HT_xwikiproperties",
            OracleTemporaryTables.getNameAdjuster("HT_", context).apply("xwikiproperties"));
        assertEquals("XWIKI.HTE_xwikiproperties",
            OracleTemporaryTables.getNameAdjuster("HTE_", context).apply("xwikiproperties"));
    }

    @Test
    void getNameAdjusterQualifiesWithAQuotedCurrentSchema()
    {
        RuntimeModelCreationContext context = createContext(Identifier.toIdentifier("my-wiki", true));

        assertEquals("\"my-wiki\".HT_xwikiproperties",
            OracleTemporaryTables.getNameAdjuster("HT_", context).apply("xwikiproperties"));
    }

    @Test
    void getNameAdjusterWithoutCurrentSchema()
    {
        RuntimeModelCreationContext context = createContext(null);

        assertEquals("HT_xwikiproperties",
            OracleTemporaryTables.getNameAdjuster("HT_", context).apply("xwikiproperties"));
    }
}
