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
package org.xwiki.search.solr.internal.job;

import java.util.List;

import org.xwiki.job.AbstractRequest;
import org.xwiki.job.Request;

/**
 * The request used to configure {@link IndexVersionJob}.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class IndexVersionRequest extends AbstractRequest
{
    private static final long serialVersionUID = 1L;

    private static final List<String> ID_PREFIX = List.of("solr", "indexversion");

    private static final String PROPERTY_WIKI = "wiki";

    /**
     * The default constructor.
     */
    public IndexVersionRequest()
    {
    }

    /**
     * @param wiki the identifier of the wiki whose entries to update, {@code null} for all wikis
     */
    public IndexVersionRequest(String wiki)
    {
        setWiki(wiki);
        setId(wiki != null ? List.of(ID_PREFIX.get(0), ID_PREFIX.get(1), wiki) : ID_PREFIX);
    }

    /**
     * @param request the request to copy
     */
    public IndexVersionRequest(Request request)
    {
        super(request);
    }

    /**
     * @return the identifier of the wiki whose entries to update, {@code null} for all wikis
     */
    public String getWiki()
    {
        return getProperty(PROPERTY_WIKI);
    }

    /**
     * @param wiki the identifier of the wiki whose entries to update, {@code null} for all wikis
     */
    public void setWiki(String wiki)
    {
        setProperty(PROPERTY_WIKI, wiki);
    }
}
