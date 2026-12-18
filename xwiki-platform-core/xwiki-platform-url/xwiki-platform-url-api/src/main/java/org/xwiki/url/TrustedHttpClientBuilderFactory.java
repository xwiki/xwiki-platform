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
package org.xwiki.url;

import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.xwiki.component.annotation.Role;
import org.xwiki.stability.Unstable;

/**
 * Creates HTTP clients that only send requests to trusted domains, to be used whenever the server needs to fetch a
 * URL that a user can choose.
 * <p>
 * A client built from {@link #create()} checks the target of every request it sends against
 * {@link URLSecurityManager#isDomainTrusted(java.net.URL)}: the initial request, but also every request sent when
 * following a redirect, so that a trusted domain cannot redirect the client to a domain that is not trusted. A
 * request to an untrusted domain, or with a scheme other than {@code http} or {@code https}, fails with an
 * {@link java.io.IOException} before any connection is opened.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 * @since 18.4.11
 * @since 17.10.17
 */
@Role
@Unstable
public interface TrustedHttpClientBuilderFactory
{
    /**
     * Create a new builder for a client that only sends requests to trusted domains. The builder uses the system
     * properties (e.g. the proxy settings of the JVM). Callers can configure it further (user agent, timeouts,
     * connection manager...) but must not remove or replace its execution chain interceptor named
     * {@code xwiki-trusted-domain}, which performs the check.
     *
     * @return a new builder whose clients only send requests to trusted domains, including when following redirects
     */
    HttpClientBuilder create();
}
