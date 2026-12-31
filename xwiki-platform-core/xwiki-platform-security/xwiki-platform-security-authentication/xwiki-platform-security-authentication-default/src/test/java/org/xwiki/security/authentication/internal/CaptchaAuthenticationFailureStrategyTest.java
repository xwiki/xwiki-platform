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
package org.xwiki.security.authentication.internal;

import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.captcha.Captcha;
import org.xwiki.captcha.CaptchaConfiguration;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.container.servlet.HttpServletRequestStub;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link CaptchaAuthenticationFailureStrategy}.
 *
 * @version $Id$
 */
@ComponentTest
class CaptchaAuthenticationFailureStrategyTest
{
    private static final String CAPTCHA_NAME = "test";

    /**
     * A request keeping its attributes, contrary to {@link HttpServletRequestStub}.
     */
    private static final class RequestWithAttributes extends HttpServletRequestWrapper
    {
        private final Map<String, Object> attributes = new HashMap<>();

        RequestWithAttributes(HttpServletRequest request)
        {
            super(request);
        }

        @Override
        public Object getAttribute(String name)
        {
            return this.attributes.get(name);
        }

        @Override
        public void setAttribute(String name, Object value)
        {
            this.attributes.put(name, value);
        }
    }

    @InjectMockComponents
    private CaptchaAuthenticationFailureStrategy strategy;

    @MockComponent
    private CaptchaConfiguration captchaConfiguration;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    private Captcha captcha;

    @BeforeComponent
    void registerComponents() throws Exception
    {
        this.componentManager.registerComponent(ComponentManager.class, "context",
            this.componentManager);
        this.captcha = this.componentManager.registerMockComponent(Captcha.class, CAPTCHA_NAME);
    }

    @BeforeEach
    void configure()
    {
        when(this.captchaConfiguration.getDefaultName()).thenReturn(CAPTCHA_NAME);
    }

    @Test
    void validateFormSeveralTimesInTheSameRequest() throws Exception
    {
        // A CAPTCHA is consumed by its validation.
        when(this.captcha.isValid(anyMap())).thenReturn(true, false);
        HttpServletRequest request = createRequest();

        assertTrue(this.strategy.validateForm("headerUser", request));
        assertTrue(this.strategy.validateForm("formUser", request));

        // The result is not kept for the next request.
        assertFalse(this.strategy.validateForm("formUser", createRequest()));
    }

    @Test
    void validateFormWithWrongAnswer() throws Exception
    {
        when(this.captcha.isValid(anyMap())).thenReturn(false, true);
        HttpServletRequest request = createRequest();

        assertFalse(this.strategy.validateForm("headerUser", request));
        assertFalse(this.strategy.validateForm("formUser", request));

        assertTrue(this.strategy.validateForm("formUser", createRequest()));
    }

    private HttpServletRequest createRequest()
    {
        return new RequestWithAttributes(new HttpServletRequestStub.Builder()
            .setRequestParameters(Map.of("captchaAnswer", new String[] { "answer" })).build());
    }
}
