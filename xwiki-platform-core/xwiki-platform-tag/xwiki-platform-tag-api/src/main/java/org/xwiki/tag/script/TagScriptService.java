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
package org.xwiki.tag.script;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.script.service.ScriptService;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.plugin.tag.TagPlugin;

/**
 * Script service for the tags of the pages.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
@Component
@Named(TagPlugin.PLUGIN_NAME)
@Singleton
@Unstable
public class TagScriptService implements ScriptService
{
    private static final String QUOTE = "'";

    @Inject
    private Provider<XWikiContext> contextProvider;

    @Inject
    @Named("local")
    private EntityReferenceSerializer<String> localSerializer;

    @Inject
    private QueryManager queryManager;

    /**
     * Counts the tags of the pages of the current wiki in the given locations, including their child locations.
     *
     * @param locations the locations to count the tags of, all the locations of the current wiki when empty
     * @return the number of pages having each tag
     * @throws XWikiException if the tags can't be counted
     */
    public Map<String, Integer> getTagCount(List<SpaceReference> locations) throws XWikiException
    {
        // The tag plugin expects the locations in single quotes, with the single quotes inside a name doubled.
        String spaces = locations.stream()
            .map(location -> QUOTE + this.localSerializer.serialize(location).replace(QUOTE, QUOTE + QUOTE) + QUOTE)
            .collect(Collectors.joining(","));
        XWikiContext context = this.contextProvider.get();
        TagPlugin tagPlugin = (TagPlugin) context.getWiki().getPlugin(TagPlugin.PLUGIN_NAME, context);
        return tagPlugin.getTagCountForSpaces(spaces, context);
    }

    /**
     * @param location a location
     * @return whether the given location exists, that is whether it holds at least one page
     * @throws QueryException if the location can't be looked up
     */
    public boolean exists(SpaceReference location) throws QueryException
    {
        Query query = this.queryManager.createQuery(
            "select space.reference from XWikiSpace space where space.reference = :space", Query.HQL);
        query.setWiki(location.getWikiReference().getName());
        query.bindValue("space", this.localSerializer.serialize(location));
        query.setLimit(1);
        return !query.execute().isEmpty();
    }
}
