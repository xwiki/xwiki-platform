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
package org.xwiki.model.reference;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.xwiki.model.EntityType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link EntityReference}.
 *
 * @version $Id$
 * @since 2.2M1
 */
class EntityReferenceTest
{
    private static final String SPACE_NAME = "space";

    private static final String WIKI_NAME = "wiki";

    private static final String PAGE_NAME = "page";

    private Map<String, Serializable> getParamMap(int nb)
    {
        Map<String, Serializable> map = new HashMap<>(nb);
        for (int i = 0; i < nb; i++) {
            map.put(UUID.randomUUID().toString(), UUID.randomUUID());
        }
        return map;
    }

    private boolean checkParamMap(EntityReference ref, Map<String, Serializable> map)
    {
        for (Map.Entry<String, Serializable> entry : map.entrySet()) {
            if (entry.getValue() != ref.getParameter(entry.getKey())) {
                return false;
            }
        }
        return true;
    }

    @Test
    void extractReference()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference space1 = new EntityReference("space1", EntityType.SPACE, wiki);
        EntityReference space2 = new EntityReference("space2", EntityType.SPACE, space1);
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space2);

        assertSame(wiki, reference.extractReference(EntityType.WIKI));
        assertSame(space2, reference.extractReference(EntityType.SPACE));
        assertSame(reference, reference.extractReference(EntityType.DOCUMENT));
        assertNull(reference.extractReference(EntityType.ATTACHMENT));
    }

    @Test
    void extractFirstReference()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference space1 = new EntityReference("space1", EntityType.SPACE, wiki);
        EntityReference space2 = new EntityReference("space2", EntityType.SPACE, space1);
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space2);

        assertSame(wiki, reference.extractFirstReference(EntityType.WIKI));
        assertSame(space1, reference.extractFirstReference(EntityType.SPACE));
        assertSame(reference, reference.extractFirstReference(EntityType.DOCUMENT));
        assertNull(reference.extractFirstReference(EntityType.ATTACHMENT));
    }

    @Test
    void getRoot()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference reference =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, new EntityReference(SPACE_NAME, EntityType.SPACE, wiki));
        assertSame(wiki, reference.getRoot());
    }

    @Test
    void getReversedReferenceChain()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki);
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space);

        List<EntityReference> list = reference.getReversedReferenceChain();

        assertEquals(3, list.size());
        assertSame(wiki, list.get(0));
        assertSame(space, list.get(1));
        assertSame(reference, list.get(2));
    }

    @Test
    void copyConstructor()
    {
        Map<String, Serializable> map1 = getParamMap(3);
        Map<String, Serializable> map2 = getParamMap(1);

        EntityReference parent =
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI, null, map2));

        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, parent, map1);

        assertEquals(PAGE_NAME, reference.getName());
        assertSame(EntityType.DOCUMENT, reference.getType());
        assertSame(parent, reference.getParent());
        assertTrue(checkParamMap(reference, map1));
        assertTrue(checkParamMap(reference.getParent().getParent(), map2));
    }

    @Test
    // This method verifies the equals() contract itself, so the assertions deliberately call equals()
    // explicitly: the boolean form is what makes visible which object is the receiver and which argument
    // it gets. Using assertEquals()/assertNotEquals() would move that into JUnit's internals and would
    // invite a later SonarQube S3415 "swap these arguments" change that silently stops testing the
    // contract.
    @SuppressWarnings("java:S5785")
    void validateEquals()
    {
        EntityReference reference1 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference2 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference3 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference("wiki2", EntityType.WIKI)));

        EntityReference reference4 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference("space2", EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference5 = new EntityReference("page2", EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference6 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT);

        Map<String, Serializable> map = getParamMap(3);
        EntityReference reference7 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)), map);

        EntityReference reference8 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)), map);

        EntityReference reference9 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI), map));

        EntityReference reference10 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI, null, map)));

        assertTrue(reference1.equals(reference1));
        assertTrue(reference1.equals(reference2));
        assertFalse(reference1.equals(reference3));
        assertFalse(reference1.equals(reference4));
        assertFalse(reference1.equals(reference5));
        assertFalse(reference1.equals(reference6));
        assertEquals(reference6, new EntityReference(PAGE_NAME, EntityType.DOCUMENT));
        assertFalse(reference1.equals(reference7));
        assertTrue(reference7.equals(reference8));
        assertFalse(reference1.equals(reference9));
        assertFalse(reference7.equals(reference9));
        assertFalse(reference1.equals(reference10));
        assertFalse(reference7.equals(reference10));
    }

    @Test
    void equalsTo()
    {
        EntityReference documentReference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference localdocumentReference =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, new EntityReference(SPACE_NAME, EntityType.SPACE));

        assertTrue(localdocumentReference.equals(documentReference, EntityType.SPACE));
        assertTrue(documentReference.equals(localdocumentReference, EntityType.SPACE));

        EntityReference localdocumentReference2 =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, new EntityReference("space2", EntityType.SPACE));

        assertFalse(localdocumentReference.equals(localdocumentReference2, EntityType.SPACE));
    }

    @Test
    void equalsFromTo()
    {
        EntityReference documentReference = new EntityReference("page1", EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference spaceReference =
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference("wiki2", EntityType.WIKI));

        assertTrue(spaceReference.equals(documentReference, EntityType.SPACE, EntityType.SPACE));
        assertTrue(documentReference.equals(spaceReference, EntityType.SPACE, EntityType.SPACE));

        assertFalse(spaceReference.equals(documentReference, EntityType.SPACE, EntityType.WIKI));
        assertFalse(documentReference.equals(spaceReference, EntityType.SPACE, EntityType.WIKI));
    }

    @Test
    void equalsNonRecursive()
    {
        EntityReference documentReference1 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));
        EntityReference documentReference2 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference("space2", EntityType.SPACE, new EntityReference("wiki2", EntityType.WIKI)));

        assertTrue(documentReference1.equalsNonRecursive(documentReference2));

        assertFalse(documentReference1.getParent().equalsNonRecursive(documentReference2.getParent()));
    }

    @Test
    // This method verifies the hashCode() contract itself, so the assertions deliberately compare the two
    // hashCode() values explicitly rather than through assertEquals()/assertNotEquals(), which would move
    // the comparison into JUnit's internals and hide which value comes from which reference.
    @SuppressWarnings("java:S5785")
    void validateHashCode()
    {
        EntityReference reference1 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference2 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference3 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference("wiki2", EntityType.WIKI)));

        EntityReference reference4 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference("space2", EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference5 = new EntityReference("page2", EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));

        EntityReference reference6 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT);

        Map<String, Serializable> map = getParamMap(3);
        EntityReference reference7 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)), map);

        EntityReference reference8 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)), map);

        EntityReference reference9 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI), map));

        EntityReference reference10 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI, null, map)));

        assertEquals(reference1.hashCode(), reference1.hashCode());
        assertEquals(reference1.hashCode(), reference2.hashCode());
        assertFalse(reference1.hashCode() == reference3.hashCode());
        assertFalse(reference1.hashCode() == reference4.hashCode());
        assertFalse(reference1.hashCode() == reference5.hashCode());
        assertFalse(reference1.hashCode() == reference6.hashCode());
        assertEquals(reference6.hashCode(), new EntityReference(PAGE_NAME, EntityType.DOCUMENT).hashCode());
        assertFalse(reference1.hashCode() == reference7.hashCode());
        assertEquals(reference7.hashCode(), reference8.hashCode());
        assertFalse(reference1.hashCode() == reference9.hashCode());
        assertFalse(reference7.hashCode() == reference9.hashCode());
        assertFalse(reference1.hashCode() == reference10.hashCode());
        assertFalse(reference7.hashCode() == reference10.hashCode());
    }

    @Test
    void hashCodeIsComputedOnce() throws Exception
    {
        HashCountingValue value = new HashCountingValue();
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)),
            Map.of("counter", value));

        int hashCode = reference.hashCode();

        assertEquals(hashCode, reference.hashCode());
        assertEquals(1, value.count);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(reference);
        }
        EntityReference copy;
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (EntityReference) input.readObject();
        }

        // The cached value isn't serialized: the copy computes the hash code again, and gets the same value.
        HashCountingValue copiedValue = copy.getParameter("counter");
        assertEquals(0, copiedValue.count);
        assertEquals(hashCode, copy.hashCode());
        assertEquals(1, copiedValue.count);
    }

    /**
     * A parameter value counting how many times its hash code is computed.
     */
    private static final class HashCountingValue implements Serializable
    {
        private static final long serialVersionUID = 1L;

        private transient int count;

        @Override
        public int hashCode()
        {
            this.count++;
            return 42;
        }

        @Override
        public boolean equals(Object obj)
        {
            return obj instanceof HashCountingValue;
        }
    }

    @Test
    void compareTo()
    {
        EntityReference reference = new EntityReference("f", EntityType.DOCUMENT,
            new EntityReference("e", EntityType.SPACE, new EntityReference("d", EntityType.WIKI)));

        EntityReference reference2 = new EntityReference("c", EntityType.DOCUMENT,
            new EntityReference("b", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)));

        EntityReference reference3 = new EntityReference("c", EntityType.DOCUMENT,
            new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)));

        EntityReference reference31 = new EntityReference("c", EntityType.DOCUMENT, new EntityReference("x",
            EntityType.SPACE, new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI))));

        assertEquals(0, reference.compareTo(reference));
        assertTrue(reference.compareTo(reference2) > 0);
        assertTrue(reference.compareTo(reference3) > 0);

        Map<String, Serializable> map1 = new HashMap<>(3);
        map1.put("param1", "a");
        map1.put("param2", "b");
        map1.put("param3", "c");
        Map<String, Serializable> map2 = new HashMap<>(2);
        map2.put("param1", "a");
        map2.put("param3", "c");
        Map<String, Serializable> map3 = new HashMap<>(2);
        map3.put("param1", "b");
        map3.put("param3", "c");

        EntityReference reference4 = new EntityReference("c", EntityType.DOCUMENT,
            new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)), map1);

        EntityReference reference5 = new EntityReference("c", EntityType.DOCUMENT,
            new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)), map2);

        EntityReference reference6 = new EntityReference("c", EntityType.DOCUMENT,
            new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)), map3);

        EntityReference reference61 =
            new EntityReference("c", EntityType.DOCUMENT, new EntityReference("x", EntityType.SPACE,
                new EntityReference("a", EntityType.SPACE, new EntityReference("a", EntityType.WIKI)), map3));

        assertEquals(0, reference4.compareTo(reference4));
        assertTrue(reference4.compareTo(reference5) > 0);
        assertTrue(reference4.compareTo(reference6) < 0);
        assertTrue(reference4.compareTo(reference61) < 0);

        List<EntityReference> list = new ArrayList<>();
        list.add(reference);
        list.add(reference2);
        list.add(reference3);
        list.add(reference31);
        list.add(reference4);
        list.add(reference5);
        list.add(reference6);
        list.add(reference61);
        Collections.sort(list);

        // Reference3 is first since it serializes as a:a.c which comes before a:a.x.c, a:b.c and d:e.f
        assertSame(reference3, list.get(0));
        assertSame(reference5, list.get(1));
        assertSame(reference4, list.get(2));
        assertSame(reference6, list.get(3));
        assertSame(reference31, list.get(4));
        assertSame(reference61, list.get(5));
        assertSame(reference2, list.get(6));
        assertSame(reference, list.get(7));
    }

    @Test
    void nullTypeInConstructor()
    {
        IllegalArgumentException expected =
            assertThrows(IllegalArgumentException.class, () -> new EntityReference("name", null));
        assertEquals("An Entity Reference type cannot be null", expected.getMessage());
    }

    @Test
    void nullNameInConstructor()
    {
        IllegalArgumentException expected =
            assertThrows(IllegalArgumentException.class, () -> new EntityReference(null, EntityType.WIKI));
        assertEquals("An Entity Reference name cannot be null or empty", expected.getMessage());
    }

    @Test
    void emptyNameInConstructor()
    {
        IllegalArgumentException expected =
            assertThrows(IllegalArgumentException.class, () -> new EntityReference("", EntityType.WIKI));
        assertEquals("An Entity Reference name cannot be null or empty", expected.getMessage());
    }

    @Test
    void testReplaceParent1()
    {
        Map<String, Serializable> map1 = getParamMap(3);
        Map<String, Serializable> map2 = getParamMap(2);
        Map<String, Serializable> map3 = getParamMap(1);

        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI, null, map3);

        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki, map2);
        EntityReference space2 =
            new EntityReference("space2", EntityType.SPACE, new EntityReference("wiki2", EntityType.WIKI));

        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space, map1);
        EntityReference referenceSpace2 = reference.replaceParent(space2);

        assertNotSame(reference, referenceSpace2);
        assertTrue(checkParamMap(referenceSpace2, map1));
        assertSame(space2, referenceSpace2.getParent());

        assertSame(reference.replaceParent(space), reference);
    }

    @Test
    void replaceParent2()
    {
        Map<String, Serializable> map1 = getParamMap(3);
        Map<String, Serializable> map2 = getParamMap(2);
        Map<String, Serializable> map3 = getParamMap(1);

        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI, null, map3);
        EntityReference wiki2 = new EntityReference("wiki2", EntityType.WIKI);

        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki, map2);
        EntityReference space2 = new EntityReference("space2", EntityType.SPACE, wiki);

        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space, map1);
        EntityReference referenceSpace2 = reference.replaceParent(space, space2);
        EntityReference referenceWiki2 = reference.replaceParent(wiki, wiki2);

        assertNotSame(reference, referenceSpace2);
        assertTrue(checkParamMap(referenceSpace2, map1));
        assertSame(space2, referenceSpace2.getParent());

        assertNotSame(reference, referenceWiki2);
        assertTrue(checkParamMap(referenceWiki2, map1));
        assertNotSame(space, referenceWiki2.getParent());
        assertTrue(checkParamMap(referenceWiki2.getParent(), map2));
        assertSame(wiki2, referenceWiki2.getParent().getParent());

        assertSame(reference.replaceParent(wiki, wiki), reference);
        assertSame(reference.replaceParent(space, space), reference);
    }

    @Test
    void replaceUnknownParent2()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference wiki2 = new EntityReference("wiki2", EntityType.WIKI);

        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki);

        EntityReference reference = new EntityReference("nowiki", EntityType.WIKI);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> space.replaceParent(reference, wiki2));

        assertEquals(
            "The old reference [Wiki nowiki] does not belong to the parents chain of the reference [Wiki wiki]",
            e.getMessage());
    }

    @Test
    void constructorCloneNullReference()
    {
        EntityReference wikiReference = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference wiki2Reference = new EntityReference("wiki2", EntityType.WIKI);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> new EntityReference(null, wikiReference, wiki2Reference));

        assertEquals("Cloned reference must not be null", e.getMessage());
    }

    @Test
    void appendParent()
    {
        Map<String, Serializable> map1 = getParamMap(3);
        Map<String, Serializable> map2 = getParamMap(2);

        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI, null, map2);

        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki, map1);
        EntityReference spaceAlone = new EntityReference(SPACE_NAME, EntityType.SPACE, null, map1);

        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space);
        EntityReference referenceSpace = new EntityReference(PAGE_NAME, EntityType.DOCUMENT).appendParent(space);
        EntityReference referenceWiki = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, spaceAlone).appendParent(wiki);

        assertNotSame(reference, referenceSpace);
        assertEquals(reference, referenceSpace);
        assertSame(reference.getParent(), referenceSpace.getParent());

        assertNotSame(reference, referenceWiki);
        assertEquals(reference, referenceWiki);
        assertSame(reference.getParent().getParent(), referenceSpace.getParent().getParent());
    }

    @Test
    void removeParent()
    {
        Map<String, Serializable> map1 = getParamMap(3);
        Map<String, Serializable> map2 = getParamMap(2);

        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference space = new EntityReference(SPACE_NAME, EntityType.SPACE, wiki, map2);
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, space, map1);
        EntityReference referenceSpace = reference.removeParent(space);
        EntityReference referenceWiki = reference.removeParent(wiki);

        assertEquals(reference.getName(), referenceSpace.getName());
        assertTrue(checkParamMap(referenceSpace, map1));
        assertNull(referenceSpace.getParent());
        assertEquals(reference.getName(), referenceWiki.getName());

        assertTrue(checkParamMap(referenceWiki, map1));
        assertEquals(reference.getParent().getName(), referenceWiki.getParent().getName());
        assertTrue(checkParamMap(referenceWiki.getParent(), map2));
        assertNull(referenceWiki.getParent().getParent());
    }

    @Test
    void hasParent()
    {
        EntityReference wiki = new EntityReference(WIKI_NAME, EntityType.WIKI);
        EntityReference alice = new EntityReference("alice", EntityType.SPACE, wiki);
        EntityReference bob = new EntityReference("bob", EntityType.SPACE, alice);
        EntityReference carol = new EntityReference("carol", EntityType.DOCUMENT, bob);

        assertTrue(wiki.hasParent(null));
        assertFalse(wiki.hasParent(wiki));
        assertFalse(wiki.hasParent(alice));

        assertFalse(alice.hasParent(null));
        assertTrue(alice.hasParent(wiki));
        assertFalse(alice.hasParent(alice));
        assertFalse(alice.hasParent(bob));
        assertFalse(alice.hasParent(carol));

        assertTrue(bob.hasParent(wiki));
        assertTrue(bob.hasParent(alice));

        assertFalse(carol.hasParent(null));
        assertTrue(carol.hasParent(wiki));
        assertTrue(carol.hasParent(alice));
        assertTrue(carol.hasParent(bob));
        assertFalse(carol.hasParent(carol));

        assertFalse(carol.hasParent(bob.removeParent(alice)));
        assertFalse(carol.hasParent(bob.removeParent(wiki)));
    }

    @Test
    void entityReferenceSerialization() throws Exception
    {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ObjectOutputStream oos = new ObjectOutputStream(baos);

        EntityReference reference =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
                new EntityReference(SPACE_NAME, EntityType.SPACE,
                    new EntityReference(WIKI_NAME, EntityType.WIKI, null, getParamMap(1)), getParamMap(2)),
                getParamMap(3));

        oos.writeObject(reference);

        ByteArrayInputStream bais = new ByteArrayInputStream(baos.toByteArray());
        ObjectInputStream ois = new ObjectInputStream(bais);

        EntityReference outRefs = (EntityReference) ois.readObject();

        assertEquals(reference, outRefs);
    }

    @Test
    void validateToString()
    {
        EntityReference reference1 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT,
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI)));
        assertEquals("Document wiki:space.page", reference1.toString());

        EntityReference reference2 = new EntityReference(PAGE_NAME, EntityType.DOCUMENT);
        assertEquals("Document page", reference2.toString());

        EntityReference reference3 =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, new EntityReference(SPACE_NAME, EntityType.SPACE));
        assertEquals("Document space.page", reference3.toString());

        // We don't handle parameters in Entity Reference because they're internal and not exposed and at the moment
        // they can only be used in a restricted manner (only LOCALE) by a DocumentReference.
        Map<String, Serializable> map = new HashMap<>();
        map.put("key1", "value1");
        EntityReference reference4 =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, new EntityReference(SPACE_NAME, EntityType.SPACE), map);
        assertEquals("Document space.page", reference4.toString());

        EntityReference reference5 = new EntityReference("attachment", EntityType.ATTACHMENT, reference1);
        assertEquals("Attachment wiki:space.page@attachment", reference5.toString());
    }

    @Test
    void removeParameters()
    {
        EntityReference parent =
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI));
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, parent);
        EntityReference referenceWithParameters = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, parent,
            Map.of("key", "value"));

        EntityReference recursiveResult = referenceWithParameters.removeParameters(true);
        assertEquals(reference, recursiveResult);
        EntityReference nonRecursiveResult = referenceWithParameters.removeParameters(false);
        assertEquals(reference, nonRecursiveResult);
        assertSame(parent, recursiveResult.getParent());
        assertSame(parent, nonRecursiveResult.getParent());
    }

    @Test
    void removeParametersRecursive()
    {
        EntityReference parent =
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI,
                Map.of("wikiKey", "wikiValue")), Map.of("spaceKey", "spaceValue"));
        EntityReference reference = new EntityReference(PAGE_NAME, EntityType.DOCUMENT, parent);
        EntityReference parentWithoutParameters =
            new EntityReference(SPACE_NAME, EntityType.SPACE, new EntityReference(WIKI_NAME, EntityType.WIKI));
        EntityReference referenceWithoutParameters =
            new EntityReference(PAGE_NAME, EntityType.DOCUMENT, parentWithoutParameters);

        assertEquals(referenceWithoutParameters, reference.removeParameters(true));
        assertSame(reference, reference.removeParameters(false));
        assertEquals(parentWithoutParameters, parent.removeParameters(true));
    }

    @Test
    void getParentType()
    {
        // no parent, no custom type, and no fallback for wiki
        EntityReference wikiReference = new EntityReference(WIKI_NAME, EntityType.WIKI);
        assertNull(wikiReference.getParentType());

        // parent type
        EntityReference spaceReference = new EntityReference(SPACE_NAME, EntityType.SPACE, wikiReference);
        assertEquals(EntityType.WIKI, spaceReference.getParentType());

        // parent is set, so custom type cannot be set
        spaceReference =
            new EntityReference(spaceReference, Map.of(EntityReference.PARENT_TYPE_PARAMETER, EntityType.SPACE));
        assertEquals(EntityType.WIKI, spaceReference.getParentType());

        // no parent, no custom type, but fallback on first allowed parent type
        spaceReference = new EntityReference(SPACE_NAME, EntityType.SPACE);
        assertEquals(EntityType.WIKI, spaceReference.getParentType());

        // custom type
        spaceReference =
            new EntityReference(spaceReference, Map.of(EntityReference.PARENT_TYPE_PARAMETER, EntityType.SPACE));
        assertEquals(EntityType.SPACE, spaceReference.getParentType());

        // custom type
        spaceReference = new EntityReference(SPACE_NAME, EntityType.SPACE,
            Map.of(EntityReference.PARENT_TYPE_PARAMETER, "SPACE"));
        assertEquals(EntityType.SPACE, spaceReference.getParentType());

        // invalid parent type, fallback on first allowed parent type
        Map<String, Serializable> parametersMap =
            Map.of(EntityReference.PARENT_TYPE_PARAMETER, EntityType.PAGE);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
            new EntityReference(SPACE_NAME, EntityType.SPACE, parametersMap));
        assertEquals("The parent type [PAGE] does not belong to the allowed parents", exception.getMessage());

        // invalid parent type value.
        Map<String, Serializable> parametersMap2 = Map.of(EntityReference.PARENT_TYPE_PARAMETER,42);
        exception = assertThrows(IllegalArgumentException.class, () ->
            new EntityReference(SPACE_NAME, EntityType.SPACE, parametersMap2));
        assertEquals("No enum constant org.xwiki.model.EntityType.42", exception.getMessage());

        // custom type lowercase
        spaceReference = new EntityReference(SPACE_NAME, EntityType.SPACE,
            Map.of(EntityReference.PARENT_TYPE_PARAMETER, "space"));
        assertEquals(EntityType.SPACE, spaceReference.getParentType());
    }
}
