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

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.xwiki.jakartabridge.JavaxToJakartaWrapper;
import org.xwiki.stability.SuppressForbidden;

@Deprecated(since = "17.0.0RC1")
// Deprecated backward compatible API that extends or exposes javax.servlet types.
@SuppressForbidden
public class XWikiServletResponse extends HttpServletResponseWrapper
    implements XWikiResponse, JavaxToJakartaWrapper<jakarta.servlet.http.HttpServletResponse>
{
    public XWikiServletResponse(HttpServletResponse response)
    {
        super(response);
    }

    // JavaxToJakartaWrapper

    @Override
    public jakarta.servlet.http.HttpServletResponse getJakarta()
    {
        if (getResponse() instanceof JavaxToJakartaWrapper wrapper) {
            return (jakarta.servlet.http.HttpServletResponse) wrapper.getJakarta();
        }

        return null;
    }

    // XWikiResponse

    @Override
    public HttpServletResponse getHttpServletResponse()
    {
        return (HttpServletResponse) getResponse();
    }

    public void addCookie(String cookieName, String cookieValue, int age)
    {
        Cookie cookie = new Cookie(cookieName, cookieValue);
        cookie.setVersion(1);
        cookie.setMaxAge(age);
        getHttpServletResponse().addCookie(cookie);
    }

    /**
     * Remove a cookie.
     *
     * @param request The servlet request needed to find the cookie to remove
     * @param cookieName The name of the cookie that must be removed.
     */
    @Override
    public void removeCookie(String cookieName, XWikiRequest request)
    {
        Cookie cookie = request.getCookie(cookieName);
        if (cookie != null) {
            cookie.setMaxAge(0);
            cookie.setPath(cookie.getPath());
            addCookie(cookie);
        }
    }
}
