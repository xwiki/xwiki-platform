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
package org.xwiki.rest.resources.tags;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.QueryParam;

import org.xwiki.rest.XWikiRestException;
import org.xwiki.rest.model.jaxb.Tags;

//FIXME: Write Javadoc describing the REST API parameters
@SuppressWarnings("checkstyle:MissingJavadocType")
@Path("/wikis/{wikiName}/tags")
public interface TagsResource
{
    /**
     * Returns the tags of a wiki that the current user can see, with optional pagination.
     *
     * @param wikiName the identifier of the wiki whose tags are listed, for example {@code xwiki} for the main wiki
     * @param start the 0-based index of the first tag to return, used together with {@code number} for pagination;
     *  defaults to {@code 0}
     * @param number the maximum number of tags to return; when {@code null} the wiki's configured REST query limit is
     *  used, and a value that is negative or larger than that configured limit is rejected with a {@code 400} response
     * @return the distinct tags of the non-hidden pages that the current user is allowed to view, sorted
     *  case-insensitively by name, each carrying a link to the resource listing the pages tagged with it
     * @throws XWikiRestException if the tags cannot be retrieved
     */
    @GET Tags getTags(
            @PathParam("wikiName") String wikiName,
            @QueryParam("start") @DefaultValue("0") Integer start,
            @QueryParam("number") Integer number
    ) throws XWikiRestException;
}
