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

import java.util.Date;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.suigeneris.jrcs.rcs.Version;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.doc.XWikiDocumentArchive;
import com.xpn.xwiki.doc.XWikiSpace;
import com.xpn.xwiki.doc.rcs.XWikiPatch;
import com.xpn.xwiki.doc.rcs.XWikiRCSNodeContent;
import com.xpn.xwiki.doc.rcs.XWikiRCSNodeId;
import com.xpn.xwiki.doc.rcs.XWikiRCSNodeInfo;
import com.xpn.xwiki.internal.store.StoreConfiguration;
import com.xpn.xwiki.internal.store.hibernate.HibernateStore;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Validate {@link XWikiHibernateStore} and {@link XWikiHibernateVersioningStore} on a real (in-memory) database, since
 * what is saved depends on the state of the entities in the Hibernate session.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
class XWikiHibernateDatabaseTest
{
    private static final WikiReference WIKI = new WikiReference("xwiki");

    private static final SpaceReference PARENT_SPACE = new SpaceReference("Parent", WIKI);

    private static final SpaceReference SPACE = new SpaceReference("Space", PARENT_SPACE);

    private static final long DOCUMENT_ID = 42;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @InjectMockComponents
    private XWikiHibernateStore store;

    @InjectMockComponents
    private XWikiHibernateVersioningStore versioningStore;

    // The history is not needed to save a document in these tests
    @MockComponent
    private StoreConfiguration storeConfiguration;

    private HibernateStore hibernateStore;

    private SessionFactory sessionFactory;

    private interface StoreOperation
    {
        void execute() throws XWikiException;
    }

    @BeforeEach
    void setup() throws Exception
    {
        Configuration configuration = new Configuration();
        configuration.setProperty("hibernate.connection.driver_class", "org.hsqldb.jdbc.JDBCDriver");
        configuration.setProperty("hibernate.connection.url", "jdbc:hsqldb:mem:storetest;shutdown=true");
        configuration.setProperty("hibernate.connection.username", "sa");
        configuration.setProperty("hibernate.connection.password", "");
        configuration.setProperty("hibernate.hbm2ddl.auto", "create-drop");
        configuration.addResource("xwiki.hbm.xml");
        this.sessionFactory = configuration.buildSessionFactory();

        this.hibernateStore = this.oldcore.getMocker().getInstance(HibernateStore.class);
        when(this.hibernateStore.getSessionFactory()).thenReturn(this.sessionFactory);
    }

    @AfterEach
    void tearDown()
    {
        this.sessionFactory.close();
    }

    /**
     * Execute the passed operation in its own session and transaction.
     */
    private void inTransaction(StoreOperation operation) throws XWikiException
    {
        try (Session session = this.sessionFactory.openSession()) {
            when(this.hibernateStore.getCurrentSession()).thenReturn(session);
            session.beginTransaction();
            operation.execute();
            session.getTransaction().commit();
        }
    }

    private void saveDocument(XWikiDocument document) throws XWikiException
    {
        inTransaction(() -> this.store.saveXWikiDoc(document, this.oldcore.getXWikiContext(), false));
    }

    private boolean isHidden(SpaceReference reference)
    {
        return this.sessionFactory
            .fromSession(session -> session.find(XWikiSpace.class, XWikiSpace.getId(reference)).isHidden());
    }

    private XWikiRCSNodeInfo createNode(Version version, String content)
    {
        XWikiRCSNodeInfo node = new XWikiRCSNodeInfo(new XWikiRCSNodeId(WIKI, DOCUMENT_ID, version));
        node.setDate(new Date());
        XWikiRCSNodeContent nodeContent = new XWikiRCSNodeContent();
        nodeContent.setPatch(new XWikiPatch(content, false));
        node.setContent(nodeContent);

        return node;
    }

    private void saveNode(XWikiRCSNodeInfo node, XWikiRCSNodeContent content) throws XWikiException
    {
        XWikiDocumentArchive archive = new XWikiDocumentArchive(WIKI, DOCUMENT_ID);
        archive.getUpdatedNodeInfos().add(node);
        archive.getUpdatedNodeContents().add(content);

        inTransaction(
            () -> this.versioningStore.saveXWikiDocArchive(archive, false, this.oldcore.getXWikiContext()));
    }

    private void assertNodeContent(String expected, XWikiRCSNodeId id) throws XWikiException
    {
        inTransaction(() -> {
            XWikiRCSNodeContent content =
                this.versioningStore.loadRCSNodeContent(id, false, this.oldcore.getXWikiContext());
            assertEquals(expected, content.getPatch().getContent());
            assertEquals(id, content.getId());
        });
    }

    @Test
    void hiddenStateOfSpaces() throws Exception
    {
        XWikiDocument document = new XWikiDocument(new DocumentReference("Page", SPACE));
        document.setHidden(true);
        saveDocument(document);

        assertTrue(isHidden(SPACE));
        assertTrue(isHidden(PARENT_SPACE));

        // A visible document makes its space and the parents of its space visible
        XWikiDocument otherDocument = new XWikiDocument(new DocumentReference("OtherPage", SPACE));
        saveDocument(otherDocument);

        assertFalse(isHidden(SPACE));
        assertFalse(isHidden(PARENT_SPACE));

        // The spaces are hidden again when they don't contain any visible document anymore
        otherDocument.setHidden(true);
        saveDocument(otherDocument);

        assertTrue(isHidden(SPACE));
        assertTrue(isHidden(PARENT_SPACE));
    }

    @Test
    void saveAndLoadHistoryNode() throws Exception
    {
        XWikiRCSNodeInfo node = createNode(new Version(1, 1), "content");
        XWikiRCSNodeContent content = node.getContent(null);

        // New node
        saveNode(node, content);
        assertNodeContent("content", node.getId());

        // Existing node
        content.setPatch(new XWikiPatch("modified content", false));
        saveNode(node, content);
        assertNodeContent("modified content", node.getId());
    }

    @Test
    void loadMissingHistoryNode() throws Exception
    {
        XWikiRCSNodeId id = new XWikiRCSNodeId(WIKI, DOCUMENT_ID, new Version(1, 1));

        inTransaction(() -> {
            XWikiException exception = assertThrows(XWikiException.class,
                () -> this.versioningStore.loadRCSNodeContent(id, false, this.oldcore.getXWikiContext()));
            assertEquals("Error number 3212 in 3: No content found for the version [1.1] of the document with id [42]",
                exception.getMessage());
        });
    }
}
