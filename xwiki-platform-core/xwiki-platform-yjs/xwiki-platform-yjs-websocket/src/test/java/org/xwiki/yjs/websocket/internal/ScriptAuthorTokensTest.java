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
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.security.authentication.AuthenticationConfiguration;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;
import org.xwiki.user.UserReferenceSerializer;
import org.xwiki.yjs.websocket.internal.ScriptAuthorChange.ScriptLevel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScriptAuthorTokens}.
 *
 * @version $Id$
 */
@ComponentTest
class ScriptAuthorTokensTest
{
    @InjectMockComponents
    private ScriptAuthorTokens tokens;

    @MockComponent
    private AuthenticationConfiguration authenticationConfiguration;

    @MockComponent
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @MockComponent
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @MockComponent
    private UserReferenceSerializer<String> userReferenceSerializer;

    @MockComponent
    private UserReferenceResolver<String> userReferenceResolver;

    private final DocumentReference documentReference = new DocumentReference("wiki", "Some", "Page");

    private final DocumentReference roomReference = new DocumentReference(this.documentReference, Locale.FRENCH);

    private final UserReference alice = mock(UserReference.class, "alice");

    private final ScriptAuthorChange aliceChange = new ScriptAuthorChange(this.alice, ScriptLevel.SCRIPT, 1234L);

    @BeforeEach
    void beforeEach()
    {
        when(this.authenticationConfiguration.getValidationKey()).thenReturn("secret");
        when(this.entityReferenceSerializer.serialize(this.roomReference)).thenReturn("wiki:Some.Page");
        when(this.documentReferenceResolver.resolve("wiki:Some.Page")).thenReturn(this.documentReference);
        when(this.userReferenceSerializer.serialize(this.alice)).thenReturn("wiki:XWiki.Alice");
        when(this.userReferenceResolver.resolve("wiki:XWiki.Alice")).thenReturn(this.alice);
    }

    @Test
    void issueAndVerify()
    {
        String token = this.tokens.issue(this.roomReference, this.aliceChange);

        ScriptAuthorToken verifiedToken = this.tokens.verify(token).orElseThrow();
        assertEquals(this.roomReference, verifiedToken.getRoomReference());
        assertEquals(this.aliceChange, verifiedToken.getScriptAuthorChange());
    }

    @Test
    void issueAndVerifyForRootLocale()
    {
        DocumentReference rootRoomReference = new DocumentReference(this.documentReference, Locale.ROOT);
        when(this.entityReferenceSerializer.serialize(rootRoomReference)).thenReturn("wiki:Some.Page");

        String token = this.tokens.issue(rootRoomReference, this.aliceChange);

        assertEquals(rootRoomReference, this.tokens.verify(token).orElseThrow().getRoomReference());
    }

    @Test
    void verifyTamperedToken()
    {
        String token = this.tokens.issue(this.roomReference, this.aliceChange);
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);

        // Raise the script level without updating the signature.
        String tamperedPayload = payload.replace("\"s\":1", "\"s\":2");
        assertTrue(tamperedPayload.contains("\"s\":2"));
        assertTrue(this.tokens.verify(encode(tamperedPayload) + '.' + parts[1]).isEmpty());

        // Modify the signature.
        assertTrue(this.tokens.verify(parts[0] + '.' + encode("signature")).isEmpty());
        assertTrue(this.tokens.verify(parts[0] + '.').isEmpty());
        assertTrue(this.tokens.verify(parts[0]).isEmpty());
        assertTrue(this.tokens.verify(token + '.' + parts[1]).isEmpty());
    }

    @Test
    void verifyTokenSignedWithDifferentKey()
    {
        String token = this.tokens.issue(this.roomReference, this.aliceChange);

        when(this.authenticationConfiguration.getValidationKey()).thenReturn("other secret");

        assertTrue(this.tokens.verify(token).isEmpty());
    }

    @Test
    void verifyMalformedTokens()
    {
        assertTrue(this.tokens.verify(null).isEmpty());
        assertTrue(this.tokens.verify("").isEmpty());
        assertTrue(this.tokens.verify("xwiki%3ASome.Page/fr").isEmpty());
        assertTrue(this.tokens.verify("not base64!.not base64!").isEmpty());
    }

    @Test
    void verifyInvalidPayloads()
    {
        // Valid signature but unexpected payload.
        assertTrue(verifySigned("not JSON").isEmpty());
        assertTrue(verifySigned("{\"v\":2,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"wiki:XWiki.Alice\",\"s\":1,"
            + "\"t\":1234}").isEmpty());
        // An empty user would be resolved as the current user.
        assertTrue(verifySigned("{\"v\":1,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"\",\"s\":1,\"t\":1234}")
            .isEmpty());
        assertTrue(verifySigned("{\"v\":1,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"wiki:XWiki.Alice\",\"s\":3,"
            + "\"t\":1234}").isEmpty());
        assertTrue(verifySigned("{\"v\":1,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"wiki:XWiki.Alice\",\"s\":-1,"
            + "\"t\":1234}").isEmpty());
        assertTrue(verifySigned("{\"v\":1,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"wiki:XWiki.Alice\",\"s\":1}")
            .isEmpty());

        ScriptAuthorToken token = verifySigned(
            "{\"v\":1,\"r\":\"wiki:Some.Page\",\"l\":\"fr\",\"u\":\"wiki:XWiki.Alice\",\"s\":0,\"t\":1234}")
                .orElseThrow();
        assertEquals(new ScriptAuthorChange(this.alice, ScriptLevel.NO_SCRIPT, 1234L), token.getScriptAuthorChange());
    }

    private Optional<ScriptAuthorToken> verifySigned(String payload)
    {
        // Sign the given payload with the same key, by replacing the payload of a token we issue.
        String encodedPayload = encode(payload);
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec("secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signature =
                hmac.doFinal(("yjs-script-author:" + encodedPayload).getBytes(StandardCharsets.UTF_8));
            return this.tokens
                .verify(encodedPayload + '.' + Base64.getUrlEncoder().withoutPadding().encodeToString(signature));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(String value)
    {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
