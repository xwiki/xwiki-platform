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
package org.xwiki.container.servlet.internal;

import org.apache.commons.lang3.StringUtils;
import org.apache.hc.core5.http.HeaderElement;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.message.BasicHeader;
import org.apache.hc.core5.http.message.MessageSupport;

/**
 * Parser for RFC 7239, section 4: Forwarded.
 * 
 * @version $Id$
 * @since 10.7RC1
 */
public class ForwardedHeader
{
    private String host;

    private String proto;

    /**
     * @param str the value of the header
     */
    public ForwardedHeader(String str)
    {
        if (StringUtils.isBlank(str)) {
            return;
        }

        // Each proxy adds its own element at the end of the header, so the first value found for a given parameter is
        // the closest to what the client used
        for (HeaderElement element : MessageSupport.parseElements(new BasicHeader("Forwarded", str))) {
            // The parser handles the first pair of each element separately from the following ones
            setParameter(element.getName(), element.getValue());
            for (NameValuePair parameter : element.getParameters()) {
                setParameter(parameter.getName(), parameter.getValue());
            }
        }
    }

    private void setParameter(String name, String value)
    {
        if (StringUtils.isNotBlank(value)) {
            if (this.host == null && "host".equalsIgnoreCase(name)) {
                this.host = value.trim();
            } else if (this.proto == null && "proto".equalsIgnoreCase(name)) {
                this.proto = value.trim();
            }
        }
    }

    /**
     * @return the initial host used by the client
     */
    public String getHost()
    {
        return this.host;
    }

    /**
     * @return the initial protocol used by the client
     */
    public String getProto()
    {
        return this.proto;
    }
}
