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
package org.xwiki.store.merge.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.cache.Cache;
import org.xwiki.cache.CacheManager;
import org.xwiki.diff.ConflictDecision;
import org.xwiki.diff.internal.DefaultConflictDecision;
import org.xwiki.diff.internal.DefaultDiffManager;
import org.xwiki.logging.LogLevel;
import org.xwiki.logging.event.LogEvent;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.store.merge.MergeConflict;
import org.xwiki.store.merge.MergeConflictDecision;
import org.xwiki.store.merge.MergeConflictDecisionsManager;
import org.xwiki.store.merge.MergeDocumentResult;
import org.xwiki.store.merge.MergeLocation;
import org.xwiki.store.merge.MergeManagerResult;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.doc.merge.MergeConfiguration;
import com.xpn.xwiki.doc.merge.MergeException;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.classes.BaseClass;
import com.xpn.xwiki.objects.classes.StringClass;
import com.xpn.xwiki.objects.classes.TextAreaClass;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ComponentList({ DefaultDiffManager.class })
@ComponentTest
class DefaultMergeManagerTest
{
    @InjectMockComponents
    private DefaultMergeManager mergeManager;

    @MockComponent
    private MergeConflictDecisionsManager conflictDecisionsManager;

    private DocumentReference documentReference;
    private EntityReference userReference;
    private List<ConflictDecision> conflictDecisionList;

    @BeforeEach
    void setup()
    {
        this.documentReference = new DocumentReference("xwiki", "Space", "Page");
        this.userReference = new DocumentReference("xwiki", "XWiki", "User");
        this.conflictDecisionList = new ArrayList<>();

        when(conflictDecisionsManager.getConflictDecisionList(documentReference, userReference))
            .thenReturn(conflictDecisionList);
    }

    @Test
    void mergeWhenDifferences()
    {
        MergeManagerResult<String, String> result =
            mergeManager.mergeLines("content", "content\n", "content", new MergeConfiguration());
        assertEquals("content\n", result.getMergeResult());
        assertTrue(result.isModified());
        assertFalse(result.hasConflicts());

        MergeConfiguration mergeConfiguration = new MergeConfiguration();
        mergeConfiguration.setConcernedDocument(documentReference);
        mergeConfiguration.setUserReference(userReference);

        result =
            mergeManager.mergeLines("content", "content\n", "content", mergeConfiguration);
        assertEquals("content\n", result.getMergeResult());
        assertTrue(result.isModified());
        assertFalse(result.hasConflicts());
        verify(conflictDecisionsManager).getConflictDecisionList(documentReference, userReference);
    }

    @Test
    void mergeWhenCurrentStringDoesntEndWithNewLine()
    {
        MergeManagerResult<String, String> result = mergeManager.mergeLines("content", "content", "content",
            new MergeConfiguration());
        assertEquals("content", result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeWhenCurrentStringEndsWithNewLine()
    {
        MergeManagerResult<String, String> result = mergeManager.mergeLines("content\n", "content\n", "content\n",
            new MergeConfiguration());
        assertEquals("content\n", result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeObjectSimple()
    {
        MergeManagerResult<String, String> result = mergeManager.mergeObject("old", "new", "old",
            new MergeConfiguration());
        assertEquals("new", result.getMergeResult());
        assertTrue(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeObjectAlreadyDone()
    {
        MergeManagerResult<String, String> result = mergeManager.mergeObject("old", "new", "new",
            new MergeConfiguration());
        assertEquals("new", result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeObjectWhileModified()
    {
        MergeManagerResult<String, String> result = mergeManager.mergeObject("old", "new", "old modified",
            new MergeConfiguration());
        assertEquals("old modified", result.getMergeResult());
        assertFalse(result.isModified());
        // conflicts are flagged as errors in the log
        assertFalse(result.getLog().getLogs(LogLevel.ERROR).isEmpty());
        assertTrue(result.hasConflicts());

    }

    @Test
    void mergeListSimple()
    {
        List<String> current = new ArrayList<String>(Arrays.asList("old1", "old2"));
        MergeManagerResult<List<String>, String> result = mergeManager.mergeList(Arrays.asList("old1", "old2"),
            Arrays.asList("new1", "new2"), current, new MergeConfiguration());
        assertEquals(Arrays.asList("new1", "new2"), result.getMergeResult());
        assertTrue(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeListAlreadyDone()
    {
        List<String> current = new ArrayList<String>(Arrays.asList("new1", "new2"));
        MergeManagerResult<List<String>, String> result = mergeManager.mergeList(Arrays.asList("old1", "old2"),
            Arrays.asList("new1", "new2"), current, new MergeConfiguration());
        assertEquals(Arrays.asList("new1", "new2"), result.getMergeResult());
        assertEquals(Arrays.asList("new1", "new2"), current);
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeListWhileModified()
    {
        List<String> current = new ArrayList<String>(Arrays.asList("new1", "old modified2"));
        MergeManagerResult<List<String>, String> result = mergeManager.mergeList(Arrays.asList("new1", "old2"),
            Arrays.asList("new1", "new2"), current, new MergeConfiguration());
        assertEquals(Arrays.asList("new1", "old modified2"), result.getMergeResult());
        assertFalse(result.isModified());
        // conflicts are flagged as errors in the log
        assertFalse(result.getLog().getLogs(LogLevel.ERROR).isEmpty());
        assertTrue(result.hasConflicts());

        // Apply a decision to fix the conflict
        ConflictDecision<String> conflictDecision = new DefaultConflictDecision<>(result.getConflicts().get(0));
        conflictDecision.setCustom(Arrays.asList("Foo", "Bar", "Thing"));
        this.conflictDecisionList.add(conflictDecision);

        MergeConfiguration mergeConfiguration = new MergeConfiguration();
        mergeConfiguration.setUserReference(this.userReference);
        mergeConfiguration.setConcernedDocument(this.documentReference);

        result = mergeManager.mergeList(Arrays.asList("new1", "old2"),
            Arrays.asList("new1", "new2"), current, mergeConfiguration);
        assertEquals(Arrays.asList("new1", "old modified2"), current);
        assertEquals(Arrays.asList("new1", "Foo", "Bar", "Thing"), result.getMergeResult());
        assertTrue(result.isModified());
        assertTrue(result.getLog().getLogs(LogLevel.ERROR).isEmpty());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeCharactersSimple()
    {
        MergeManagerResult<String, Character> result =
            mergeManager.mergeCharacters("ab", "aib", "abc", new MergeConfiguration());
        assertEquals("aibc", result.getMergeResult());
        assertTrue(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeCharactersNull()
    {
        MergeManagerResult<String, Character> result =
            mergeManager.mergeCharacters(null, null, null, new MergeConfiguration());
        assertNull(result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeCharactersEmpty()
    {
        MergeManagerResult<String, Character> result =
            mergeManager.mergeCharacters("", "", "", new MergeConfiguration());
        assertEquals("", result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Test
    void mergeCharactersWhileModified()
    {
        MergeManagerResult<String, Character> result =
            mergeManager.mergeCharacters("ab", "aib", "ajb", new MergeConfiguration());
        assertEquals("ajb", result.getMergeResult());
        assertFalse(result.isModified());
        assertTrue(result.hasConflicts());
    }

    @Test
    void mergeCharactersNoChanges()
    {
        MergeManagerResult<String, Character> result =
            mergeManager.mergeCharacters("ab", "ab", "ab", new MergeConfiguration());
        assertEquals("ab", result.getMergeResult());
        assertFalse(result.isModified());
        assertFalse(result.hasConflicts());
    }

    @Nested
    @ComponentList(value = {
        DefaultDiffManager.class,
        DefaultMergeManager.class,
        DefaultMergeConflictDecisionsManager.class
    })
    @ReferenceComponentList
    @OldcoreTest
    class MergeManagerDocumentsTest
    {
        @InjectMockitoOldcore
        private MockitoOldcore oldcore;

        @InjectMockComponents
        private DefaultMergeManager mergeManager;

        @MockComponent
        private CacheManager cacheManager;

        private XWikiDocument currentDocument;

        private XWikiDocument previousDocument;

        private XWikiDocument nextDocument;

        private BaseObject xobject;

        private BaseClass xclass;

        private MergeConfiguration configuration;

        private Cache<Object> conflictsCache;

        @BeforeEach
        void before()
        {
            this.currentDocument = new XWikiDocument(new DocumentReference("wiki", "space", "page"));
            this.previousDocument = this.currentDocument.clone();
            this.nextDocument = this.currentDocument.clone();

            this.xclass = new BaseClass();
            this.xclass.setDocumentReference(new DocumentReference("wiki", "classspace", "class"));
            this.xclass.addTextField("string", "String", 30);
            this.xclass.addTextAreaField("area", "Area", 10, 10);
            this.xclass.addTextAreaField("puretextarea", "Pure text area", 10, 10);
            // set the text areas an non interpreted content
            ((TextAreaClass) this.xclass.getField("puretextarea")).setContentType("puretext");
            this.xclass.addPasswordField("passwd", "Password", 30);
            this.xclass.addBooleanField("boolean", "Boolean", "yesno");
            this.xclass.addNumberField("int", "Int", 10, "integer");
            this.xclass.addStaticListField("stringlist", "StringList", "value1, value2");

            this.xobject = new BaseObject();
            this.xobject.setXClassReference(this.xclass.getDocumentReference());
            this.xobject.setStringValue("string", "string");
            this.xobject.setLargeStringValue("area", "area");
            this.xobject.setStringValue("passwd", "passwd");
            this.xobject.setIntValue("boolean", 1);
            this.xobject.setIntValue("int", 42);
            this.xobject.setStringListValue("stringlist", Arrays.asList("VALUE1", "VALUE2"));

            this.configuration = new MergeConfiguration();
        }

        private MergeDocumentResult merge() throws Exception
        {
            MergeDocumentResult result = this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument,
                this.currentDocument, this.configuration);

            List<LogEvent> exception = result.getLog().getLogs(LogLevel.ERROR);
            if (!exception.isEmpty()) {
                throw new MergeException(exception.get(0).getFormattedMessage(), exception.get(0).getThrowable());
            }

            return result;
        }

        // Tests

        // #merge

        @Test
        void testMergeContent() throws Exception
        {
            this.previousDocument.setContent("some content");
            this.nextDocument.setContent("some new content");
            this.currentDocument.setContent("some content");

            merge();

            assertEquals("some new content", this.currentDocument.getContent());
        }

        @Test
        void testMergeDefaultLocale() throws Exception
        {
            this.previousDocument.setDefaultLocale(Locale.ENGLISH);
            this.nextDocument.setDefaultLocale(Locale.FRENCH);
            this.currentDocument.setDefaultLocale(Locale.ENGLISH);

            merge();

            assertEquals(Locale.FRENCH, this.currentDocument.getDefaultLocale());
        }

        @Test
        void testMergeContentModified() throws Exception
        {
            this.previousDocument.setContent("some content");
            this.nextDocument.setContent("some content\nafter");
            this.currentDocument.setContent("before\nsome content");

            merge();

            assertEquals("before\nsome content\nafter", this.currentDocument.getContent());

            this.previousDocument.setContent("some content");
            this.nextDocument.setContent("some content\nafter");
            this.currentDocument.setContent("some content");

            merge();

            assertEquals("some content\nafter", this.currentDocument.getContent());
        }

        @Test
        void testMergeNewObjectAdded() throws Exception
        {
            this.nextDocument.addXObject(this.xobject);

            merge();

            assertEquals(this.xobject, this.currentDocument.getXObject(this.xclass.getReference(), 0));
        }

        @Test
        void testMergeNewObjectRemoved() throws Exception
        {
            this.previousDocument.addXObject(this.xobject);
            this.currentDocument.addXObject(this.xobject.clone());

            merge();

            assertNull(this.currentDocument.getXObject(this.xclass.getReference(), 0));
        }

        @Test
        void testMergeObjectModified() throws Exception
        {
            BaseObject previousobj = this.xobject;
            previousobj.setStringValue("test", "test1");
            this.previousDocument.addXObject(previousobj);

            BaseObject obj = this.xobject.clone();
            obj.setStringValue("test", "test1");
            this.currentDocument.addXObject(obj);

            BaseObject newobj = this.xobject.clone();
            newobj.setStringValue("test", "test2");
            this.nextDocument.addXObject(newobj);

            merge();

            BaseObject mergedobj = this.currentDocument.getXObject(this.xclass.getReference(), 0);

            assertNotNull(mergedobj);
            assertEquals("test2", mergedobj.getStringValue("test"));
        }

        @Test
        void testMergeCurrentObjectRemoved()
        {
            this.xobject.setStringValue("test", "");
            this.xobject.setStringValue("previoustest", "previoustest");
            this.previousDocument.addXObject(this.xobject);

            BaseObject newobj = this.xobject.clone();
            newobj.setStringValue("test", "test2");
            newobj.setStringValue("newtest", "newtest");
            this.nextDocument.addXObject(newobj);

            MergeDocumentResult result = this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument,
                this.currentDocument, this.configuration);
            List<LogEvent> logs = result.getLog().getLogs(LogLevel.ERROR);
            // The whole object is in conflict, so there is a single log whatever the number of modified properties.
            assertEquals(1, logs.size());
            assertEquals("Collision found on object [Object wiki:space.page^classspace.class[0]]",
                logs.get(0).getFormattedMessage());

            BaseObject mergedobj = ((XWikiDocument) result.getMergeResult()).getXObject(this.xclass.getReference(), 0);
            assertNull(mergedobj);
        }

        @Test
        void testMergeCurrentObjectRemovedFallbackNext()
        {
            this.configuration.setConflictFallbackVersion(MergeConfiguration.ConflictFallbackVersion.NEXT);
            this.xobject.setStringValue("test", "");
            this.xobject.setStringValue("previoustest", "previoustest");
            this.previousDocument.addXObject(this.xobject);

            BaseObject newobj = this.xobject.clone();
            newobj.setStringValue("test", "test2");
            newobj.setStringValue("newtest", "newtest");
            this.nextDocument.addXObject(newobj);

            MergeDocumentResult result = this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument,
                this.currentDocument, this.configuration);
            List<LogEvent> logs = result.getLog().getLogs(LogLevel.ERROR);
            // We get a single log because at second pass the object is set.
            assertEquals(1, logs.size());
            assertEquals("Collision found on object [Object wiki:space.page^classspace.class[0]]", logs.get(0).getFormattedMessage());

            BaseObject mergedobj = ((XWikiDocument) result.getMergeResult()).getXObject(this.xclass.getReference(), 0);
            assertEquals(newobj, mergedobj);
        }

        @Test
        void testMergeAttachmentEquals() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.previousDocument.addAttachment(attachment);
            this.nextDocument.addAttachment(attachment.clone());
            this.currentDocument.addAttachment(attachment.clone());

            MergeDocumentResult result = merge();

            assertFalse(result.isModified());
        }

        @Test
        void testMergeAttachmentEqualsDeletedCurrent() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.previousDocument.addAttachment(attachment);
            this.nextDocument.addAttachment(attachment.clone());

            MergeDocumentResult result = merge();

            assertFalse(result.isModified());
        }

        @Test
        void testMergeAttachmentEqualsAddedCurrent() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.currentDocument.addAttachment(attachment);

            MergeDocumentResult result = merge();

            assertFalse(result.isModified());
        }

        @Test
        void testMergeAttachmentEqualsModifiedCurrent() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.previousDocument.addAttachment(attachment);
            this.nextDocument.addAttachment(attachment.clone());

            attachment = attachment.clone();
            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 });
            attachment.setLongSize(9);

            this.currentDocument.addAttachment(attachment);

            MergeDocumentResult result = merge();

            assertFalse(result.isModified());
        }

        @Test
        void testMergeAttachmentNew() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.nextDocument.addAttachment(attachment);

            MergeDocumentResult result = merge();

            assertTrue(result.isModified());

            XWikiAttachment newAttachment = this.currentDocument.getAttachment("file");

            assertNotNull(newAttachment);
            assertEquals(10, newAttachment.getLongSize());
            assertArrayEquals(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 }, newAttachment.getContent(null));
        }

        @Test
        void mergeAttachmentNewButAddedInCurrent() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.currentDocument.addAttachment(attachment);
            this.nextDocument.addAttachment(attachment);

            MergeDocumentResult result = merge();

            assertFalse(result.isModified());
            List<LogEvent> logs = result.getLog().getLogs(LogLevel.WARN);
            assertEquals(1, logs.size());
            assertEquals("Attachment [Attachment wiki:space.page@file] already added",
                logs.get(0).getFormattedMessage());

            XWikiAttachment newAttachment = this.currentDocument.getAttachment("file");
            assertSame(attachment, newAttachment);
        }

        @Test
        void testMergeAttachmentDeleted() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.currentDocument.addAttachment(attachment);
            this.previousDocument.addAttachment(attachment.clone());

            MergeDocumentResult result = merge();

            assertTrue(result.isModified());

            XWikiAttachment newAttachment = this.currentDocument.getAttachment("file");

            assertNull(newAttachment);
        }

        @Test
        void testMergeAttachmentModified() throws Exception
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.currentDocument.addAttachment(attachment);
            this.previousDocument.addAttachment(attachment.clone());

            attachment = attachment.clone();
            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 });
            attachment.setLongSize(9);

            this.nextDocument.addAttachment(attachment);

            MergeDocumentResult result = merge();

            assertTrue(result.isModified());

            XWikiAttachment newAttachment = this.currentDocument.getAttachment("file");

            assertNotNull(newAttachment);
            assertEquals(9, newAttachment.getLongSize());
            assertArrayEquals(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 }, newAttachment.getContent(null));
        }

        @Test
        void testMergeAttachmentModifiedDeletedInCurrent()
        {
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.previousDocument.addAttachment(attachment);

            attachment = attachment.clone();
            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 });
            attachment.setLongSize(9);

            this.nextDocument.addAttachment(attachment);

            MergeDocumentResult result = this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument,
                this.currentDocument, this.configuration);
            List<LogEvent> logs = result.getLog().getLogs(LogLevel.ERROR);
            assertEquals(1, logs.size());
            assertEquals("Collision found on attachment [Attachment wiki:space.page@file]",
                logs.get(0).getFormattedMessage());

            assertFalse(result.isModified());

            XWikiAttachment newAttachment = ((XWikiDocument) result.getMergeResult()).getAttachment("file");
            assertNull(newAttachment);
        }

        @Test
        void testMergeAttachmentModifiedDeletedInCurrentFallbackOnNext() throws Exception
        {
            this.configuration.setConflictFallbackVersion(MergeConfiguration.ConflictFallbackVersion.NEXT);
            XWikiAttachment attachment = new XWikiAttachment();

            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 });
            attachment.setLongSize(10);
            attachment.setFilename("file");

            this.previousDocument.addAttachment(attachment);

            attachment = attachment.clone();
            attachment.setContent(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 });
            attachment.setLongSize(9);

            this.nextDocument.addAttachment(attachment);

            MergeDocumentResult result = this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument,
                this.currentDocument, this.configuration);
            List<LogEvent> logs = result.getLog().getLogs(LogLevel.ERROR);
            assertEquals(1, logs.size());
            assertEquals("Collision found on attachment [Attachment wiki:space.page@file]",
                logs.get(0).getFormattedMessage());

            assertTrue(result.isModified());

            XWikiAttachment newAttachment = ((XWikiDocument) result.getMergeResult()).getAttachment("file");
            assertNotNull(newAttachment);
            assertEquals(9, newAttachment.getLongSize());
            assertArrayEquals(new byte[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 }, newAttachment.getContent(null));
        }

        // #apply

        @Test
        void testApplyWithUnmodifiedObject()
        {
            this.previousDocument.addXObject(this.xobject);
            this.currentDocument.addXObject(this.xobject.clone());

            assertFalse(this.previousDocument.apply(this.currentDocument, true));
        }

        @Test
        void testApplyWithModifiedObjectAndClean()
        {
            this.previousDocument.addXObject(this.xobject);
            BaseObject modifiedObject = this.xobject.clone();
            modifiedObject.setStringValue("string", "string2");
            this.currentDocument.addXObject(modifiedObject);

            assertTrue(this.previousDocument.apply(this.currentDocument, true));
            assertEquals("string2", this.xobject.getStringValue("string"));
        }

        @Test
        void testMergeWithAddedSameObject() throws Exception
        {
            this.currentDocument.addXObject(this.xobject);
            this.nextDocument.addXObject(this.xobject.clone());

            MergeDocumentResult result = merge();
            assertFalse(result.isModified());
            assertTrue(result.getLog().getLogs(LogLevel.ERROR).isEmpty());
        }

        @Test
        void testMergeWithAddedSameProperty() throws Exception
        {
            this.previousDocument.addXObject(xobject);
            BaseObject xobj = this.xobject.clone();
            xobj.setStringValue("another prop", "foo");
            this.currentDocument.addXObject(xobj);
            this.nextDocument.addXObject(xobj.clone());

            MergeDocumentResult result = merge();
            assertFalse(result.isModified());
            assertTrue(result.getLog().getLogs(LogLevel.ERROR).isEmpty());
        }

        private MergeDocumentResult mergeConflicting(MergeConflictDecision... decisions) throws Exception
        {
            DocumentReference user = new DocumentReference("wiki", "XWiki", "User");
            this.oldcore.getXWikiContext().setUserReference(user);
            MergeConflictDecisionsManager decisionsManager =
                this.oldcore.getMocker().getInstance(MergeConflictDecisionsManager.class);
            DocumentReference document = this.currentDocument.getDocumentReferenceWithLocale();
            Map<String, MergeConflict<?>> conflicts = new HashMap<>();
            for (MergeConflictDecision decision : decisions) {
                conflicts.put(decision.conflict().getId(), decision.conflict());
            }
            if (this.conflictsCache == null) {
                this.conflictsCache = mock();
                when(this.cacheManager.createNewCache(any())).thenReturn(this.conflictsCache);
            }
            when(this.conflictsCache.get(any())).thenReturn(conflicts);
            for (MergeConflictDecision decision : decisions) {
                assertTrue(decisionsManager.recordDecision(document, user, decision.conflict().getId(),
                    decision.type(), decision.custom()));
            }
            this.configuration.setProvidedVersionsModifiables(false);
            return this.mergeManager.mergeDocument(this.previousDocument, this.nextDocument, this.currentDocument,
                this.configuration);
        }

        private BaseObject getMergedObject(MergeDocumentResult result)
        {
            return ((XWikiDocument) result.getMergeResult()).getXObject(this.xclass.getReference(), 0);
        }

        private void setConflictingObjects(String property, String previous, String next, String current)
        {
            this.previousDocument.addXObject(this.xobject);
            BaseObject nextObject = this.xobject.clone();
            BaseObject currentObject = this.xobject.clone();
            if ("area".equals(property)) {
                this.xobject.setLargeStringValue(property, previous);
                nextObject.setLargeStringValue(property, next);
                currentObject.setLargeStringValue(property, current);
            } else {
                this.xobject.setStringValue(property, previous);
                nextObject.setStringValue(property, next);
                currentObject.setStringValue(property, current);
            }
            this.nextDocument.addXObject(nextObject);
            this.currentDocument.addXObject(currentObject);
        }

        @Test
        void conflictInLargeStringProperty() throws Exception
        {
            setConflictingObjects("area", "one\ntwo\nthree", "one\nnext\nthree", "one\ncurrent\nthree");
            // Same position as in the property, to verify that the decisions are not mixed.
            this.previousDocument.setContent("one\ntwo\nthree");
            this.nextDocument.setContent("one\nnext\nthree");
            this.currentDocument.setContent("one\ncurrent\nthree");

            MergeDocumentResult result = mergeConflicting();

            List<MergeConflict<?>> conflicts = result.getMergeConflicts();
            assertEquals(2, conflicts.size());
            assertEquals(new MergeLocation(MergeDocumentResult.DocumentPart.CONTENT), conflicts.get(0).getLocation());
            MergeConflict<?> conflict = conflicts.get(1);
            assertEquals(MergeConflict.Type.LINES, conflict.getType());
            assertEquals(MergeDocumentResult.DocumentPart.XOBJECTS, conflict.getLocation().part());
            assertEquals("area", conflict.getLocation().reference().getName());
            assertEquals("classspace.class[0]", conflict.getLocation().reference().getParent().getName());
            assertEquals(1, conflict.getDetail().get().getIndex());
            assertEquals(conflict.getId(), conflict.getDetail().get().getReference());
            assertEquals(conflicts, mergeConflicting().getMergeConflicts());

            result = mergeConflicting(new MergeConflictDecision(conflict, ConflictDecision.DecisionType.NEXT, null));

            assertEquals("one\nnext\nthree", getMergedObject(result).getLargeStringValue("area"));
            assertEquals(List.of(conflicts.get(0)), result.getMergeConflicts());
            assertEquals(1, result.getConflictsNumber());

            result = mergeConflicting(
                new MergeConflictDecision(conflict, ConflictDecision.DecisionType.CUSTOM, List.of("custom")),
                new MergeConflictDecision(conflicts.get(0), ConflictDecision.DecisionType.PREVIOUS, null));

            assertEquals("one\ncustom\nthree", getMergedObject(result).getLargeStringValue("area"));
            assertEquals("one\ntwo\nthree", ((XWikiDocument) result.getMergeResult()).getContent());
            assertFalse(result.hasConflicts());
        }

        @ParameterizedTest
        @CsvSource({ "PREVIOUS, previous", "CURRENT, current", "NEXT, next" })
        void conflictInStringProperty(ConflictDecision.DecisionType decision, String expected) throws Exception
        {
            setConflictingObjects("string", "previous", "next", "current");

            MergeDocumentResult result = mergeConflicting();

            assertEquals(1, result.getMergeConflicts().size());
            assertEquals(1, result.getConflictsNumber());
            MergeConflict<?> conflict = result.getMergeConflicts().get(0);
            assertEquals(MergeConflict.Type.VALUE, conflict.getType());
            assertEquals("string", conflict.getLocation().reference().getName());
            assertEquals("current", getMergedObject(result).getStringValue("string"));

            result = mergeConflicting(new MergeConflictDecision(conflict, decision, null));

            assertFalse(result.hasConflicts());
            assertEquals(expected, getMergedObject(result).getStringValue("string"));
        }

        @ParameterizedTest
        @CsvSource({ "PREVIOUS, previous", "CURRENT,", "NEXT, next" })
        void conflictOnRemovedObject(ConflictDecision.DecisionType decision, String expected) throws Exception
        {
            setConflictingObjects("string", "previous", "next", "unused");
            this.nextDocument.getXObject(this.xclass.getReference(), 0).setLargeStringValue("area", "next");
            this.currentDocument.removeXObject(this.currentDocument.getXObject(this.xclass.getReference(), 0));

            MergeDocumentResult result = mergeConflicting();

            // There is a single conflict even if several properties are modified.
            assertEquals(1, result.getMergeConflicts().size());
            assertEquals(1, result.getConflictsNumber());
            MergeConflict<?> conflict = result.getMergeConflicts().get(0);
            assertEquals(MergeConflict.Type.ENTITY, conflict.getType());
            assertEquals("classspace.class[0]", conflict.getLocation().reference().getName());
            assertNull(getMergedObject(result));

            result = mergeConflicting(new MergeConflictDecision(conflict, decision, null));

            assertFalse(result.hasConflicts());
            BaseObject mergedObject = getMergedObject(result);
            assertEquals(expected, mergedObject == null ? null : mergedObject.getStringValue("string"));
        }

        @ParameterizedTest
        @CsvSource({ "CURRENT, current", "NEXT," })
        void conflictOnObjectRemovedInNextVersion(ConflictDecision.DecisionType decision, String expected)
            throws Exception
        {
            setConflictingObjects("string", "previous", "unused", "current");
            this.nextDocument.removeXObject(this.nextDocument.getXObject(this.xclass.getReference(), 0));

            MergeConflict<?> conflict = mergeConflicting().getMergeConflicts().get(0);
            MergeDocumentResult result = mergeConflicting(new MergeConflictDecision(conflict, decision, null));

            assertFalse(result.hasConflicts());
            BaseObject mergedObject = getMergedObject(result);
            assertEquals(expected, mergedObject == null ? null : mergedObject.getStringValue("string"));
        }

        @Test
        void conflictInTitle() throws Exception
        {
            this.previousDocument.setTitle("previous");
            this.nextDocument.setTitle("next");
            this.currentDocument.setTitle("current");

            MergeConflict<?> conflict = mergeConflicting().getMergeConflicts().get(0);
            assertEquals(new MergeLocation(MergeDocumentResult.DocumentPart.TITLE), conflict.getLocation());

            MergeDocumentResult result =
                mergeConflicting(new MergeConflictDecision(conflict, ConflictDecision.DecisionType.NEXT, null));
            assertFalse(result.hasConflicts());
            assertEquals("next", ((XWikiDocument) result.getMergeResult()).getTitle());
        }

        @Test
        void conflictInClassProperty() throws Exception
        {
            for (XWikiDocument document : List.of(this.previousDocument, this.nextDocument, this.currentDocument)) {
                document.getXClass().addTextField("field", "Field", 30);
            }
            ((StringClass) this.nextDocument.getXClass().getField("field")).setSize(10);
            ((StringClass) this.currentDocument.getXClass().getField("field")).setSize(20);

            List<MergeConflict<?>> conflicts = mergeConflicting().getMergeConflicts();

            assertEquals(1, conflicts.size());
            assertEquals(MergeDocumentResult.DocumentPart.XCLASS, conflicts.get(0).getLocation().part());
            assertEquals("field", conflicts.get(0).getLocation().reference().getName());
        }
    }
}
