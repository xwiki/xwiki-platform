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
package com.xpn.xwiki.user.impl.xwiki;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.inject.Provider;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.securityfilter.authenticator.persistent.PersistentLoginManagerInterface;
import org.securityfilter.filter.SecurityRequestWrapper;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.security.authentication.AuthenticationFailureManager;
import org.xwiki.security.authentication.UserAuthenticatedEventNotifier;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;
import com.xpn.xwiki.user.api.XWikiRightService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests how {@link MyFormAuthenticator} and {@link MyBasicAuthenticator} apply the protection against repeated
 * authentication failures.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
class AuthenticatorFailureProtectionTest
{
    private static final String USERNAME = XWikiRightService.SUPERADMIN_USER;

    private static final String RIGHT_PASSWORD = "pass";

    private static final String WRONG_PASSWORD = "wrong";

    private static final String MESSAGE = "message";

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    private AuthenticationFailureManager failureManager;

    private UserAuthenticatedEventNotifier authenticatedNotifier;

    private XWikiAuthServiceImpl authService;

    private XWikiContext context;

    private HttpServletResponse response;

    private SecurityRequestWrapper request;

    @BeforeEach
    void setUp() throws Exception
    {
        MockitoComponentManager componentManager = this.oldcore.getMocker();
        componentManager.registerMockComponent(
            new DefaultParameterizedType(null, Provider.class, PersistentLoginManagerInterface.class));
        this.authenticatedNotifier = componentManager.registerMockComponent(UserAuthenticatedEventNotifier.class);
        this.failureManager = componentManager.registerMockComponent(AuthenticationFailureManager.class);

        this.context = this.oldcore.getXWikiContext();
        this.oldcore.getMockXWikiCfg().setProperty("xwiki.superadminpassword", RIGHT_PASSWORD);
        this.authService = spy(new XWikiAuthServiceImpl());
        doReturn(this.authService).when(this.oldcore.getSpyXWiki()).getAuthService();

        this.response = mock(HttpServletResponse.class);
    }

    private void prepareRequest(String password, boolean allowed)
    {
        prepareRequestWithHeader("Basic " + Base64.getEncoder()
            .encodeToString((USERNAME + ':' + password).getBytes(StandardCharsets.UTF_8)), allowed);
    }

    private void prepareRequestWithHeader(String authorization, boolean allowed)
    {
        HttpServletRequest httpRequest = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        when(httpRequest.getSession()).thenReturn(session);
        when(httpRequest.getHeader("Authorization")).thenReturn(authorization);
        this.request = new SecurityRequestWrapper(httpRequest, null, null, "FORM");
        when(this.failureManager.validateForm(USERNAME, this.request)).thenReturn(allowed);
    }

    private void formLogin(String password) throws Exception
    {
        assertTrue(new MyFormAuthenticator().processLogin(USERNAME, password, null, this.request, this.response,
            this.context));
    }

    @ParameterizedTest
    @ValueSource(strings = { RIGHT_PASSWORD, WRONG_PASSWORD })
    void formLoginWhenBlocked(String password) throws Exception
    {
        prepareRequest(password, false);

        formLogin(password);

        verifyNoInteractions(this.authenticatedNotifier);
        assertEquals("loginblocked", this.context.get(MESSAGE));
        verify(this.response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        verify(this.failureManager).recordAuthenticationFailure(USERNAME, this.request);
        // The response must not depend on the credentials, not even through the time spent checking them.
        verify(this.authService, never()).authenticate(any(), any(), eq(this.context));
    }

    @ParameterizedTest
    @ValueSource(strings = { RIGHT_PASSWORD, WRONG_PASSWORD })
    void basicLoginWhenBlocked(String password) throws Exception
    {
        prepareRequest(password, false);

        assertNull(MyBasicAuthenticator.checkLogin(this.request, this.response, this.context));

        verifyNoInteractions(this.authenticatedNotifier);
        assertEquals("loginblocked", this.context.get(MESSAGE));
        verify(this.failureManager).recordAuthenticationFailure(USERNAME, this.request);
        verify(this.authService, never()).authenticate(any(), any(), eq(this.context));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void formLoginWithoutUsernameWhenBlocked(String username) throws Exception
    {
        prepareRequest(RIGHT_PASSWORD, false);

        assertTrue(new MyFormAuthenticator().processLogin(username, RIGHT_PASSWORD, null, this.request, this.response,
            this.context));

        // The failure strategies expect a username.
        verify(this.failureManager, never()).validateForm(username, this.request);
        verifyNoInteractions(this.authenticatedNotifier);
        assertEquals(username == null ? null : "nousername", this.context.get(MESSAGE));
        verify(this.response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Test
    void basicLoginWithAnotherAuthenticationSchemeWhenBlocked() throws Exception
    {
        prepareRequestWithHeader("Bearer token", false);

        assertNull(MyBasicAuthenticator.checkLogin(this.request, this.response, this.context));

        verify(this.failureManager, never()).validateForm(null, this.request);
        verifyNoInteractions(this.authenticatedNotifier);
        assertNull(this.context.get(MESSAGE));
    }

    @Test
    void formLoginWithWrongPasswordWhenAllowed() throws Exception
    {
        prepareRequest(WRONG_PASSWORD, true);

        formLogin(WRONG_PASSWORD);

        verifyNoInteractions(this.authenticatedNotifier);
        assertEquals("invalidcredentials", this.context.get(MESSAGE));
        verify(this.failureManager).recordAuthenticationFailure(USERNAME, this.request);
    }

    @Test
    void basicLoginWithWrongPasswordWhenAllowed() throws Exception
    {
        prepareRequest(WRONG_PASSWORD, true);

        assertNull(MyBasicAuthenticator.checkLogin(this.request, this.response, this.context));

        assertEquals("invalidcredentials", this.context.get(MESSAGE));
        verify(this.failureManager).recordAuthenticationFailure(USERNAME, this.request);
    }

    @Test
    void formLoginWithRightPasswordWhenAllowed() throws Exception
    {
        prepareRequest(RIGHT_PASSWORD, true);

        formLogin(RIGHT_PASSWORD);

        verify(this.authenticatedNotifier).notify("xwiki:" + XWikiRightService.SUPERADMIN_USER_FULLNAME);
        assertNull(this.context.get(MESSAGE));
        verify(this.failureManager).resetAuthenticationFailureCounter(USERNAME);
    }

    @Test
    void basicLoginWithRightPasswordWhenAllowed() throws Exception
    {
        prepareRequest(RIGHT_PASSWORD, true);

        assertNotNull(MyBasicAuthenticator.checkLogin(this.request, this.response, this.context));

        verify(this.authenticatedNotifier).notify("xwiki:" + XWikiRightService.SUPERADMIN_USER_FULLNAME);
        assertNull(this.context.get(MESSAGE));
        verify(this.failureManager).resetAuthenticationFailureCounter(USERNAME);
    }
}
