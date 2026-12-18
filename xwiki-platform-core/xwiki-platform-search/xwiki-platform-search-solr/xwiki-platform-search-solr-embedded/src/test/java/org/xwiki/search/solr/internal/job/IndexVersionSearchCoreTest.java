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
package org.xwiki.search.solr.internal.job;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.commons.io.FileUtils;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.common.params.SolrParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.environment.Environment;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceResolver;
import org.xwiki.properties.internal.converter.LocaleConverter;
import org.xwiki.search.solr.Solr;
import org.xwiki.search.solr.XWikiSolrCore;
import org.xwiki.search.solr.internal.SolrSchemaUtils;
import org.xwiki.search.solr.internal.api.FieldUtils;
import org.xwiki.search.solr.internal.api.SolrIndexer;
import org.xwiki.search.solr.internal.api.SolrInstance;
import org.xwiki.search.solr.internal.search.SearchCoreMigration;
import org.xwiki.search.solr.internal.search.V190000000SearchCoreMigration;
import org.xwiki.search.solr.internal.version.SolrIndexVersionManager;
import org.xwiki.search.solr.test.EmbeddedSolrComponentList;
import org.xwiki.store.ReadyIndicator;
import org.xwiki.test.annotation.AfterComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Check the index version field and the selection of the outdated entries with a real search core.
 *
 * @version $Id$
 */
@EmbeddedSolrComponentList
@ComponentTest
@ComponentList({LocaleConverter.class, V190000000SearchCoreMigration.class})
class IndexVersionSearchCoreTest
{
    private static final String WIKI = "wiki";

    private static final String INDEX_VERSION = "core=2&locales=en;de,en";

    @XWikiTempDir
    private File permanentDirectory;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    private Environment environment;

    private final List<String> refreshed = new ArrayList<>();

    @MockComponent
    private SolrIndexVersionManager versionManager;

    @MockComponent
    private EntityReferenceResolver<SolrDocument> resolver;

    @MockComponent
    private SolrIndexer indexer;

    @MockComponent
    private SolrInstance solrInstance;

    @InjectMockComponents
    private IndexVersionJob job;

    @AfterComponent
    void afterComponent() throws Exception
    {
        ConfigurationSource xwikiProperties =
            this.componentManager.registerMockComponent(ConfigurationSource.class, "xwikiproperties");
        when(xwikiProperties.getProperty(anyString(), anyString())).then(invocation -> invocation.getArgument(1));
        this.environment = this.componentManager.registerMockComponent(Environment.class);
    }

    @BeforeEach
    void beforeEach() throws Exception
    {
        when(this.environment.getPermanentDirectory()).thenReturn(this.permanentDirectory);

        FileUtils.deleteDirectory(this.permanentDirectory);
        this.permanentDirectory.mkdirs();

        when(this.versionManager.getIndexVersion(WIKI)).thenReturn(INDEX_VERSION);
        when(this.resolver.resolve(any(SolrDocument.class), any(EntityType.class))).then(invocation ->
            new DocumentReference(WIKI, "Space", (String) invocation.<SolrDocument>getArgument(0).getFieldValue(
                FieldUtils.ID)));
        doAnswer(invocation -> this.refreshed.add(invocation.getArgument(1))).when(this.indexer)
            .refresh(any(EntityReference.class), anyString());
        ReadyIndicator readyIndicator = mock();
        when(this.indexer.waitReady()).thenReturn(readyIndicator);
        // Query the real search core.
        when(this.solrInstance.query(any(SolrParams.class)))
            .then(invocation -> getCore().getClient().query(invocation.<SolrParams>getArgument(0)));
    }

    private XWikiSolrCore getCore() throws Exception
    {
        return this.componentManager.<Solr>getInstance(Solr.class).getCore("search");
    }

    private static SolrInputDocument entry(String id, String wiki, String indexVersion)
    {
        SolrInputDocument document = new SolrInputDocument();
        document.setField(FieldUtils.ID, id);
        document.setField(FieldUtils.WIKI, wiki);
        if (indexVersion != null) {
            document.setField(FieldUtils.INDEX_VERSION, indexVersion);
        }
        return document;
    }

    @Test
    void migration() throws Exception
    {
        XWikiSolrCore core = getCore();
        SolrSchemaUtils solrSchema = this.componentManager.getInstance(SolrSchemaUtils.class);
        Map<String, Object> packagedField = solrSchema.getFields(core, true).get(FieldUtils.INDEX_VERSION);

        // A core created before the field was introduced.
        solrSchema.deleteField(core, FieldUtils.INDEX_VERSION, false);
        solrSchema.commit(core);
        assertNull(solrSchema.getFields(core, true).get(FieldUtils.INDEX_VERSION));

        this.componentManager.<SearchCoreMigration>getInstance(SearchCoreMigration.class, "190000000").migrate(core);
        solrSchema.commit(core);

        // The migration adds the field as the search core package defines it.
        assertEquals(packagedField, solrSchema.getFields(core, true).get(FieldUtils.INDEX_VERSION));

        // Migrating again keeps the field.
        this.componentManager.<SearchCoreMigration>getInstance(SearchCoreMigration.class, "190000000").migrate(core);
        assertEquals(packagedField, solrSchema.getFields(core, true).get(FieldUtils.INDEX_VERSION));
    }

    @Test
    void findOutdatedEntries() throws Exception
    {
        SolrClient client = getCore().getClient();
        List<String> expected = new ArrayList<>();
        // More entries than a page, to go through the cursor.
        for (int i = 0; i < IndexVersionJob.PAGE_SIZE + 10; i++) {
            String id = String.format("old%04d", i);
            client.add(entry(id, WIKI, i % 2 == 0 ? null : "core=1&locales=en;de,en"));
            expected.add(id);
        }
        client.add(entry("current", WIKI, INDEX_VERSION));
        client.add(entry("otherlocales", WIKI, "core=2&locales=en;en"));
        expected.add("otherlocales");
        client.add(entry("otherwiki", "otherwiki", null));
        client.commit();

        this.job.initialize(new IndexVersionRequest(WIKI));
        this.job.runInternal();

        assertEquals(expected, this.refreshed);
    }
}
