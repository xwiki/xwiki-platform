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
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.Locale;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.apache.hc.client5.http.classic.ExecChain;
import org.apache.hc.client5.http.impl.ChainElement;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpException;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.ProtocolException;
import org.xwiki.component.annotation.Component;
import org.xwiki.url.TrustedHttpClientBuilderFactory;
import org.xwiki.url.URLSecurityManager;

/**
 * Default implementation of {@link TrustedHttpClientBuilderFactory}.
 * <p>
 * The check is an execution chain interceptor placed right before the protocol handling, i.e. inside the redirect
 * handling: it is called for the initial request and again for each request sent to follow a redirect, with the host
 * the client is about to connect to.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 * @since 18.4.11
 * @since 17.10.17
 */
@Component
@Singleton
public class DefaultTrustedHttpClientBuilderFactory implements TrustedHttpClientBuilderFactory
{
    private static final String INTERCEPTOR_NAME = "xwiki-trusted-domain";

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    @Inject
    private URLSecurityManager urlSecurityManager;

    @Override
    public HttpClientBuilder create()
    {
        HttpClientBuilder builder = HttpClientBuilder.create();
        builder.useSystemProperties();
        builder.addExecInterceptorBefore(ChainElement.PROTOCOL.name(), INTERCEPTOR_NAME, this::checkTarget);
        return builder;
    }

    private ClassicHttpResponse checkTarget(ClassicHttpRequest request, ExecChain.Scope scope, ExecChain chain)
        throws IOException, HttpException
    {
        HttpHost target = scope.route.getTargetHost();

        if (!isTrusted(target)) {
            throw new ProtocolException(
                String.format("The request to [%s] was not sent because its target [%s] is not trusted.",
                    getRequestURI(request), target.toURI()));
        }

        return chain.proceed(request, scope);
    }

    private boolean isTrusted(HttpHost target)
    {
        String scheme = target.getSchemeName();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))) {
            return false;
        }

        try {
            return this.urlSecurityManager.isDomainTrusted(
                new URL(target.getSchemeName(), target.getHostName(), target.getPort(), "/"));
        } catch (MalformedURLException e) {
            return false;
        }
    }

    private String getRequestURI(ClassicHttpRequest request)
    {
        try {
            return request.getUri().toString();
        } catch (URISyntaxException e) {
            return request.getRequestUri();
        }
    }
}
