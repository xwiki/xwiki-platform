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
package org.xwiki.diff.xml.internal;

import java.io.IOException;
import java.net.URL;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.diff.xml.XMLDiffDataURIConverterConfiguration;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.url.URLSecurityManager;
import org.xwiki.url.internal.DefaultTrustedHttpClientBuilderFactory;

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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link HttpClientBuilderFactory}.
 * <p>
 * The same WireMock server is reached as {@code localhost}, the only trusted domain, and as {@code 127.0.0.1}, an
 * untrusted one.
 *
 * @version $Id$
 */
@ComponentTest
@WireMockTest
@ComponentList(DefaultTrustedHttpClientBuilderFactory.class)
class HttpClientBuilderFactoryTest
{
    private static final String TARGET_PATH = "/image.png";

    private static final String REDIRECT_PATH = "/redirect";

    @MockComponent
    private XMLDiffDataURIConverterConfiguration configuration;

    @MockComponent
    private URLSecurityManager urlSecurityManager;

    @InjectMockComponents
    private HttpClientBuilderFactory httpClientBuilderFactory;

    private int port;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wireMockRuntimeInfo)
    {
        this.port = wireMockRuntimeInfo.getHttpPort();
        when(this.configuration.getHTTPTimeout()).thenReturn(10);
        when(this.urlSecurityManager.isDomainTrusted(any()))
            .then(invocation -> "localhost".equals(invocation.<URL>getArgument(0).getHost()));
        stubFor(get(urlEqualTo(TARGET_PATH)).willReturn(ok()));
    }

    @Test
    void followsRedirectToTrustedDomain() throws IOException
    {
        redirectTo(String.format("http://localhost:%d%s", this.port, TARGET_PATH));

        assertEquals(200, fetchRedirect());
        verify(1, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    @Test
    void doesNotFollowRedirectToUntrustedDomain()
    {
        redirectTo(String.format("http://127.0.0.1:%d%s", this.port, TARGET_PATH));

        assertThrows(IOException.class, this::fetchRedirect);
        verify(0, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    /**
     * {@link ImageDownloader} copies the cookies of the current request when the image is on the wiki's own domain:
     * the client relies on HttpClient's redirect strategy, which does not follow a redirect to another origin (host or
     * port) when the request carries a {@code Cookie} header, so that these cookies are never sent elsewhere.
     */
    @Test
    void doesNotFollowRedirectToAnotherOriginWhenSendingCookies() throws IOException
    {
        doReturn(true).when(this.urlSecurityManager).isDomainTrusted(any());
        redirectTo(String.format("http://127.0.0.1:%d%s", this.port, TARGET_PATH));

        HttpGet request = new HttpGet(String.format("http://localhost:%d%s", this.port, REDIRECT_PATH));
        request.setHeader("Cookie", "JSESSIONID=secret");

        assertEquals(302, execute(request));
        verify(0, getRequestedFor(urlEqualTo(TARGET_PATH)));
    }

    private void redirectTo(String location)
    {
        stubFor(get(urlEqualTo(REDIRECT_PATH)).willReturn(aResponse().withStatus(302).withHeader("Location", location)));
    }

    private int fetchRedirect() throws IOException
    {
        return execute(new HttpGet(String.format("http://localhost:%d%s", this.port, REDIRECT_PATH)));
    }

    private int execute(HttpGet request) throws IOException
    {
        try (CloseableHttpClient client = this.httpClientBuilderFactory.create().build()) {
            return client.execute(request, response -> response.getCode());
        }
    }
}
