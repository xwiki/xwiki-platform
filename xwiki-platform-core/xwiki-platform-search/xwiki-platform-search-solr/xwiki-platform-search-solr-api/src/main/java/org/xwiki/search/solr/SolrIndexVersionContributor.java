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
package org.xwiki.search.solr;

import org.xwiki.component.annotation.Role;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.stability.Unstable;

/**
 * Contributes one part of the index version of the Solr search core.
 * <p>
 * Every entry of the search index (document, translation, object, object property and attachment) stores the index
 * version of its wiki at the time it was indexed. The index version combines the values of all contributors, each
 * under the hint of its component, e.g. {@code core=1&locales=en;de,en,fr}. An entry whose index version differs from
 * the current one of its wiki is indexed again in the background, or deleted when its entity doesn't exist anymore.
 * <p>
 * A contributor expresses everything besides the indexed entity itself that changes what gets indexed for it, like
 * the version of the code that extracts the indexed data or the configuration that this code depends on. When its
 * value changes, a {@link SolrIndexVersionChangedEvent} must be sent so that the entries indexed with the previous
 * value get indexed again. Adding or removing a contributor component is detected automatically.
 * <p>
 * All entries of a wiki are indexed again when any value changes, so a value should only change when the indexed data
 * of many entries needs to change. The value is computed often, so it should be cheap to get (e.g. a constant, or a
 * value derived from cached configuration).
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Role
@Unstable
public interface SolrIndexVersionContributor
{
    /**
     * @param wiki the wiki whose index version to compute
     * @return the value of this part of the index version for the passed wiki, {@code null} to not contribute to the
     *         index version of this wiki
     */
    String getVersion(WikiReference wiki);
}
