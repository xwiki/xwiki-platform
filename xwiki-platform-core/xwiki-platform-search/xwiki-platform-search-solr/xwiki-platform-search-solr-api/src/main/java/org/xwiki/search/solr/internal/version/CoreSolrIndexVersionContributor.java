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

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.SolrIndexVersionContributor;

/**
 * The version of the code that extracts the data XWiki indexes in the Solr search core.
 * <p>
 * Increase {@link #VERSION} whenever XWiki indexes something new or differently (a new field, a changed value), so
 * that the entries indexed by a previous version get indexed again in the background after the upgrade. This doesn't
 * replace a migration of the schema of the search core: a new field needs both.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(CoreSolrIndexVersionContributor.NAME)
@Singleton
public class CoreSolrIndexVersionContributor implements SolrIndexVersionContributor
{
    /**
     * The name of this part of the index version.
     */
    public static final String NAME = "core";

    /**
     * The current version of the indexed data.
     * <ul>
     * <li>1: the first version, introduced with the index version.</li>
     * </ul>
     */
    public static final String VERSION = "1";

    @Override
    public String getVersion(WikiReference wiki)
    {
        return VERSION;
    }
}
