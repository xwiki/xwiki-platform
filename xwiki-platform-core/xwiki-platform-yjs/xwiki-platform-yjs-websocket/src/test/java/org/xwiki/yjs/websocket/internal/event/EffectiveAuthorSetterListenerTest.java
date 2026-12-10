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
package org.xwiki.yjs.websocket.internal.event;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.container.Container;
import org.xwiki.container.Request;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.GuestUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.yjs.websocket.internal.RoomScriptAuthorTracker;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;
import org.xwiki.yjs.websocket.internal.ScriptAuthorToken;
import org.xwiki.yjs.websocket.internal.ScriptAuthorTokens;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EffectiveAuthorSetterListener}.
 *
 * @version $Id$
 */
@ComponentTest
class EffectiveAuthorSetterListenerTest
{
    private static final String COLLABORATION = "collaboration";

    @InjectMockComponents
    private EffectiveAuthorSetterListener listener;

    @MockComponent
    private RoomScriptAuthorTracker scriptAuthorTracker;

    @MockComponent
    private ScriptAuthorTokens scriptAuthorTokens;

    @MockComponent
    private Container container;

    @MockComponent
    private DocumentAccessBridge documentAccessBridge;

    @Mock
    private Request request;

    private final DocumentReference documentReference = new DocumentReference("test", "Some", "Page");

    private final DocumentReference frenchRoom = new DocumentReference(this.documentReference, Locale.FRENCH);

    private final DocumentReference englishRoom = new DocumentReference(this.documentReference, Locale.ENGLISH);

    private final UserReference alice = mock(UserReference.class, "alice");

    private final UserReference bob = mock(UserReference.class, "bob");

    private final UserReference carol = mock(UserReference.class, "carol");

    @BeforeEach
    void beforeEach()
    {
        when(this.container.getRequest()).thenReturn(this.request);
        when(this.documentAccessBridge.getCurrentDocumentReference()).thenReturn(this.documentReference);
        // By default, the current user has more script rights than anyone.
        when(this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(any(), any())).thenReturn(true);
    }

    @Test
    void noCollaboration()
    {
        this.listener.processLocalEvent(null, null, null);
        verify(this.request, never()).setAttribute(any(), any());
    }

    @Test
    void lowestAuthorAmongTokensAndRooms()
    {
        when(this.request.getParameterValues(COLLABORATION)).thenReturn(new String[] {"frenchToken", "englishToken"});
        mockToken("frenchToken", this.frenchRoom, new ScriptAuthorChange(this.alice, ScriptLevel.SCRIPT, 1L));
        when(this.scriptAuthorTracker.getRecordedScriptAuthor(this.frenchRoom))
            .thenReturn(Optional.of(new ScriptAuthorChange(this.bob, ScriptLevel.PROGRAMMING, 2L)));
        // Same script level as Alice, but more recent.
        mockToken("englishToken", this.englishRoom, new ScriptAuthorChange(this.carol, ScriptLevel.SCRIPT, 3L));

        this.listener.processLocalEvent(null, null, null);

        verify(this.request).setAttribute(Request.ATTRIBUTE_EFFECTIVE_AUTHOR, this.carol);
    }

    @Test
    void roomScriptAuthorLowerThanToken()
    {
        // The client holds a token issued before a co-editor with less script rights changed the content (it didn't
        // receive the new token yet).
        when(this.request.getParameterValues(COLLABORATION)).thenReturn(new String[] {"frenchToken"});
        mockToken("frenchToken", this.frenchRoom, new ScriptAuthorChange(this.alice, ScriptLevel.PROGRAMMING, 1L));
        when(this.scriptAuthorTracker.getRecordedScriptAuthor(this.frenchRoom))
            .thenReturn(Optional.of(new ScriptAuthorChange(this.bob, ScriptLevel.SCRIPT, 2L)));

        this.listener.processLocalEvent(null, null, null);

        verify(this.request).setAttribute(Request.ATTRIBUTE_EFFECTIVE_AUTHOR, this.bob);
    }

    @Test
    void currentUserHasLessOrSameScriptRights()
    {
        when(this.request.getParameterValues(COLLABORATION)).thenReturn(new String[] {"frenchToken"});
        ScriptAuthorChange aliceChange = new ScriptAuthorChange(this.alice, ScriptLevel.SCRIPT, 1L);
        mockToken("frenchToken", this.frenchRoom, aliceChange);
        when(this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(this.frenchRoom, aliceChange))
            .thenReturn(false);

        this.listener.processLocalEvent(null, null, null);

        verify(this.request, never()).setAttribute(any(), any());
    }

    @Test
    void invalidTokenCountsAsGuest()
    {
        when(this.request.getParameterValues(COLLABORATION)).thenReturn(new String[] {"frenchToken", "forged"});
        mockToken("frenchToken", this.frenchRoom, new ScriptAuthorChange(this.alice, ScriptLevel.SCRIPT, 1L));
        when(this.scriptAuthorTokens.verify("forged")).thenReturn(Optional.empty());

        this.listener.processLocalEvent(null, null, null);

        verify(this.scriptAuthorTracker).hasLessScriptRightsThanCurrentUser(eq(this.documentReference), any());
        verify(this.request).setAttribute(Request.ATTRIBUTE_EFFECTIVE_AUTHOR, GuestUserReference.INSTANCE);
    }

    private void mockToken(String token, DocumentReference roomReference, ScriptAuthorChange scriptAuthorChange)
    {
        when(this.scriptAuthorTokens.verify(token))
            .thenReturn(Optional.of(new ScriptAuthorToken(roomReference, scriptAuthorChange)));
    }
}
