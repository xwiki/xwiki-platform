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
package org.xwiki.store.merge;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.xwiki.diff.Chunk;
import org.xwiki.diff.Conflict;
import org.xwiki.diff.Delta;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.store.merge.MergeDocumentResult.DocumentPart;

import com.xpn.xwiki.doc.merge.MergeConfiguration;
import com.xpn.xwiki.doc.merge.MergeConfiguration.ConflictFallbackVersion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MergeConflict} and the way it's located and collected.
 *
 * @version $Id$
 */
class MergeConflictTest
{
    private static final MergeLocation CONTENT = new MergeLocation(DocumentPart.CONTENT);

    private static MergeLocation property(String name)
    {
        return new MergeLocation(DocumentPart.XOBJECTS, new EntityReference(name, EntityType.OBJECT_PROPERTY));
    }

    private static Conflict<String> detail(String reference)
    {
        Conflict<String> conflict = mock();
        when(conflict.getReference()).thenReturn(reference);
        return conflict;
    }

    @Test
    void identifier()
    {
        MergeConflict<String> conflict = new MergeConflict<>(property("a"), MergeConflict.Type.LINES, detail("1"));
        MergeConflict<String> same = new MergeConflict<>(property("a"), MergeConflict.Type.LINES, detail("1"));
        assertEquals(conflict.getId(), same.getId());
        assertEquals(conflict, same);
        assertEquals(conflict.hashCode(), same.hashCode());
        assertTrue(conflict.toString().contains(conflict.getId()));

        // The same change at another location is another conflict.
        for (MergeConflict<String> other : List.of(
            new MergeConflict<>(property("b"), MergeConflict.Type.LINES, detail("1")),
            new MergeConflict<>(CONTENT, MergeConflict.Type.LINES, detail("1")),
            new MergeConflict<>(property("a"), MergeConflict.Type.LINES, detail("2")),
            new MergeConflict<String>(property("a"), MergeConflict.Type.VALUE))) {
            assertNotEquals(conflict.getId(), other.getId());
            assertNotEquals(conflict, other);
        }
    }

    @Test
    void detail()
    {
        assertTrue(new MergeConflict<>(CONTENT, MergeConflict.Type.VALUE).getDetail().isEmpty());

        Conflict<String> original = detail("1");
        Delta<String> current = mock();
        Delta<String> next = mock();
        Chunk<String> chunk = mock();
        when(original.getIndex()).thenReturn(3);
        when(original.getDeltaCurrent()).thenReturn(current);
        when(original.getDeltaNext()).thenReturn(next);
        when(original.concerns(current)).thenReturn(true);
        when(original.concerns(chunk)).thenReturn(true);

        MergeConflict<String> conflict = new MergeConflict<>(CONTENT, MergeConflict.Type.LINES, original);
        Conflict<String> detail = conflict.getDetail().orElseThrow();

        assertEquals(conflict.getId(), detail.getReference());
        assertEquals(3, detail.getIndex());
        assertSame(current, detail.getDeltaCurrent());
        assertSame(next, detail.getDeltaNext());
        assertTrue(detail.concerns(current));
        assertFalse(detail.concerns(next));
        assertTrue(detail.concerns(chunk));
    }

    @Test
    void collectInDocumentResult()
    {
        MergeConflict<String> conflict = new MergeConflict<>(property("a"), MergeConflict.Type.VALUE);
        MergeManagerResult<String, String> partResult = new MergeManagerResult<>();
        partResult.addMergeConflicts(List.of(conflict));
        partResult.addMergeConflicts(List.of(new MergeConflict<>(property("a"), MergeConflict.Type.VALUE)));
        MergeDocumentResult documentResult = new MergeDocumentResult(null, null, null);

        documentResult.putMergeResult(DocumentPart.XOBJECTS, partResult);

        assertEquals(List.of(conflict), documentResult.getMergeConflicts());
    }

    @Test
    void locateConfiguration()
    {
        MergeConfiguration configuration = new MergeConfiguration();
        configuration.setProvidedVersionsModifiables(false);
        configuration.setConflictFallbackVersion(ConflictFallbackVersion.NEXT);
        configuration.setConcernedDocument(new DocumentReference("wiki", "Space", "Page"));
        configuration.setUserReference(new DocumentReference("wiki", "XWiki", "User"));

        MergeConfiguration located = configuration.at(CONTENT);

        assertNull(configuration.getLocation());
        assertEquals(CONTENT, located.getLocation());
        assertFalse(located.isProvidedVersionsModifiables());
        assertEquals(ConflictFallbackVersion.NEXT, located.getConflictFallbackVersion());
        assertEquals(configuration.getConcernedDocument(), located.getConcernedDocument());
        assertEquals(configuration.getUserReference(), located.getUserReference());
    }
}
