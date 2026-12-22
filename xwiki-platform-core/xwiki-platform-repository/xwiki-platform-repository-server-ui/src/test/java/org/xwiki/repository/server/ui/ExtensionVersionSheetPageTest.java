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
package org.xwiki.repository.server.ui;

import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.internal.filter.DefaultCurrentXClassLoader;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.script.QueryManagerScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.internal.macro.box.DefaultBoxMacro;
import org.xwiki.rendering.internal.macro.toc.DefaultTocEntriesResolver;
import org.xwiki.rendering.internal.macro.toc.DefaultTocTreeBuilderFactory;
import org.xwiki.rendering.internal.macro.toc.TocMacro;
import org.xwiki.repository.script.RepositoryScriptService;
import org.xwiki.script.service.ScriptService;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Page Test for {@code ExtensionCode.ExtensionVersionSheet}.
 *
 * @version $Id$
 */
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@HTML50ComponentList
@XWikiSyntax21ComponentList
@ComponentList({
    DefaultBoxMacro.class,
    DefaultCurrentXClassLoader.class,
    DefaultTocEntriesResolver.class,
    DefaultTocTreeBuilderFactory.class,
    TocMacro.class
})
class ExtensionVersionSheetPageTest extends PageTest
{
    private static final String WIKI_NAME = "xwiki";

    private static final DocumentReference EXTENSION_VERSION_SHEET =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionVersionSheet");

    private static final DocumentReference EXTENSION_VERSION_CLASS =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionVersionClass");

    private static final DocumentReference VERSION_PAGE =
        new DocumentReference(WIKI_NAME, List.of("Extension", "My Extension", "Versions", "1.0"), "WebHome");

    private static final String EXTENSION_ID = "org.example:extension";

    private RepositoryScriptService repositoryScriptService;

    private XWikiDocument versionSheetDocument;

    private XWikiDocument versionDocument;

    private BaseObject versionObject;

    @BeforeEach
    void setUp() throws Exception
    {
        this.xwiki.initializeMandatoryDocuments(this.context);
        loadPage(EXTENSION_VERSION_CLASS);
        this.versionSheetDocument = loadPage(EXTENSION_VERSION_SHEET);

        Query query = mock(Query.class);
        QueryManagerScriptService queryManagerScriptService =
            this.componentManager.registerMockComponent(ScriptService.class, "query", QueryManagerScriptService.class,
                false);
        when(queryManagerScriptService.xwql(any())).thenReturn(query);
        when(query.bindValue(any(), any())).thenReturn(query);
        when(query.execute()).thenReturn(List.of());

        this.repositoryScriptService = this.componentManager.registerMockComponent(ScriptService.class, "repository",
            RepositoryScriptService.class, false);

        this.versionDocument = this.xwiki.getDocument(VERSION_PAGE, this.context);
        this.versionObject = this.versionDocument.newXObject(EXTENSION_VERSION_CLASS, this.context);
        this.versionObject.setStringValue("id", EXTENSION_ID);
        this.versionObject.setStringValue("version", "1.0");
        this.versionObject.setStringValue("type", "xar");
    }

    /**
     * A version published by entering a download URL: the download is offered only when the repository allows it.
     */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void downloadURL(boolean downloadAllowed) throws Exception
    {
        this.versionObject.setStringValue("download", "https://example.org/extension-1.0.xar");
        when(this.repositoryScriptService.isDownloadAllowed(EXTENSION_ID, "1.0")).thenReturn(downloadAllowed);

        Document document = render();

        assertEquals(downloadAllowed,
            !document.select("a[href='https://example.org/extension-1.0.xar']").isEmpty(), document::html);
    }

    private Document render() throws Exception
    {
        this.context.setDoc(this.versionDocument);

        return renderHTMLPage(this.versionSheetDocument);
    }
}
