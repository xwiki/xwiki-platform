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

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import javax.inject.Named;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.edit.EditConfiguration;
import org.xwiki.edit.Editor;
import org.xwiki.edit.EditorManager;
import org.xwiki.groovy.internal.DefaultGroovyConfiguration;
import org.xwiki.groovy.internal.GroovyScriptEngineFactory;
import org.xwiki.localization.macro.internal.TranslationMacro;
import org.xwiki.logging.logback.internal.DefaultLoggerManager;
import org.xwiki.logging.script.LoggingScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.observation.internal.DefaultObservationManager;
import org.xwiki.query.Query;
import org.xwiki.query.script.QueryManagerScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.async.internal.AsyncMacro;
import org.xwiki.rendering.async.internal.block.DefaultBlockAsyncRenderer;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.internal.macro.box.DefaultBoxMacro;
import org.xwiki.rendering.internal.macro.context.ContextMacro;
import org.xwiki.rendering.internal.macro.context.ContextMacroDocument;
import org.xwiki.rendering.internal.macro.groovy.GroovyMacro;
import org.xwiki.rendering.internal.macro.message.InfoMessageMacro;
import org.xwiki.rendering.internal.macro.message.WarningMessageMacro;
import org.xwiki.rendering.internal.macro.script.PermissionCheckerListener;
import org.xwiki.rendering.internal.macro.script.source.ScriptMacroContentWikiSourceFactory;
import org.xwiki.rendering.internal.macro.source.DefaultMacroWikiContentSourceFactory;
import org.xwiki.rendering.internal.macro.source.MacroContentSourceReferenceConverter;
import org.xwiki.rendering.internal.macro.toc.DefaultTocEntriesResolver;
import org.xwiki.rendering.internal.macro.toc.DefaultTocTreeBuilderFactory;
import org.xwiki.rendering.internal.macro.toc.TocMacro;
import org.xwiki.rendering.macro.script.MacroPermissionPolicy;
import org.xwiki.rendering.syntax.SyntaxContent;
import org.xwiki.rendering.transformation.MacroTransformationContext;
import org.xwiki.repository.script.RepositoryScriptService;
import org.xwiki.script.service.ScriptService;
import org.xwiki.template.internal.macro.TemplateMacro;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.TestNoScriptMacro;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.api.Object;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Page Test for {@code ExtensionCode.ExtensionSheet}.
 *
 * @version $Id$
 * @since 15.10.9
 * @since 16.3.0
 */
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@HTML50ComponentList
@XWikiSyntax21ComponentList
@ComponentList({
    AsyncMacro.class,
    ContextMacroDocument.class,
    ContextMacro.class,
    DefaultBlockAsyncRenderer.class,
    DefaultBoxMacro.class,
    DefaultGroovyConfiguration.class,
    DefaultLoggerManager.class,
    DefaultMacroWikiContentSourceFactory.class,
    MacroContentSourceReferenceConverter.class,
    ScriptMacroContentWikiSourceFactory.class,
    DefaultObservationManager.class,
    DefaultTocEntriesResolver.class,
    DefaultTocTreeBuilderFactory.class,
    GroovyMacro.class,
    GroovyScriptEngineFactory.class,
    LoggingScriptService.class,
    PermissionCheckerListener.class,
    TestNoScriptMacro.class,
    TocMacro.class,
    InfoMessageMacro.class,
    WarningMessageMacro.class,
    TemplateMacro.class,
    TranslationMacro.class,
})
@WCAG
class ExtensionSheetPageTest extends PageTest
{
    private static final String WIKI_NAME = "xwiki";

    private static final DocumentReference EXTENSION_SHEET =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionSheet");

    private static final DocumentReference EXTENSION_CLASS =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionClass");

    private static final DocumentReference EXTENSION_DEPENDENCY_CLASS =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionDependencyClass");

    private static final DocumentReference EXTENSION_VERSION_CLASS =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionVersionClass");

    private static final DocumentReference EXTENSION_AUTHORS_DISPLAYER =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionAuthorsDisplayer");

    private static final DocumentReference EXTENSION_PROXY_CLASS =
        new DocumentReference(WIKI_NAME, "ExtensionCode", "ExtensionProxyClass");

    private static final DocumentReference TEST_PAGE =
        new DocumentReference(WIKI_NAME, "Test", "TestDocument");

    private XWikiDocument testPageDocument;

    private XWikiDocument extensionSheetDocument;

    private String testString;

    private RepositoryScriptService repositoryScriptService;

    @MockComponent
    @Named("groovy")
    private MacroPermissionPolicy groovyMacroPermissionPolicy;

    @MockComponent
    private EditorManager editorManager;

    @MockComponent
    private EditConfiguration editConfiguration;

    @BeforeEach
    void setUp() throws Exception
    {
        this.xwiki.initializeMandatoryDocuments(this.context);
        loadPage(EXTENSION_AUTHORS_DISPLAYER);
        loadPage(EXTENSION_DEPENDENCY_CLASS);
        loadPage(EXTENSION_VERSION_CLASS);
        loadPage(EXTENSION_CLASS);
        loadPage(EXTENSION_SHEET);

        this.testString = "]]}}}{{async}}{{velocity}}{{noscript /}}{{/velocity}}{{/async}}";
        String groovyTestString = """
                {{async}}
                {{groovy}}
                services.logging.getLogger("Groovy").error("SHOULD NOT BE CALLED!")
                {{/groovy}}
                {{/async}}
            """;

        this.extensionSheetDocument = this.xwiki.getDocument(EXTENSION_SHEET, this.context);

        this.testPageDocument = this.xwiki.getDocument(TEST_PAGE, this.context);
        this.testPageDocument.setTitle("Extension Test");
        BaseObject extensionObject =
            this.testPageDocument.newXObject(EXTENSION_CLASS, this.context);
        extensionObject.setStringValue("id", this.testString);
        extensionObject.setStringValue("name", this.testString);
        extensionObject.setStringValue("description", groovyTestString);
        extensionObject.setStringValue("summary", this.testString);
        extensionObject.setStringValue("icon", this.testString);
        extensionObject.setStringValue("type", this.testString);
        extensionObject.setStringValue("category", this.testString);
        extensionObject.setStringValue("installedCount", this.testString);
        extensionObject.setStringValue("licenseName", this.testString);
        extensionObject.setStringValue("issueManagementURL", this.testString);
        extensionObject.setStringValue("installation", groovyTestString);
        extensionObject.setStringValue("lastVersion", this.testString);
        extensionObject.setStringListValue("authors", List.of(this.testString));

        BaseObject extensionVersionObject = this.testPageDocument.newXObject(EXTENSION_VERSION_CLASS, this.context);
        extensionVersionObject.setStringValue("version", this.testString);
        extensionVersionObject.setStringValue("notes", groovyTestString);

        BaseObject extensionDependencyObject =
            this.testPageDocument.newXObject(EXTENSION_DEPENDENCY_CLASS, this.context);
        extensionDependencyObject.setStringValue("extensionVersion", this.testString);
        extensionDependencyObject.setStringValue("id", this.testString);
        extensionDependencyObject.setStringValue("constraint", this.testString);

        // Mock the database.
        Query query = mock(Query.class);
        QueryManagerScriptService queryManagerScriptService =
            this.componentManager.registerMockComponent(ScriptService.class, "query", QueryManagerScriptService.class,
                false);
        when(queryManagerScriptService.xwql(any())).thenReturn(query);
        when(query.bindValue(any(), any())).thenReturn(query);
        when(query.execute()).thenReturn(List.of());

        // Mock restricted contexts.
        when(this.groovyMacroPermissionPolicy.hasPermission(any(), any())).thenAnswer(i ->
            !((MacroTransformationContext) i.getArgument(1)).getTransformationContext().isRestricted());

        // Mock repository script service
        this.repositoryScriptService =
            this.componentManager.registerMockComponent(ScriptService.class, "repository",
                RepositoryScriptService.class, false);
        when(this.repositoryScriptService.getVersionObject(any(), any())).thenReturn(new Object(extensionVersionObject,
            null));
        when(this.repositoryScriptService.isManualDownloadAllowed()).thenReturn(true);
        when(this.repositoryScriptService.isDownloadAllowed(any(), any())).thenReturn(true);
    }

    @Test
    void checkPageRendersProperly() throws Exception
    {
        this.context.setDoc(this.testPageDocument);
        // The only expectation is to not get any error log due to macro executions.
        Document document = renderHTMLPage(this.extensionSheetDocument);
        assertEquals(12, StringUtils.countMatches(document.text(), this.testString));
    }

    @Test
    void checkProxyExtensionEscaping() throws Exception
    {
        // Set $hasEdit = true so the proxy extension info block is rendered
        registerVelocityTool("hasEdit", true);

        // Load the proxy class definition so it can be used to create objects
        loadPage(EXTENSION_PROXY_CLASS);

        // Add a proxy extension object with potentially content that can cause escaping issues.
        BaseObject proxyObject = this.testPageDocument.newXObject(EXTENSION_PROXY_CLASS, this.context);
        // testString contains ]] and wiki macros that would break link syntax if not escaped
        proxyObject.setStringValue("repositoryId", this.testString);
        // The ]] in this value would close the link early if repositoryURI is not escaped,
        // causing "MARKER" to be injected as wiki text
        proxyObject.setStringValue("repositoryURI", "http://example.com]]MARKER");

        this.context.setDoc(this.testPageDocument);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        assertEquals("repository.extension.sheet.imported %s".formatted(this.testString),
            document.select("span.infomessage").text());
        assertEquals("http://example.com]]MARKER", document.select("span.infomessage a").attr("href"));
    }

    /**
     * The description and the installation instructions are executed in a restricted context, which their value must
     * not be able to close.
     */
    @Test
    void descriptionAndInstallationCannotLeaveTheRestrictedContext() throws Exception
    {
        BaseObject extensionObject = this.testPageDocument.getXObject(EXTENSION_CLASS);
        String closingValue = """
            {{/context}}

            DISPLAYED

            {{async}}{{groovy}}println("%s"){{/groovy}}{{/async}}""";
        extensionObject.setLargeStringValue("description", closingValue.formatted("DESCRIPTION_EXECUTED"));
        extensionObject.setLargeStringValue("installation", closingValue.formatted("INSTALLATION_EXECUTED"));

        this.context.setDoc(this.testPageDocument);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        String text = document.text();
        assertFalse(text.contains("DESCRIPTION_EXECUTED"), text);
        assertFalse(text.contains("INSTALLATION_EXECUTED"), text);
        // The rest of the values is displayed.
        assertEquals(2, StringUtils.countMatches(text, "DISPLAYED"), text);
    }

    /**
     * An old revision of an extension page holds the version and dependency objects of all its versions, while the
     * current version storage may not know its last version anymore: only the dependencies of the last version of the
     * displayed revision are listed, and its release notes are displayed from its own version objects.
     */
    @Test
    void oldRevisionWithVersionsUnknownToTheCurrentStorage() throws Exception
    {
        XWikiDocument oldRevision =
            this.xwiki.getDocument(new DocumentReference(WIKI_NAME, "Test", "OldRevision"), this.context);
        BaseObject extensionObject = oldRevision.newXObject(EXTENSION_CLASS, this.context);
        extensionObject.setStringValue("id", "org.example:extension");
        extensionObject.setStringValue("name", "Extension");
        extensionObject.setStringValue("lastVersion", "2.0");
        for (String version : List.of("1.0", "2.0")) {
            BaseObject versionObject = oldRevision.newXObject(EXTENSION_VERSION_CLASS, this.context);
            versionObject.setStringValue("version", version);
            versionObject.setStringValue("notes", "Notes of version " + version);
            BaseObject dependencyObject = oldRevision.newXObject(EXTENSION_DEPENDENCY_CLASS, this.context);
            dependencyObject.setStringValue("extensionVersion", version);
            dependencyObject.setStringValue("id", "org.example:dependency-of-" + version);
            dependencyObject.setStringValue("constraint", version);
        }
        when(this.repositoryScriptService.getVersionObject(any(), any())).thenReturn(null);

        this.context.setDoc(oldRevision);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        List<String> listItems = document.select("li").eachText();
        assertTrue(listItems.contains("org.example:dependency-of-2.0 2.0"), listItems::toString);
        assertTrue(listItems.stream().noneMatch(item -> item.contains("dependency-of-1.0")), listItems::toString);
        assertTrue(document.text().contains("Notes of version 2.0"), document::text);
    }

    /**
     * An extension published by entering a download URL on its page: the download is offered only when the repository
     * allows it, and otherwise the page says why the extension isn't installable.
     */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void manuallyPublishedDownload(boolean downloadAllowed) throws Exception
    {
        XWikiDocument extensionDocument =
            this.xwiki.getDocument(new DocumentReference(WIKI_NAME, "Test", "ManualExtension"), this.context);
        BaseObject extensionObject = extensionDocument.newXObject(EXTENSION_CLASS, this.context);
        extensionObject.setStringValue("id", "org.example:extension");
        extensionObject.setStringValue("name", "Extension");
        extensionObject.setStringValue("type", "xar");
        extensionObject.setStringValue("lastVersion", "1.0");
        extensionObject.setIntValue("validExtension", downloadAllowed ? 1 : 0);
        BaseObject versionObject = extensionDocument.newXObject(EXTENSION_VERSION_CLASS, this.context);
        versionObject.setStringValue("version", "1.0");
        versionObject.setStringValue("download", "https://example.org/extension-1.0.xar");
        when(this.repositoryScriptService.getVersionObject(any(), any())).thenReturn(new Object(versionObject,
            null));
        when(this.repositoryScriptService.isDownloadAllowed("org.example:extension", "1.0"))
            .thenReturn(downloadAllowed);

        this.context.setDoc(extensionDocument);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        assertEquals(downloadAllowed,
            !document.select("a[href='https://example.org/extension-1.0.xar']").isEmpty(), document::html);
        String notInstallableReason = "repository.extension.sheet.notInstallableManualDownload";
        assertEquals(!downloadAllowed, document.text().contains(notInstallableReason), document::text);
    }

    /**
     * An extension published by attaching its file to its page, under the name {@code <id>-<version>.<type>}: the
     * download is offered only when the repository allows it, and otherwise the page says why the extension isn't
     * installable.
     */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void attachedDownload(boolean downloadAllowed) throws Exception
    {
        XWikiDocument extensionDocument =
            this.xwiki.getDocument(new DocumentReference(WIKI_NAME, "Test", "AttachedExtension"), this.context);
        BaseObject extensionObject = extensionDocument.newXObject(EXTENSION_CLASS, this.context);
        extensionObject.setStringValue("id", "org.example:extension");
        extensionObject.setStringValue("name", "Extension");
        extensionObject.setStringValue("type", "xar");
        extensionObject.setStringValue("lastVersion", "1.0");
        extensionObject.setIntValue("validExtension", downloadAllowed ? 1 : 0);
        BaseObject versionObject = extensionDocument.newXObject(EXTENSION_VERSION_CLASS, this.context);
        versionObject.setStringValue("version", "1.0");
        extensionDocument.setAttachment("org.example:extension-1.0.xar", new ByteArrayInputStream(new byte[] { 1 }),
            this.context);
        when(this.repositoryScriptService.getVersionObject(any(), any())).thenReturn(new Object(versionObject,
            null));
        when(this.repositoryScriptService.isDownloadAllowed("org.example:extension", "1.0"))
            .thenReturn(downloadAllowed);

        this.context.setDoc(extensionDocument);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        assertEquals(downloadAllowed,
            !document.select("a[href*='extension-1.0.xar']").isEmpty(), document::html);
        String notInstallableReason = "repository.extension.sheet.notInstallableManualDownload";
        assertEquals(!downloadAllowed, document.text().contains(notInstallableReason), document::text);
    }

    /**
     * When editing an extension, a form is displayed for each version stored on the extension page, unless the
     * repository doesn't accept the manually published downloads.
     */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void editVersions(boolean manualDownloadAllowed) throws Exception
    {
        when(this.repositoryScriptService.isManualDownloadAllowed()).thenReturn(manualDownloadAllowed);
        XWikiDocument extensionDocument =
            this.xwiki.getDocument(new DocumentReference(WIKI_NAME, "Test", "EditedExtension"), this.context);
        BaseObject extensionObject = extensionDocument.newXObject(EXTENSION_CLASS, this.context);
        extensionObject.setStringValue("id", "org.example:extension");
        extensionObject.setStringValue("name", "Extension");
        for (String version : List.of("1.0", "2.0")) {
            BaseObject versionObject = extensionDocument.newXObject(EXTENSION_VERSION_CLASS, this.context);
            versionObject.setStringValue("version", version);
            versionObject.setLargeStringValue("download", "https://example.org/extension-%s.xar".formatted(version));
        }
        // Mock the text area editor, which displays a block element like the real ones.
        Editor<SyntaxContent> editor = mock();
        when(this.editorManager.<SyntaxContent>getDefaultEditor(eq(SyntaxContent.class), any())).thenReturn(editor);
        when(editor.render(any(), any())).thenAnswer(invocation -> {
            SyntaxContent content = invocation.getArgument(0);
            Map<String, java.lang.Object> parameters = invocation.getArgument(1);
            return "<div>\n<textarea name=\"%s\" aria-label=\"%s\">%s</textarea>\n</div>"
                .formatted(parameters.get("name"), parameters.get("aria-label"), content.getContent());
        });

        this.context.setAction("edit");
        this.context.setDoc(extensionDocument);
        Document document = renderHTMLPage(this.extensionSheetDocument);

        assertEquals(!manualDownloadAllowed,
            document.text().contains("repository.extension.sheet.manualDownloadsNotAccepted"), document::text);
        if (!manualDownloadAllowed) {
            assertTrue(document.select("[name^='ExtensionCode.ExtensionVersionClass_']").isEmpty(), document::html);
            return;
        }

        List<String> versions = List.of("1.0", "2.0");
        for (int i = 0; i < versions.size(); ++i) {
            String prefix = "ExtensionCode.ExtensionVersionClass_%s_".formatted(i);
            for (String property : List.of("notes", "download", "id", "version", "features", "repositories")) {
                assertFalse(document.getElementsByAttributeValue("name", prefix + property).isEmpty(),
                    () -> "Missing field [%s%s] in %s".formatted(prefix, property, document.html()));
            }
            assertEquals(versions.get(i), document.getElementsByAttributeValue("name", prefix + "version").val());
            assertEquals("https://example.org/extension-%s.xar".formatted(versions.get(i)),
                document.getElementsByAttributeValue("name", prefix + "download").val());
        }
    }
}
