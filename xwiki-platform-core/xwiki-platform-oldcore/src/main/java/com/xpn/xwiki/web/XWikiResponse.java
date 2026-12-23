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
package com.xpn.xwiki.web;

import javax.servlet.http.HttpServletResponse;

import org.xwiki.stability.SuppressForbidden;

/**
 * @version $Id$
 * @deprecated use {@link org.xwiki.container.Container} API instead
 */
@Deprecated(since = "17.0.0RC1")
// Deprecated backward compatible API that extends or exposes javax.servlet types.
@SuppressForbidden
public interface XWikiResponse extends HttpServletResponse
{
    /**
     * @deprecated starting with 5.0M1, don't call this method and instead pass "this"
     */
    @Deprecated
    HttpServletResponse getHttpServletResponse();

    void removeCookie(String cookieName, XWikiRequest request);
}
