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

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

import org.hibernate.FlushMode;
import org.hibernate.LockMode;
import org.hibernate.LockOptions;
import org.hibernate.NonUniqueObjectException;
import org.hibernate.ObjectDeletedException;
import org.hibernate.ObjectNotFoundException;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.TransientObjectException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validate the behavior of the Hibernate 5 {@link Session} methods restored in the patched Hibernate, against a real
 * database. See {@link LegacyApiTest} for the other restored APIs.
 *
 * @version $Id$
 */
@SuppressWarnings({"deprecation", "removal"})
class LegacySessionTest
{
    private static final String MAP_ENTITY = "LegacyMap";

    private static final String NAME = "name";

    private static final Serializable ID = 1L;

    private static final Serializable MISSING_ID = 42L;

    @RegisterExtension
    private static LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private static SessionFactory sessionFactory;

    @BeforeAll
    static void beforeAll()
    {
        sessionFactory = TestSessionFactories.create("legacysession", logCapture);
    }

    @AfterAll
    static void afterAll()
    {
        sessionFactory.close();
    }

    @BeforeEach
    void beforeEach()
    {
        sessionFactory.inTransaction(session -> {
            session.createMutationQuery("delete from " + LegacyEntity.class.getName()).executeUpdate();
            session.createMutationQuery("delete from " + MAP_ENTITY).executeUpdate();
            session.persist(new LegacyEntity(1, "one"));
            session.persist(MAP_ENTITY, createMap(1L, "one"));
        });
    }

    private static Map<String, Object> createMap(Long id, String name)
    {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put(NAME, name);

        return map;
    }

    private static String getName(Object map)
    {
        return (String) ((Map<?, ?>) map).get(NAME);
    }

    private String loadMapName(long id)
    {
        return sessionFactory.fromSession(session -> getName(session.find(MAP_ENTITY, id)));
    }

    private String loadName(long id)
    {
        return sessionFactory.fromSession(session -> session.find(LegacyEntity.class, id).getName());
    }

    private void renameInDatabase(Session session, String name)
    {
        session.createNativeMutationQuery("update legacyentity set LE_NAME = :name").setParameter(NAME, name)
            .executeUpdate();
        session.createNativeMutationQuery("update legacymap set LM_NAME = :name").setParameter(NAME, name)
            .executeUpdate();
    }

    @Test
    void saveWithEntityName()
    {
        sessionFactory
            .inTransaction(session -> assertEquals(2L, session.save(MAP_ENTITY, createMap(2L, "two"))));

        assertEquals("two", loadMapName(2));
    }

    @Test
    void updateWithEntityName()
    {
        // A map built by the caller, which can only be identified from the passed entity name
        sessionFactory.inTransaction(session -> session.update(MAP_ENTITY, createMap(1L, "updated")));

        assertEquals("updated", loadMapName(1));
    }

    @Test
    void updateDoesNotReadTheDatabase()
    {
        LegacyEntity missing = new LegacyEntity(42, "missing");

        // The entity is only found missing when it's written, since update() (unlike merge()) does not load it first
        sessionFactory.inSession(session -> {
            session.beginTransaction();
            session.update(missing);
            assertTrue(session.contains(missing));
            assertThrows(RuntimeException.class, session::flush);
            session.getTransaction().rollback();
        });
    }

    @Test
    void updatePersistentInstance()
    {
        sessionFactory.inTransaction(session -> {
            LegacyEntity entity = session.find(LegacyEntity.class, 1L);
            entity.setName("persistent");
            session.update(entity);
        });

        assertEquals("persistent", loadName(1));
    }

    @Test
    void updateDeletedInstance()
    {
        sessionFactory.inSession(session -> {
            LegacyEntity entity = session.find(LegacyEntity.class, 1L);
            session.remove(entity);

            assertThrows(ObjectDeletedException.class, () -> session.update(entity));
        });
    }

    @Test
    void updateWhenAnotherInstanceIsAlreadyInTheSession()
    {
        sessionFactory.inSession(session -> {
            session.find(LegacyEntity.class, 1L);
            LegacyEntity other = new LegacyEntity(1, "other");

            assertThrows(NonUniqueObjectException.class, () -> session.update(other));
        });
    }

    @Test
    void updateWithoutIdentifier()
    {
        Map<String, Object> map = createMap(null, "none");

        sessionFactory.inSession(
            session -> assertThrows(TransientObjectException.class, () -> session.update(MAP_ENTITY, map)));
    }

    @Test
    void saveOrUpdateWithEntityName()
    {
        // Existing
        sessionFactory.inTransaction(session -> session.saveOrUpdate(MAP_ENTITY, createMap(1L, "updated")));
        assertEquals("updated", loadMapName(1));

        // New
        sessionFactory.inTransaction(session -> session.saveOrUpdate(MAP_ENTITY, createMap(2L, "two")));
        assertEquals("two", loadMapName(2));
    }

    @Test
    void get()
    {
        sessionFactory.inTransaction(session -> {
            assertEquals("one", session.get(LegacyEntity.class, ID).getName());
            assertEquals("one", session.get(LegacyEntity.class, ID, LockMode.PESSIMISTIC_WRITE).getName());
            assertEquals("one",
                session.get(LegacyEntity.class, ID, new LockOptions(LockMode.PESSIMISTIC_WRITE)).getName());
            assertEquals("one", getName(session.get(MAP_ENTITY, ID)));
            assertEquals("one", getName(session.get(MAP_ENTITY, ID, LockMode.PESSIMISTIC_WRITE)));
            assertEquals("one", getName(session.get(MAP_ENTITY, ID, new LockOptions(LockMode.PESSIMISTIC_WRITE))));
        });
    }

    @Test
    void getMissingEntity()
    {
        sessionFactory.inTransaction(session -> {
            assertNull(session.get(LegacyEntity.class, MISSING_ID));
            assertNull(session.get(LegacyEntity.class, MISSING_ID, LockMode.READ));
            assertNull(session.get(MAP_ENTITY, MISSING_ID));
            assertNull(session.get(MAP_ENTITY, MISSING_ID, LockMode.READ));
        });
    }

    @Test
    void load()
    {
        sessionFactory.inTransaction(session -> {
            assertEquals("one", session.load(LegacyEntity.class, ID).getName());
            assertEquals("one", session.load(LegacyEntity.class, ID, LockMode.READ).getName());
            assertEquals("one", session.load(LegacyEntity.class, ID, new LockOptions(LockMode.READ)).getName());
            assertEquals("one", getName(session.load(MAP_ENTITY, ID)));
            assertEquals("one", getName(session.load(MAP_ENTITY, ID, LockMode.READ)));
            assertEquals("one", getName(session.load(MAP_ENTITY, ID, new LockOptions(LockMode.READ))));
        });
    }

    @Test
    void loadMissingEntity()
    {
        LockOptions lockOptions = new LockOptions(LockMode.READ);

        sessionFactory.inTransaction(session -> {
            assertThrows(ObjectNotFoundException.class,
                () -> session.load(LegacyEntity.class, MISSING_ID, lockOptions));
            assertThrows(ObjectNotFoundException.class,
                () -> session.load(MAP_ENTITY, MISSING_ID, LockMode.READ));
            assertThrows(ObjectNotFoundException.class, () -> session.load(MAP_ENTITY, MISSING_ID, lockOptions));
        });
    }

    @Test
    void loadIntoInstance()
    {
        sessionFactory.inTransaction(session -> {
            LegacyEntity entity = new LegacyEntity();
            session.load(entity, ID);

            assertEquals("one", entity.getName());
            assertSame(entity, session.find(LegacyEntity.class, 1L));
        });
    }

    @Test
    void refresh()
    {
        sessionFactory.inTransaction(session -> {
            LegacyEntity entity = session.find(LegacyEntity.class, 1L);
            Object map = session.find(MAP_ENTITY, 1L);

            renameInDatabase(session, "two");
            session.refresh(entity, LockMode.PESSIMISTIC_WRITE);
            session.refresh(MAP_ENTITY, map);
            assertEquals("two", entity.getName());
            assertEquals(LockMode.PESSIMISTIC_WRITE, session.getCurrentLockMode(entity));
            assertEquals("two", getName(map));

            renameInDatabase(session, "three");
            session.refresh(MAP_ENTITY, map, new LockOptions(LockMode.PESSIMISTIC_WRITE));
            assertEquals("three", getName(map));
            assertEquals(LockMode.PESSIMISTIC_WRITE, session.getCurrentLockMode(map));
        });
    }

    @Test
    void lockWithEntityName()
    {
        sessionFactory.inTransaction(session -> {
            Object map = session.find(MAP_ENTITY, 1L);
            session.lock(MAP_ENTITY, map, LockMode.PESSIMISTIC_WRITE);

            assertEquals(LockMode.PESSIMISTIC_WRITE, session.getCurrentLockMode(map));
        });
    }

    @Test
    void setFlushMode()
    {
        sessionFactory.inTransaction(session -> {
            session.setFlushMode(FlushMode.MANUAL);
            session.find(LegacyEntity.class, 1L).setName("not flushed");
        });

        assertEquals("one", loadName(1));
    }
}
