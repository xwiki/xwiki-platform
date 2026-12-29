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

import java.util.Objects;

import org.xwiki.observation.event.Event;
import org.xwiki.stability.Unstable;

/**
 * Asks the Solr search core to compute the index version of a wiki (or of all wikis) again and to index again in the
 * background the entries that were indexed with a different index version.
 * <p>
 * Send it when the value of a {@link SolrIndexVersionContributor} may have changed. Sending it when nothing changed
 * costs the computation of the index version and a query of the index per wiki.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Unstable
public class SolrIndexVersionChangedEvent implements Event
{
    private final String wiki;

    /**
     * Matches any wiki, or asks to compute the index version of all wikis again when sent.
     */
    public SolrIndexVersionChangedEvent()
    {
        this(null);
    }

    /**
     * @param wiki the identifier of the wiki whose index version may have changed, {@code null} for all wikis
     */
    public SolrIndexVersionChangedEvent(String wiki)
    {
        this.wiki = wiki;
    }

    /**
     * @return the identifier of the wiki whose index version may have changed, {@code null} for all wikis
     */
    public String getWiki()
    {
        return this.wiki;
    }

    @Override
    public boolean matches(Object otherEvent)
    {
        return otherEvent instanceof SolrIndexVersionChangedEvent otherVersionEvent
            && (this.wiki == null || this.wiki.equals(otherVersionEvent.getWiki()));
    }

    @Override
    public boolean equals(Object o)
    {
        return o instanceof SolrIndexVersionChangedEvent other && Objects.equals(this.wiki, other.wiki);
    }

    @Override
    public int hashCode()
    {
        return Objects.hashCode(this.wiki);
    }

    @Override
    public String toString()
    {
        return "SolrIndexVersionChangedEvent [wiki=" + this.wiki + "]";
    }
}
