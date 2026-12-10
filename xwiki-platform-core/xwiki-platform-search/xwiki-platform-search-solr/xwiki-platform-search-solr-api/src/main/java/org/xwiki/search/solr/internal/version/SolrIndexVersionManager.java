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
package org.xwiki.search.solr.internal.version;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.internal.multi.ComponentManagerManager;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.model.namespace.WikiNamespace;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.SolrIndexVersionContributor;

/**
 * Computes the index version of each wiki from the {@link SolrIndexVersionContributor} components.
 * <p>
 * The index version is a canonical string of the values of all contributors, sorted by name, in the form
 * {@code name1=value1&name2=value2}. In a value, {@code %}, {@code &} and {@code =} are percent-encoded. The index
 * version of each wiki is cached until {@link #refresh(String)} or {@link #forget(String)} is called for it.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component(roles = SolrIndexVersionManager.class)
@Singleton
public class SolrIndexVersionManager
{
    private final Map<String, String> versions = new ConcurrentHashMap<>();

    @Inject
    private ComponentManagerManager componentManagerManager;

    @Inject
    private ComponentManager rootComponentManager;

    @Inject
    private Logger logger;

    /**
     * @param wiki the identifier of the wiki
     * @return the current index version of the wiki, which every entry of this wiki should have
     */
    public String getIndexVersion(String wiki)
    {
        // Removing the entry of the wiki waits for a computation in progress, so a value computed before a change of a
        // contributor can't be cached after refresh() cleared the cache because of that change.
        return this.versions.computeIfAbsent(wiki, this::compute);
    }

    /**
     * Compute the index version of the wiki again.
     *
     * @param wiki the identifier of the wiki
     * @return {@code true} if the index version of the wiki changed or wasn't known before
     */
    public boolean refresh(String wiki)
    {
        String previousVersion = this.versions.remove(wiki);

        return !Objects.equals(previousVersion, getIndexVersion(wiki));
    }

    /**
     * Forget the cached index version of the wiki, e.g., because the wiki has been deleted.
     *
     * @param wiki the identifier of the wiki
     */
    public void forget(String wiki)
    {
        this.versions.remove(wiki);
    }

    private String compute(String wiki)
    {
        WikiReference wikiReference = new WikiReference(wiki);
        StringBuilder builder = new StringBuilder();

        for (Map.Entry<String, SolrIndexVersionContributor> entry : getContributors(wiki).entrySet()) {
            String value = getValue(entry.getKey(), entry.getValue(), wikiReference);

            if (value != null) {
                if (!builder.isEmpty()) {
                    builder.append('&');
                }
                builder.append(encode(entry.getKey()));
                builder.append('=');
                builder.append(encode(value));
            }
        }

        return builder.toString();
    }

    private String getValue(String name, SolrIndexVersionContributor contributor, WikiReference wiki)
    {
        try {
            return contributor.getVersion(wiki);
        } catch (Exception e) {
            // Leave the part out until the contributor changes: the entries of the wiki get indexed again then.
            this.logger.warn("Failed to get the part [{}] of the Solr index version of wiki [{}]: {}", name,
                wiki.getName(), ExceptionUtils.getRootCauseMessage(e));

            return null;
        }
    }

    private Map<String, SolrIndexVersionContributor> getContributors(String wiki)
    {
        // Include the contributors of extensions installed on the wiki only.
        ComponentManager componentManager =
            this.componentManagerManager.getComponentManager(new WikiNamespace(wiki).serialize(), false);
        if (componentManager == null) {
            componentManager = this.rootComponentManager;
        }

        try {
            return new TreeMap<>(componentManager.getInstanceMap(SolrIndexVersionContributor.class));
        } catch (ComponentLookupException e) {
            this.logger.error("Failed to get the parts of the Solr index version of wiki [{}]", wiki, e);

            return Map.of();
        }
    }

    private static String encode(String value)
    {
        StringBuilder builder = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '%' -> builder.append("%25");
                case '&' -> builder.append("%26");
                case '=' -> builder.append("%3D");
                default -> builder.append(c);
            }
        }

        return builder.toString();
    }
}
