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
package org.xwiki.search.solr.internal.search;

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.search.solr.SolrException;
import org.xwiki.search.solr.XWikiSolrCore;
import org.xwiki.search.solr.internal.api.FieldUtils;

/**
 * Add the {@code indexversion} field, without deleting the index. The entries indexed before get it when they are
 * indexed again because their index version differs.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named("190000000")
@Singleton
public class V190000000SearchCoreMigration extends AbstractSearchCoreMigration
{
    @Override
    public long getVersion()
    {
        return 190000000;
    }

    @Override
    public void migrate(XWikiSolrCore core) throws SolrException
    {
        // The field might already exist when the core was created from a search core package that includes it, or
        // when it was migrated by a version on another branch.
        if (this.solrSchema.getFields(core, false).get(FieldUtils.INDEX_VERSION) == null) {
            // Same attributes as the other string fields: docValues come from the "string" field type.
            this.solrSchema.setStringField(core, FieldUtils.INDEX_VERSION, false, false, "indexed", true, "stored",
                true);
        }
    }
}
