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

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.security.authentication.AuthenticationConfiguration;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.apache.commons.lang3.exception.ExceptionUtils.getRootCauseMessage;

/**
 * Issues and verifies the signed tokens that name the script author of a collaboration room. The clients keep the
 * tokens along with the content they hold and send them back to the server, so that the server can tell who
 * contributed that content even after it lost track of it (for example, the room was closed and re-created, or the
 * server was restarted). A token is made of a JSON payload and its HMAC-SHA256 signature, both encoded with base64url
 * and joined by a dot. The payload has the following fields:
 * <ul>
 * <li>{@code v}: the format version</li>
 * <li>{@code r}: the absolute reference of the document edited in the collaboration room</li>
 * <li>{@code l}: the locale of the edited document</li>
 * <li>{@code u}: the script author</li>
 * <li>{@code s}: the script level of the script author when the token was issued (0 for no script, 1 for script and 2
 * for programming)</li>
 * <li>{@code t}: when the token was issued, in milliseconds since the epoch</li>
 * </ul>
 * The tokens are signed with the authentication validation key, which is persisted (so the tokens remain valid after a
 * restart) and must be the same on all the cluster nodes. They don't expire: a token can only lower the rights the
 * content is saved or rendered with.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
@Component(roles = ScriptAuthorTokens.class)
@Singleton
public class ScriptAuthorTokens
{
    private static final int FORMAT_VERSION = 1;

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /**
     * Prefix of the signed message, so that the signature of a token can't be used for anything else signed with the
     * same key.
     */
    private static final String MESSAGE_PREFIX = "yjs-script-author:";

    private static final String SEPARATOR = ".";

    private static final String VERSION = "v";

    private static final String ROOM = "r";

    private static final String LOCALE = "l";

    private static final String USER = "u";

    private static final String SCRIPT_LEVEL = "s";

    private static final String TIMESTAMP = "t";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Inject
    private Logger logger;

    @Inject
    private AuthenticationConfiguration authenticationConfiguration;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @Inject
    private UserReferenceSerializer<String> userReferenceSerializer;

    @Inject
    private UserReferenceResolver<String> userReferenceResolver;

    /**
     * Issues a token naming the given script author of the specified collaboration room.
     *
     * @param roomReference the collaboration room (the edited document, with its locale)
     * @param scriptAuthorChange the script author of the room, with its script level
     * @return the signed token
     */
    public String issue(DocumentReference roomReference, ScriptAuthorChange scriptAuthorChange)
    {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(VERSION, FORMAT_VERSION);
        payload.put(ROOM, this.entityReferenceSerializer.serialize(roomReference));
        Locale locale = roomReference.getLocale();
        payload.put(LOCALE, locale == null ? "" : locale.toString());
        payload.put(USER, this.userReferenceSerializer.serialize(scriptAuthorChange.getAuthor()));
        payload.put(SCRIPT_LEVEL, scriptAuthorChange.getScriptLevel().ordinal());
        payload.put(TIMESTAMP, scriptAuthorChange.getTimestamp());

        try {
            String encodedPayload = encode(OBJECT_MAPPER.writeValueAsBytes(payload));
            return encodedPayload + SEPARATOR + encode(sign(encodedPayload));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to issue the script author token.", e);
        }
    }

    /**
     * Verifies the given token.
     *
     * @param token the token to verify
     * @return the room and the script author named by the token, or an empty optional if the token is not valid (it
     *         wasn't issued by {@link #issue(DocumentReference, ScriptAuthorChange)} with the same key, it was modified,
     *         or it's malformed)
     */
    public Optional<ScriptAuthorToken> verify(String token)
    {
        try {
            String[] parts = StringUtils.split(token, SEPARATOR);
            if (parts == null || parts.length != 2 || !token.equals(parts[0] + SEPARATOR + parts[1])) {
                this.logger.debug("Malformed script author token [{}].", token);
                return Optional.empty();
            }
            if (!MessageDigest.isEqual(sign(parts[0]), decode(parts[1]))) {
                this.logger.debug("Invalid signature for script author token [{}].", token);
                return Optional.empty();
            }
            return readPayload(OBJECT_MAPPER.readTree(decode(parts[0])));
        } catch (Exception e) {
            this.logger.debug("Failed to verify the script author token [{}]. Root cause: [{}]", token,
                getRootCauseMessage(e));
            return Optional.empty();
        }
    }

    private Optional<ScriptAuthorToken> readPayload(JsonNode payload)
    {
        if (!hasExpectedFields(payload)) {
            return Optional.empty();
        }

        String room = payload.get(ROOM).asText();
        String user = payload.get(USER).asText();
        int scriptLevel = payload.get(SCRIPT_LEVEL).asInt();
        // An empty user name would be resolved as the current user.
        if (StringUtils.isAnyEmpty(room, user) || scriptLevel < 0 || scriptLevel >= ScriptLevel.values().length) {
            return Optional.empty();
        }

        DocumentReference roomReference = new DocumentReference(this.documentReferenceResolver.resolve(room),
            LocaleUtils.toLocale(payload.get(LOCALE).asText()));
        UserReference author = this.userReferenceResolver.resolve(user);
        ScriptAuthorChange scriptAuthorChange =
            new ScriptAuthorChange(author, ScriptLevel.values()[scriptLevel], payload.get(TIMESTAMP).asLong());
        return Optional.of(new ScriptAuthorToken(roomReference, scriptAuthorChange));
    }

    private boolean hasExpectedFields(JsonNode payload)
    {
        if (payload == null || payload.path(VERSION).asInt() != FORMAT_VERSION) {
            return false;
        }
        return Stream.of(ROOM, LOCALE, USER).allMatch(field -> payload.path(field).isTextual())
            && payload.path(SCRIPT_LEVEL).isInt() && payload.path(TIMESTAMP).canConvertToLong();
    }

    private byte[] sign(String encodedPayload) throws GeneralSecurityException
    {
        String key = this.authenticationConfiguration.getValidationKey();
        if (StringUtils.isBlank(key)) {
            throw new IllegalStateException("No authentication validation key configured.");
        }
        Mac hmac = Mac.getInstance(HMAC_ALGORITHM);
        hmac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
        return hmac.doFinal((MESSAGE_PREFIX + encodedPayload).getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(byte[] bytes)
    {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] decode(String value)
    {
        return Base64.getUrlDecoder().decode(value);
    }
}
