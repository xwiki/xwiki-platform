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
import java.util.Objects;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.properties.ConverterManager;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.plugin.XWikiPluginInterface;
import com.xpn.xwiki.plugin.tag.TagPlugin;

/**
 * Script service for the tags of the pages.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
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

    @Inject
    @Named(TagPlugin.PLUGIN_NAME)
    private Provider<XWikiPluginInterface> tagPluginProvider;

    @Inject
    private ContextualAuthorizationManager authorization;

    @Inject
    private ConverterManager converterManager;

    /**
     * Counts the tags of the pages of the current wiki in the given locations, including their child locations.
     *
     * @param locations the locations to count the tags of, all the locations of the current wiki when {@code null} or
     *     empty; the locations of other wikis hold no page of the current wiki, so they add no tag
     * @return the number of pages having each tag
     * @throws XWikiException if the tags can't be counted
     */
    public Map<String, Integer> getTagCount(List<SpaceReference> locations) throws XWikiException
    {
        XWikiContext context = this.contextProvider.get();
        List<SpaceReference> givenLocations =
            locations == null ? List.of() : locations.stream().filter(Objects::nonNull).toList();
        List<SpaceReference> currentWikiLocations = givenLocations.stream()
            .filter(location -> isInCurrentWiki(location, context))
            .toList();
        if (currentWikiLocations.isEmpty() && !givenLocations.isEmpty()) {
            return Map.of();
        }
        // The tag plugin expects the locations in single quotes, with the single quotes inside a name doubled.
        String spaces = currentWikiLocations.stream()
            .map(location -> QUOTE + this.localSerializer.serialize(location).replace(QUOTE, QUOTE + QUOTE) + QUOTE)
            .collect(Collectors.joining(","));
        return ((TagPlugin) this.tagPluginProvider.get()).getTagCountForSpaces(spaces, context);
    }

    /**
     * Checks whether the given location exists in the current wiki and can be viewed by the current user, that is
     * whether it holds at least one page of the current wiki.
     *
     * @param location a location
     * @return whether the given location holds at least one page of the current wiki and the current user can view
     *     it, so {@code false} for a location of another wiki or a location the current user can't view
     * @throws QueryException if the location can't be looked up
     */
    public boolean exists(SpaceReference location) throws QueryException
    {
        if (location == null || !isInCurrentWiki(location, this.contextProvider.get())
            || !this.authorization.hasAccess(Right.VIEW, location))
        {
            return false;
        }
        Query query = this.queryManager.createQuery(
            "select space.reference from XWikiSpace space where space.reference = :space", Query.HQL);
        query.bindValue("space", this.localSerializer.serialize(location));
        query.setLimit(1);
        return !query.execute().isEmpty();
    }

    /**
     * Serializes the given locations into a value of the {@code locations} parameter of the tag cloud macro, putting
     * in double quotes the locations whose name holds a comma, a whitespace or a quote.
     *
     * @param locations the locations to serialize
     * @return the value of the {@code locations} parameter, not escaped for any wiki syntax
     */
    public String serializeLocations(List<SpaceReference> locations)
    {
        return this.converterManager.convert(String.class, locations);
    }

    private boolean isInCurrentWiki(SpaceReference location, XWikiContext context)
    {
        return location.getWikiReference().getName().equals(context.getWikiId());
    }
}
