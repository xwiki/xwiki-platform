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
package org.xwiki.test.linkchecker.internal;

import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.rendering.internal.transformation.linkchecker.HTTPChecker;

/**
 * Stubbed HTTP Checker implementation for the Link Checker functional UI tests in order for the test to not
 * depend on the environment (Internet Connection and availability of external sites).
 *
 * @version $Id$
 * @since 3.4M1
 */
@Component
@Singleton
public class StubHTTPChecker implements HTTPChecker
{
    @Override
    public int check(String url)
    {
        return switch (url) {
            // A page that doesn't exist on an existing server.
            case "http://www.google.com/notExistingLink" -> 404;
            // A host that can't be resolved: the real checker answers 0 when it can't connect.
            case "http://invalidLink" -> 0;
            default -> 200;
        };
    }
}
