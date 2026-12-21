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
package org.xwiki.yjs.websocket.internal;

import jakarta.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.security.authorization.DocumentAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RoomScriptAuthorTracker}.
 *
 * @version $Id$
 */
@ComponentTest
class RoomScriptAuthorTrackerTest
{
    @InjectMockComponents
    private RoomScriptAuthorTracker scriptAuthorTracker;

    @MockComponent
    private DocumentAuthorizationManager authorizationManager;

    @MockComponent
    @Named("document")
    private UserReferenceSerializer<DocumentReference> documentUserReferenceSerializer;

    @MockComponent
    private UserReferenceResolver<CurrentUserReference> currentUserResolver;

    DocumentReference roomReference = new DocumentReference("test", "Some", "Page");

    UserReference noScriptUser = mock(UserReference.class, "noScriptUser");

    UserReference scriptUser = mock(UserReference.class, "scriptUser");

    UserReference superUser = mock(UserReference.class, "superUser");

    @BeforeEach
    void beforeEach()
    {
        DocumentReference noScriptUserDocRef = new DocumentReference("test", "XWiki", "noScriptUser");
        when(this.documentUserReferenceSerializer.serialize(noScriptUser)).thenReturn(noScriptUserDocRef);

        DocumentReference scriptUserDocRef = new DocumentReference("test", "XWiki", "scriptUser");
        when(this.documentUserReferenceSerializer.serialize(scriptUser)).thenReturn(scriptUserDocRef);
        when(this.authorizationManager.hasAccess(Right.SCRIPT, EntityType.DOCUMENT, scriptUserDocRef, roomReference))
            .thenReturn(true);

        DocumentReference superUserDocRef = new DocumentReference("test", "XWiki", "superUser");
        when(this.documentUserReferenceSerializer.serialize(superUser)).thenReturn(superUserDocRef);
        when(this.authorizationManager.hasAccess(Right.PROGRAM, null, superUserDocRef, roomReference)).thenReturn(true);

    }

    @Test
    void maybeSetScriptAuthor()
    {
        assertTrue(this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).isEmpty());

        // The first author of the room.
        ScriptAuthorChange superUserChange =
            this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, this.superUser).orElseThrow();
        assertEquals(this.superUser, superUserChange.getAuthor());
        assertEquals(ScriptLevel.PROGRAMMING, superUserChange.getScriptLevel());
        assertEquals(superUserChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());

        // Same author, same script level: nothing changes.
        assertTrue(this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, this.superUser).isEmpty());

        // Lower the script level for the room.
        ScriptAuthorChange scriptUserChange =
            this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, this.scriptUser).orElseThrow();
        assertEquals(this.scriptUser, scriptUserChange.getAuthor());
        assertEquals(ScriptLevel.SCRIPT, scriptUserChange.getScriptLevel());

        // The script level cannot increase.
        assertTrue(this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, this.superUser).isEmpty());
        assertEquals(scriptUserChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());

        // Another author with the same script level becomes the script author, but the script level doesn't drop so
        // the clients don't need a new token.
        UserReference otherScriptUser = mock(UserReference.class, "otherScriptUser");
        DocumentReference otherScriptUserDocRef = new DocumentReference("test", "XWiki", "otherScriptUser");
        when(this.documentUserReferenceSerializer.serialize(otherScriptUser)).thenReturn(otherScriptUserDocRef);
        when(this.authorizationManager.hasAccess(Right.SCRIPT, EntityType.DOCUMENT, otherScriptUserDocRef,
            roomReference)).thenReturn(true);
        assertTrue(this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, otherScriptUser).isEmpty());
        assertEquals(otherScriptUser,
            this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow().getAuthor());

        // The room is recreated.
        this.scriptAuthorTracker.setScriptAuthor(roomReference, null);
        assertTrue(this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).isEmpty());
    }

    @Test
    void maybeLower()
    {
        ScriptAuthorChange scriptUserChange = new ScriptAuthorChange(this.scriptUser, ScriptLevel.SCRIPT, 1L);
        assertEquals(scriptUserChange,
            this.scriptAuthorTracker.maybeLower(roomReference, scriptUserChange).orElseThrow());
        assertEquals(scriptUserChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());

        // Tokens can't raise the script level, nor replace an author with the same script level.
        assertTrue(this.scriptAuthorTracker
            .maybeLower(roomReference, new ScriptAuthorChange(this.superUser, ScriptLevel.PROGRAMMING, 2L)).isEmpty());
        assertTrue(this.scriptAuthorTracker
            .maybeLower(roomReference, new ScriptAuthorChange(this.superUser, ScriptLevel.SCRIPT, 3L)).isEmpty());
        assertEquals(scriptUserChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());

        // Lower the script level.
        ScriptAuthorChange guestChange = ScriptAuthorChange.guest();
        assertEquals(guestChange, this.scriptAuthorTracker.maybeLower(roomReference, guestChange).orElseThrow());
        assertEquals(guestChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());

        // A user changing the content doesn't raise the script level either.
        assertTrue(this.scriptAuthorTracker.maybeSetScriptAuthor(roomReference, this.scriptUser).isEmpty());
        assertEquals(guestChange, this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).orElseThrow());
    }

    @Test
    void hasLessScriptRightsThanCurrentUser()
    {
        ScriptAuthorChange scriptUserChange = new ScriptAuthorChange(this.scriptUser, ScriptLevel.SCRIPT);

        when(this.currentUserResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(this.superUser);
        assertTrue(this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(roomReference, scriptUserChange));

        when(this.currentUserResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(this.scriptUser);
        assertFalse(this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(roomReference, scriptUserChange));

        when(this.currentUserResolver.resolve(CurrentUserReference.INSTANCE)).thenReturn(this.noScriptUser);
        assertFalse(this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(roomReference, scriptUserChange));
    }
}
