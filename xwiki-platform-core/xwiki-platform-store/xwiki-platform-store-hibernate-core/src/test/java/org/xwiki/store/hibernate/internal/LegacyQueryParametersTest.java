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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import org.hibernate.FlushMode;
import org.hibernate.LockMode;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.query.Query;
import org.hibernate.type.StringType;
import org.hibernate.type.Type;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Validate the behavior of the Hibernate 5 {@link Query} setters restored in the patched Hibernate. See
 * {@link LegacyApiTest} for the other restored APIs.
 *
 * @version $Id$
 */
@SuppressWarnings({"deprecation", "removal"})
class LegacyQueryParametersTest
{
    private static final byte[] BINARY = {1, 2};

    private static final Calendar CALENDAR = new GregorianCalendar(2026, Calendar.DECEMBER, 31, 10, 20, 30);

    private static final Date DATE = CALENDAR.getTime();

    private static final LegacyEntity ENTITY = new LegacyEntity(1, "one");

    @RegisterExtension
    private static LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private static SessionFactory sessionFactory;

    @BeforeAll
    static void beforeAll()
    {
        sessionFactory = TestSessionFactories.create("legacyparameters", logCapture);
    }

    @AfterAll
    static void afterAll()
    {
        sessionFactory.close();
    }

    private static <T> Arguments setter(String name, T value, BiFunction<Query<?>, T, Query<?>> setter)
    {
        return Arguments.of(name, value, setter);
    }

    static Stream<Arguments> namedSetters()
    {
        return Stream.of(
            setter("String", "value", (query, value) -> query.setString("value", value)),
            setter("Character", 'c', (query, value) -> query.setCharacter("value", value)),
            setter("Boolean", true, (query, value) -> query.setBoolean("value", value)),
            setter("Byte", (byte) 1, (query, value) -> query.setByte("value", value)),
            setter("Short", (short) 2, (query, value) -> query.setShort("value", value)),
            setter("Integer", 3, (query, value) -> query.setInteger("value", value)),
            setter("Long", 4L, (query, value) -> query.setLong("value", value)),
            setter("Float", 5.5f, (query, value) -> query.setFloat("value", value)),
            setter("Double", 6.5d, (query, value) -> query.setDouble("value", value)),
            setter("Text", "text", (query, value) -> query.setText("value", value)),
            setter("Serializable", "serializable", (query, value) -> query.setSerializable("value", value)),
            setter("Locale", Locale.FRENCH, (query, value) -> query.setLocale("value", value)),
            setter("BigDecimal", BigDecimal.TEN, (query, value) -> query.setBigDecimal("value", value)),
            setter("BigInteger", BigInteger.TWO, (query, value) -> query.setBigInteger("value", value)),
            setter("Binary", BINARY, (query, value) -> query.setBinary("value", value)),
            setter("Entity", ENTITY, (query, value) -> query.setEntity("value", value)));
    }

    static Stream<Arguments> positionalSetters()
    {
        return Stream.of(
            setter("String", "value", (query, value) -> query.setString(1, value)),
            setter("Character", 'c', (query, value) -> query.setCharacter(1, value)),
            setter("Boolean", true, (query, value) -> query.setBoolean(1, value)),
            setter("Byte", (byte) 1, (query, value) -> query.setByte(1, value)),
            setter("Short", (short) 2, (query, value) -> query.setShort(1, value)),
            setter("Integer", 3, (query, value) -> query.setInteger(1, value)),
            setter("Long", 4L, (query, value) -> query.setLong(1, value)),
            setter("Float", 5.5f, (query, value) -> query.setFloat(1, value)),
            setter("Double", 6.5d, (query, value) -> query.setDouble(1, value)),
            setter("Text", "text", (query, value) -> query.setText(1, value)),
            setter("Serializable", "serializable", (query, value) -> query.setSerializable(1, value)),
            setter("Locale", Locale.FRENCH, (query, value) -> query.setLocale(1, value)),
            setter("BigDecimal", BigDecimal.TEN, (query, value) -> query.setBigDecimal(1, value)),
            setter("BigInteger", BigInteger.TWO, (query, value) -> query.setBigInteger(1, value)),
            setter("Binary", BINARY, (query, value) -> query.setBinary(1, value)),
            setter("Entity", ENTITY, (query, value) -> query.setEntity(1, value)));
    }

    static Stream<Arguments> temporalSetters()
    {
        String date = "2026-12-31";
        String time = "10:20:30";
        String timestamp = "2026-12-31 10:20:30.0";

        return Stream.of(
            Arguments.of("Date", date,
                (BiConsumer<Query<?>, Query<?>>) (named, positional) -> {
                    named.setDate("value", DATE);
                    positional.setDate(1, DATE);
                }),
            Arguments.of("Time", time,
                (BiConsumer<Query<?>, Query<?>>) (named, positional) -> {
                    named.setTime("value", DATE);
                    positional.setTime(1, DATE);
                }),
            Arguments.of("Timestamp", timestamp,
                (BiConsumer<Query<?>, Query<?>>) (named, positional) -> {
                    named.setTimestamp("value", DATE);
                    positional.setTimestamp(1, DATE);
                }),
            Arguments.of("Calendar", timestamp,
                (BiConsumer<Query<?>, Query<?>>) (named, positional) -> {
                    named.setCalendar("value", CALENDAR);
                    positional.setCalendar(1, CALENDAR);
                }),
            Arguments.of("CalendarDate", date,
                (BiConsumer<Query<?>, Query<?>>) (named, positional) -> {
                    named.setCalendarDate("value", CALENDAR);
                    positional.setCalendarDate(1, CALENDAR);
                }));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("namedSetters")
    void namedSetter(String name, Object value, BiFunction<Query<?>, Object, Query<?>> setter)
    {
        try (Session session = sessionFactory.openSession()) {
            // A native query accepts any type of value
            Query<?> query = session.createNativeQuery("select 1 from legacyentity where LE_NAME = :value",
                Object.class);

            assertSame(query, setter.apply(query, value));
            assertEquals(value, query.getParameterValue("value"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("positionalSetters")
    void positionalSetter(String name, Object value, BiFunction<Query<?>, Object, Query<?>> setter)
    {
        try (Session session = sessionFactory.openSession()) {
            Query<?> query = session.createNativeQuery("select 1 from legacyentity where LE_NAME = ?1", Object.class);

            assertSame(query, setter.apply(query, value));
            assertEquals(value, query.getParameterValue(1));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("temporalSetters")
    void temporalSetter(String name, String expected, BiConsumer<Query<?>, Query<?>> setter)
    {
        try (Session session = sessionFactory.openSession()) {
            Query<?> named = session.createNativeQuery("select 1 from legacyentity where LE_NAME = :value",
                Object.class);
            Query<?> positional =
                session.createNativeQuery("select 1 from legacyentity where LE_NAME = ?1", Object.class);
            setter.accept(named, positional);

            // Only the part of the date matching the setter is kept
            assertEquals(expected, named.getParameterValue("value").toString());
            assertEquals(expected, positional.getParameterValue(1).toString());
        }
    }

    @Test
    void typedParametersOfHQLQuery()
    {
        sessionFactory.inTransaction(session -> {
            session.persist(new LegacyEntity(1, "one"));
            session.persist(new LegacyEntity(2, "two"));
        });

        // Only the Hibernate 5 methods accept this type
        Type stringType = StringType.INSTANCE;

        try (Session session = sessionFactory.openSession()) {
            String select = "select e.name from " + LegacyEntity.class.getName() + " e where e.name ";

            assertEquals(List.of("two"), session.createQuery(select + "= ?1", String.class)
                .setParameter(1, "two", stringType).list());
            assertEquals(List.of("one", "two"), session.createQuery(select + "in (:names) order by e.id", String.class)
                .setParameterList("names", List.of("one", "two"), stringType).list());
        }
    }

    @Test
    void setModes()
    {
        try (Session session = sessionFactory.openSession()) {
            Query<LegacyEntity> query =
                session.createQuery("select e from " + LegacyEntity.class.getName() + " e", LegacyEntity.class);

            assertSame(query, query.setFlushMode(FlushMode.MANUAL));
            assertEquals(FlushMode.MANUAL, query.getHibernateFlushMode());
            assertSame(query, query.setLockMode("e", LockMode.PESSIMISTIC_WRITE));
        }
    }
}
