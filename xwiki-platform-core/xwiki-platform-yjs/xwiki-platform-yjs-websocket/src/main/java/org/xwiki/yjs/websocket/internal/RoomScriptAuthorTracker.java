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

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.security.authorization.DocumentAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;

/**
 * Keeps track of the script author associated with each Yjs collaboration room. This is important because the users
 * that join a collaboration room can have different script righs and the content synchronized through a Yjs room can
 * contain scripts that must be evaluated server-side with the rights of the room script author (i.e. with the least
 * script rights among the users that have made changes).
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
@Component(roles = RoomScriptAuthorTracker.class)
@Singleton
public class RoomScriptAuthorTracker
{
    @Inject
    private Logger logger;

    @Inject
    private DocumentAuthorizationManager authorizationManager;

    @Inject
    @Named("document")
    private UserReferenceSerializer<DocumentReference> documentUserReferenceSerializer;

    @Inject
    private UserReferenceResolver<CurrentUserReference> currentUserResolver;

    private final Map<DocumentReference, ScriptAuthorChange> scriptAuthors = new ConcurrentHashMap<>();

    /**
     * @param roomReference the reference of a collaboration room
     * @return the script author recorded for the specified collaboration room, whatever the rights of the current user
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public Optional<ScriptAuthorChange> getRecordedScriptAuthor(DocumentReference roomReference)
    {
        return Optional.ofNullable(this.scriptAuthors.get(roomReference));
    }

    /**
     * @param documentReference the document whose content was contributed by the given script author
     * @param scriptAuthorChange a script author, with its script level
     * @return {@code true} if the given script author has strictly less script rights than the current user on the
     *         specified document, {@code false} otherwise
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public boolean hasLessScriptRightsThanCurrentUser(DocumentReference documentReference,
        ScriptAuthorChange scriptAuthorChange)
    {
        UserReference currentUserReference = this.currentUserResolver.resolve(CurrentUserReference.INSTANCE);
        ScriptLevel currentUserScriptLevel = getUserScriptLevel(currentUserReference, documentReference);
        return currentUserScriptLevel.compareTo(scriptAuthorChange.getScriptLevel()) > 0;
    }

    /**
     * Updates the script author associated with the specified collaboration room.
     * 
     * @param roomReference the reference of the collaboration room for which to update the script author
     * @param scriptAuthorChange the new script author and script level for the collaboration room, {@code null} to
     *            forget the script author of the room
     */
    public void setScriptAuthor(DocumentReference roomReference, ScriptAuthorChange scriptAuthorChange)
    {
        if (scriptAuthorChange != null) {
            this.scriptAuthors.put(roomReference, scriptAuthorChange);
            this.logger.debug("Updated the script author associated with the collaboration room [{}] to [{}].",
                roomReference, scriptAuthorChange);
        } else {
            this.scriptAuthors.remove(roomReference);
            this.logger.debug("Removed the script author associated with the collaboration room [{}].", roomReference);
        }
    }

    /**
     * Updates the script author associated with the specified collaboration room if the specified author has less or
     * equal script rights.
     * 
     * @param roomReference the reference of the collaboration room for which to update the script author
     * @param author the user that made a change in the collaboration room and that can be the new script author if it
     *            has less or equal script rights than the current script author
     * @return the new script author of the room, if the room didn't have one or if its script level dropped; an empty
     *         optional if the script level of the room didn't change (in which case the clients don't need a new
     *         token)
     */
    public Optional<ScriptAuthorChange> maybeSetScriptAuthor(DocumentReference roomReference, UserReference author)
    {
        ScriptLevel authorScriptLevel = getUserScriptLevel(author, roomReference);
        AtomicReference<ScriptAuthorChange> lowered = new AtomicReference<>();
        this.scriptAuthors.compute(roomReference, (key, scriptAuthorChange) -> {
            if (scriptAuthorChange == null || authorScriptLevel.compareTo(scriptAuthorChange.getScriptLevel()) < 0) {
                // The user making the change has a lower script level than the room script level. We need to update
                // the room script level in order to prevent privilege escalation.
                ScriptAuthorChange newScriptAuthorChange = new ScriptAuthorChange(author, authorScriptLevel);
                lowered.set(newScriptAuthorChange);
                return newScriptAuthorChange;
            } else if (authorScriptLevel == scriptAuthorChange.getScriptLevel()
                && !author.equals(scriptAuthorChange.getAuthor())) {
                // Same script level: the most recent author is responsible for the content.
                return new ScriptAuthorChange(author, authorScriptLevel);
            }
            return scriptAuthorChange;
        });
        logLowered(roomReference, lowered.get());
        return Optional.ofNullable(lowered.get());
    }

    /**
     * Lowers the script level of the specified collaboration room to the script level of the given script author, if
     * the room has no script author or a script author with more script rights. Used to apply the verified script
     * author tokens sent by the clients or by the other cluster nodes.
     *
     * @param roomReference the reference of the collaboration room for which to update the script author
     * @param scriptAuthorChange a script author that contributed to the content of the room, with its script level
     * @return the new script author of the room, if it changed; an empty optional otherwise
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public Optional<ScriptAuthorChange> maybeLower(DocumentReference roomReference,
        ScriptAuthorChange scriptAuthorChange)
    {
        AtomicReference<ScriptAuthorChange> lowered = new AtomicReference<>();
        this.scriptAuthors.compute(roomReference, (key, currentScriptAuthorChange) -> {
            if (currentScriptAuthorChange == null || scriptAuthorChange.getScriptLevel()
                .compareTo(currentScriptAuthorChange.getScriptLevel()) < 0) {
                lowered.set(scriptAuthorChange);
                return scriptAuthorChange;
            }
            return currentScriptAuthorChange;
        });
        logLowered(roomReference, lowered.get());
        return Optional.ofNullable(lowered.get());
    }

    private void logLowered(DocumentReference roomReference, ScriptAuthorChange scriptAuthorChange)
    {
        if (scriptAuthorChange != null) {
            this.logger.debug("Lowered the script author associated with the collaboration room [{}] to [{}].",
                roomReference, scriptAuthorChange);
        }
    }

    private ScriptLevel getUserScriptLevel(UserReference userReference, DocumentReference documentReference)
    {
        DocumentReference documentUserReference = this.documentUserReferenceSerializer.serialize(userReference);
        if (this.authorizationManager.hasAccess(Right.PROGRAM, null, documentUserReference, documentReference)) {
            return ScriptLevel.PROGRAMMING;
        } else if (this.authorizationManager.hasAccess(Right.SCRIPT, EntityType.DOCUMENT, documentUserReference,
            documentReference)) {
            return ScriptLevel.SCRIPT;
        } else {
            return ScriptLevel.NO_SCRIPT;
        }
    }
}
