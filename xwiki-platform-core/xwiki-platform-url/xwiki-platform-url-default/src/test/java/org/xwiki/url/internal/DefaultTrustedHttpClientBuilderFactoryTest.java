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
package org.xwiki.url.internal;

import java.io.IOException;
import java.net.URL;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.url.URLSecurityManager;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultTrustedHttpClientBuilderFactory}.
 * <p>
 * The same WireMock server is reached as {@code localhost}, the only trusted domain, and as {@code 127.0.0.1}, an
 * untrusted one.
 *
 * @version $Id$
 */
@ComponentTest
@WireMockTest
class DefaultTrustedHttpClientBuilderFactoryTest
{
    private static final String TRUSTED_HOST = "localhost";

    private static final String UNTRUSTED_HOST = "127.0.0.1";

    private static final String TARGET_PATH = "/target";

    private static final String REDIRECT_PATH = "/redirect";

    @MockComponent
    private URLSecurityManager urlSecurityManager;

    @InjectMockComponents
    private DefaultTrustedHttpClientBuilderFactory factory;

    private int port;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMockRuntimeInfo)
    {
        this.port = wireMockRuntimeInfo.getHttpPort();
        when(this.urlSecurityManager.isDomainTrusted(any()))
            .then(invocation -> TRUSTED_HOST.equals(invocation.<URL>getArgument(0).getHost()));
        stubFor(get(urlEqualTo(TARGET_PATH)).willReturn(ok("content")));
    }

    @Test
    void requestToTrustedDomain() throws IOException
    {
        assertEquals(200, fetch(url(TRUSTED_HOST, TARGET_PATH)));
    }

    @Test
    void requestToUntrustedDomain()
    {
        String url = url(UNTRUSTED_HOST, TARGET_PATH);

        IOException exception = assertThrows(IOException.class, () -> fetch(url));

        assertEquals(String.format("The request to [%s] was not sent because its target [http://%s:%d] is not trusted.",
            url, UNTRUSTED_HOST, this.port), exception.getCause().getMessage());
        verify(0, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    @Test
    void redirectToTrustedDomainIsFollowed() throws IOException
    {
        redirectTo(url(TRUSTED_HOST, TARGET_PATH));

        assertEquals(200, fetch(url(TRUSTED_HOST, REDIRECT_PATH)));
        verify(1, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    @Test
    void redirectToUntrustedDomainIsNotFollowed()
    {
        redirectTo(url(UNTRUSTED_HOST, TARGET_PATH));

        IOException exception = assertThrows(IOException.class, () -> fetch(url(TRUSTED_HOST, REDIRECT_PATH)));

        assertEquals(String.format("The request to [%s] was not sent because its target [http://%s:%d] is not trusted.",
            url(UNTRUSTED_HOST, TARGET_PATH), UNTRUSTED_HOST, this.port), exception.getCause().getMessage());
        verify(1, getRequestedFor(urlEqualTo(REDIRECT_PATH)));
        verify(0, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    private void redirectTo(String location)
    {
        stubFor(get(urlEqualTo(REDIRECT_PATH)).willReturn(aResponse().withStatus(302).withHeader("Location", location)));
    }

    private String url(String host, String path)
    {
        return String.format("http://%s:%d%s", host, this.port, path);
    }

    private int fetch(String url) throws IOException
    {
        try (CloseableHttpClient client = this.factory.create().build()) {
            return client.execute(new HttpGet(url), response -> response.getCode());
        }
    }
}
