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
package org.xwiki.search.solr.internal;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.internal.api.SolrConfiguration;
import org.xwiki.search.solr.internal.api.SolrConfiguration.SynchronizeAtStartupMode;

/**
 * Remembers which wikis still have to be compared with the Solr index by the synchronization executed at startup.
 * <p>
 * That synchronization only looks at the version of the documents. So, until it's done, a document must not be indexed
 * without its attachments and objects: it would look up to date, even if they are missing from the index.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.3
 * @since 18.4.11
 * @since 17.10.17
 */
@Component(roles = StartupSynchronizationStatus.class)
@Singleton
public class StartupSynchronizationStatus
{
    @Inject
    private SolrConfiguration configuration;

    /**
     * The names of the wikis which have been compared.
     */
    private final Set<String> comparedWikis = ConcurrentHashMap.newKeySet();

    /**
     * The names of the wikis which were skipped when the whole farm was compared.
     */
    private final Set<String> skippedWikis = ConcurrentHashMap.newKeySet();

    private volatile boolean farmCompared;

    /**
     * @param wikiReference the reference of a wiki
     * @return {@code true} if the documents of that wiki are still going to be compared with the index by the
     *         synchronization executed at startup; also {@code true} when that synchronization failed or skipped that
     *         wiki, since the documents are then going to be compared at the next startup
     */
    public boolean isPending(WikiReference wikiReference)
    {
        String wikiName = wikiReference.getName();

        return (!this.farmCompared || this.skippedWikis.contains(wikiName))
            && this.configuration.synchronizeAtStartup() && !this.comparedWikis.contains(wikiName);
    }

    /**
     * Indicate that a synchronization is done comparing the documents with the index.
     *
     * @param rootReference the reference of the synchronized entity, {@code null} for the whole farm
     * @param skippedWikis the wikis which were not (fully) compared because they could not be read, empty if there is
     *            none
     */
    public void onCompared(EntityReference rootReference, Set<WikiReference> skippedWikis)
    {
        if (rootReference == null) {
            Set<String> names = skippedWikis.stream().map(WikiReference::getName).collect(Collectors.toSet());
            this.skippedWikis.addAll(names);
            this.skippedWikis.retainAll(names);
            this.farmCompared = true;
        } else if (rootReference.getType() == EntityType.WIKI
            && this.configuration.synchronizeAtStartupMode() == SynchronizeAtStartupMode.WIKI
            && !skippedWikis.contains(new WikiReference(rootReference)))
        {
            // When the whole farm is synchronized at once, the synchronization of a single wiki (triggered manually) is
            // not enough since that wiki is going to be compared again.
            this.comparedWikis.add(rootReference.getName());
        }
    }
}
