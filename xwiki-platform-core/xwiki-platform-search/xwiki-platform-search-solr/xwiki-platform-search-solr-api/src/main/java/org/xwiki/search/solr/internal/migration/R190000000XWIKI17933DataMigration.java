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
package org.xwiki.search.solr.internal.migration;

import java.io.IOException;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.apache.solr.client.solrj.SolrServerException;
import org.xwiki.component.annotation.Component;
import org.xwiki.context.Execution;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.search.solr.internal.api.SolrInstance;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.store.migration.DataMigrationException;
import com.xpn.xwiki.store.migration.XWikiDBVersion;
import com.xpn.xwiki.store.migration.hibernate.HibernateDataMigration;

/**
 * Migration in charge of removing from the Solr search core all the documents with links, so that the synchronization
 * with the database indexes them again with the documents whose existence the target of their links depends on
 * ({@code links_existence} field). Without it, creating or deleting such a document would not update the backlinks
 * of the documents indexed before the upgrade.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(R190000000XWIKI17933DataMigration.HINT)
@Singleton
// Note that we implement HibernateDataMigration and not DataMigration only because of XWIKI-19399
public class R190000000XWIKI17933DataMigration implements HibernateDataMigration
{
    /**
     * Hint of the migration.
     */
    public static final String HINT = "R190000000XWIKI17933";

    @Inject
    private SolrInstance solrInstance;

    @Inject
    private Execution execution;

    @Override
    public String getName()
    {
        return HINT;
    }

    @Override
    public String getDescription()
    {
        return "Remove from the Solr search core index all the documents containing links so that they are reindexed"
            + " with the documents whose existence the target of their links depends on.";
    }

    @Override
    public XWikiDBVersion getVersion()
    {
        return new XWikiDBVersion(190000000);
    }

    @Override
    public void migrate() throws DataMigrationException
    {
        try {
            // Only select the documents with links to limit the number of documents to reindex
            this.solrInstance.deleteByQuery(FieldUtils.LINKS + ":[* TO *]");
            this.solrInstance.commit();
        } catch (SolrServerException | IOException e) {
            throw new DataMigrationException("Error while performing Solr query to remove the documents with links",
                e);
        }
    }

    @Override
    public boolean shouldExecute(XWikiDBVersion startupVersion)
    {
        // Only apply on main wiki since the Solr core is shared between all wikis and we only need to do this once.
        return ((XWikiContext) this.execution.getContext().getProperty(XWikiContext.EXECUTIONCONTEXT_KEY))
            .isMainWiki();
    }

    @Override
    public String getPreHibernateLiquibaseChangeLog() throws DataMigrationException
    {
        return null;
    }

    @Override
    public String getLiquibaseChangeLog() throws DataMigrationException
    {
        return null;
    }
}
