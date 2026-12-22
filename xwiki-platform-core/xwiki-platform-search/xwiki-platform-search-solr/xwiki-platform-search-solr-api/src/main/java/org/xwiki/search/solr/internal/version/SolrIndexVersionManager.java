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
 * version of each wiki is cached until {@link #forget(String)} or {@link #forgetAll()} is called. It is not cached when
 * a contributor fails, so that it is computed again the next time.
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
     * @return the current index version of the wiki, which every entry of this wiki should have, or {@code null} when
     *         it is currently unknown because a contributor failed
     */
    public String getIndexVersion(String wiki)
    {
        // Removing the entry of the wiki waits for a computation in progress, so a value computed before a change of a
        // contributor can't be cached after forget() cleared the cache because of that change.
        // Nothing is cached when the computation returns null.
        return this.versions.computeIfAbsent(wiki, this::compute);
    }

    /**
     * Forget the cached index version of the wiki, e.g., because it may have changed or the wiki has been deleted.
     *
     * @param wiki the identifier of the wiki
     */
    public void forget(String wiki)
    {
        this.versions.remove(wiki);
    }

    /**
     * Forget the cached index versions of all wikis, e.g., because a part of the index version may have changed.
     */
    public void forgetAll()
    {
        this.versions.clear();
    }

    private String compute(String wiki)
    {
        WikiReference wikiReference = new WikiReference(wiki);
        StringBuilder builder = new StringBuilder();

        Map<String, SolrIndexVersionContributor> contributors;
        try {
            contributors = getContributors(wiki);
        } catch (ComponentLookupException e) {
            this.logger.error("Failed to get the parts of the Solr index version of wiki [{}]", wiki, e);

            return null;
        }

        for (Map.Entry<String, SolrIndexVersionContributor> entry : contributors.entrySet()) {
            String value;
            try {
                value = entry.getValue().getVersion(wikiReference);
            } catch (Exception e) {
                // An index version without this part would cause indexing all entries of the wiki again, and once more
                // when the contributor works again.
                this.logger.warn("Failed to get the part [{}] of the Solr index version of wiki [{}]: {}",
                    entry.getKey(), wiki, ExceptionUtils.getRootCauseMessage(e));

                return null;
            }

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

    private Map<String, SolrIndexVersionContributor> getContributors(String wiki) throws ComponentLookupException
    {
        // Include the contributors of extensions installed on the wiki only.
        ComponentManager componentManager =
            this.componentManagerManager.getComponentManager(new WikiNamespace(wiki).serialize(), false);
        if (componentManager == null) {
            componentManager = this.rootComponentManager;
        }

        return new TreeMap<>(componentManager.getInstanceMap(SolrIndexVersionContributor.class));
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
