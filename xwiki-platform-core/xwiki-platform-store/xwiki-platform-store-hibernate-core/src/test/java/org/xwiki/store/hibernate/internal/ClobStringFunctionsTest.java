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
package org.xwiki.store.hibernate.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.query.sqm.produce.function.FunctionArgumentException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.store.hibernate.internal.mixin.ArgumentTypesValidatorMixin;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Validate that the HQL string functions accept {@code CLOB} attributes (see {@link ArgumentTypesValidatorMixin}),
 * against a real database.
 *
 * @version $Id$
 */
class ClobStringFunctionsTest
{
    @RegisterExtension
    private static LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private static final String SELECT = "select map.id from LegacyMap map where ";

    private static SessionFactory sessionFactory;

    @BeforeAll
    static void beforeAll()
    {
        sessionFactory = TestSessionFactories.create("clob", logCapture);

        try (Session session = sessionFactory.openSession()) {
            Transaction transaction = session.beginTransaction();
            Map<String, Object> entity = new HashMap<>();
            entity.put("id", 1L);
            entity.put("name", "name");
            entity.put("content", "Hello SearchMe World");
            session.persist("LegacyMap", entity);
            transaction.commit();
        }
    }

    @AfterAll
    static void afterAll()
    {
        sessionFactory.close();
    }

    /**
     * The functions are accepted by Hibernate, whether the database supports them on a {@code CLOB} or not.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "upper(map.content) like '%SEARCHME%'",
        "lower(map.content) like '%searchme%'",
        "trim(map.content) like 'Hello%'",
        "locate('Search', map.content) = 7",
        "substring(map.content, 1, 5) like 'Hello'",
        "replace(map.content, 'Hello', 'Bye') like 'Bye%'",
        "left(map.content, 5) like 'Hello'"
    })
    void stringFunctionOnClobIsAccepted(String where)
    {
        try (Session session = sessionFactory.openSession()) {
            assertDoesNotThrow(() -> session.createSelectionQuery(SELECT + where, Long.class));
        }
    }

    /**
     * The functions supported on a {@code CLOB} by the database (HSQLDB here) are executed.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "upper(map.content) like '%SEARCHME%'",
        "lower(map.content) like '%searchme%'",
        "trim(map.content) like 'Hello%'",
        "substring(map.content, 1, 5) like 'Hello'"
    })
    void stringFunctionOnClobIsExecuted(String where)
    {
        try (Session session = sessionFactory.openSession()) {
            assertEquals(List.of(1L), session.createSelectionQuery(SELECT + where, Long.class).getResultList());
        }
    }

    @Test
    void otherParameterTypesAreStillChecked()
    {
        try (Session session = sessionFactory.openSession()) {
            // abs() expects a number
            assertThrows(FunctionArgumentException.class,
                () -> session.createSelectionQuery(SELECT + "abs(map.content) > 0", Long.class));
        }
    }
}
