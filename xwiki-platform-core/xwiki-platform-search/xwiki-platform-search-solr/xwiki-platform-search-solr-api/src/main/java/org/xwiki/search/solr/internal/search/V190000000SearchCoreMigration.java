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
import org.xwiki.search.solr.internal.DefaultSolrUtils;
import org.xwiki.search.solr.internal.api.FieldUtils;

/**
 * Add the {@code links_existence} field introduced in XWiki 19.0.0, which holds the documents whose existence the
 * target of the links of a document depends on.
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
        if (this.solrSchema.getFields(core, false).get(FieldUtils.LINKS_EXISTENCE) == null) {
            this.solrSchema.setField(core, FieldUtils.LINKS_EXISTENCE, DefaultSolrUtils.SOLR_TYPE_STRING, false,
                "indexed", true, "stored", false, "multiValued", true);
        }

        // The documents indexed before this migration have no value for this field: the data migration
        // R190000000XWIKI17933 removes them from the index so that the synchronization with the database indexes them
        // again.
    }
}
