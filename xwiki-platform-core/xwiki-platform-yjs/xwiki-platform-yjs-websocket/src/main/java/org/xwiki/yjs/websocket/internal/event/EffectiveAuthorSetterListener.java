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

import java.util.AbstractMap;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.bridge.event.ActionExecutingEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.container.Container;
import org.xwiki.container.Request;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.event.AbstractLocalEventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.user.UserReference;
import org.xwiki.yjs.websocket.internal.RoomScriptAuthorTracker;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange;
import org.xwiki.yjs.websocket.internal.ScriptAuthorToken;
import org.xwiki.yjs.websocket.internal.ScriptAuthorTokens;

/**
 * Sets the effective author of the current request to the effective author of the real-time collaboration sessions
 * specified by the request.
 * 
 * @version $Id$
 * @since 18.4.0RC1
 */
@Component
@Singleton
@Named(EffectiveAuthorSetterListener.HINT)
public class EffectiveAuthorSetterListener extends AbstractLocalEventListener
{
    /**
     * The hint of this listener component.
     */
    public static final String HINT = "org.xwiki.yjs.websocket.internal.event.EffectiveAuthorSetterListener";

    @Inject
    private Logger logger;

    @Inject
    private RoomScriptAuthorTracker scriptAuthorTracker;

    @Inject
    private ScriptAuthorTokens scriptAuthorTokens;

    @Inject
    private Container container;

    @Inject
    private DocumentAccessBridge documentAccessBridge;

    /**
     * Default constructor.
     */
    public EffectiveAuthorSetterListener()
    {
        super(HINT, new ActionExecutingEvent());
    }

    @Override
    public void processLocalEvent(Event event, Object source, Object data)
    {
        Request request = this.container.getRequest();
        getEffectiveAuthor(request).ifPresent(effectiveAuthor -> {
            this.logger.debug("Setting the effective author of the request to [{}].", effectiveAuthor);
            request.setAttribute(Request.ATTRIBUTE_EFFECTIVE_AUTHOR, effectiveAuthor);
        });
    }

    /**
     * If the request has content that was synchronized through Yjs rooms (in real-time collaboration sessions), then
     * the author of that content is not necessarily the current user. The request specifies, with the
     * {@code collaboration} parameter, the script author tokens that the client holds for the content it submits. Each
     * token names a user that contributed to that content, and the collaboration room where the content was edited.
     * For each room we also keep track of the last author with the least script rights. We consider the request
     * effective author to be the user with the least script rights among the users named by the tokens and the script
     * authors of their rooms, if they have strictly less script rights than the current user. A token that fails
     * verification counts as the guest user.
     * <p>
     * Known limitation: the script author recorded for a room is the one of its current collaboration session, which
     * is not necessarily the session that issued the token. For instance, a user with script rights who loses the
     * connection while editing alone, and who can't rejoin because another user without script rights has meanwhile
     * started a new collaboration session for the same document, saves their content without script rights, even if
     * they are its only author. This is on purpose: the recorded script author covers the case where the content held
     * by a client is ahead of its token. The user can save again once the new collaboration session has ended.
     * <p>
     * Note that the effective author is responsible for the entire content submitted by this request. The request can
     * update multiple document instances (e.g. the request might have object property values that are saved on the
     * default document translation, as well as document title and content which are saved on the document translation
     * matching the current locale).
     * 
     * @param request the request for which to determine the effective author
     * @return the user that is responsible in terms of access rights for the <strong>entire</strong> content submitted
     *         by this request and the effects it has on the server-side
     */
    private Optional<UserReference> getEffectiveAuthor(Request request)
    {
        String[] tokens = request.getParameterValues("collaboration");
        if (tokens == null) {
            return Optional.empty();
        }
        return Stream.of(tokens).flatMap(this::getScriptAuthors)
            .filter(entry -> this.scriptAuthorTracker.hasLessScriptRightsThanCurrentUser(entry.getKey(),
                entry.getValue()))
            .map(Map.Entry::getValue).min(Comparator.naturalOrder()).map(ScriptAuthorChange::getAuthor);
    }

    /**
     * @param token a script author token
     * @return the script author named by the given token and the script author recorded for its room, each with the
     *         document its script rights apply to
     */
    private Stream<Map.Entry<DocumentReference, ScriptAuthorChange>> getScriptAuthors(String token)
    {
        Optional<ScriptAuthorToken> verifiedToken = this.scriptAuthorTokens.verify(token);
        if (verifiedToken.isEmpty()) {
            this.logger.debug("Invalid script author token [{}]. Falling back to the guest user.", token);
            // The guest user has no script rights, wherever the content is saved.
            DocumentReference currentDocumentReference = this.documentAccessBridge.getCurrentDocumentReference();
            return Stream.of(
                new AbstractMap.SimpleImmutableEntry<>(currentDocumentReference, ScriptAuthorChange.guest()));
        }

        DocumentReference roomReference = verifiedToken.get().getRoomReference();
        this.logger.debug("Script author token from request: [{}].", verifiedToken.get());
        return Stream.concat(Stream.of(verifiedToken.get().getScriptAuthorChange()),
            this.scriptAuthorTracker.getRecordedScriptAuthor(roomReference).stream())
            .<Map.Entry<DocumentReference, ScriptAuthorChange>>map(
                scriptAuthor -> new AbstractMap.SimpleImmutableEntry<>(roomReference, scriptAuthor));
    }
}
