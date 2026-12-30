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
package org.xwiki.flamingo.skin;

import java.io.File;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.xwiki.environment.Environment;
import org.xwiki.model.internal.reference.FSPathStringEntityReferenceSerializer;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.syntax.SyntaxType;
import org.xwiki.skin.Skin;
import org.xwiki.template.TemplateManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.uiextension.UIExtension;
import org.xwiki.uiextension.UIExtensionManager;
import org.xwiki.uiextension.internal.UIExtensionRenderer;
import org.xwiki.uiextension.script.UIExtensionScriptService;
import org.xwiki.url.URLConfiguration;
import org.xwiki.url.filesystem.FilesystemExportContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.debug.DebugConfiguration;
import com.xpn.xwiki.internal.model.DefaultLegacySpaceResolver;
import com.xpn.xwiki.internal.skin.EnvironmentSkinResource;
import com.xpn.xwiki.internal.skin.InternalSkinManager;
import com.xpn.xwiki.internal.web.LegacyAction;
import com.xpn.xwiki.web.ExportURLFactory;
import com.xpn.xwiki.web.SkinAction;
import com.xpn.xwiki.web.XWikiURLFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Test the {@code javascript.vm} template of the Flamingo skin.
 *
 * @version $Id$
 */
@WCAG
@ComponentList({
    UIExtensionScriptService.class,
    FSPathStringEntityReferenceSerializer.class,
    DefaultLegacySpaceResolver.class
})
@ExtendWith(XWikiTempDirExtension.class)
class JavascriptPageTest extends PageTest
{
    private static final Path TEMPLATE = Path.of("src/main/resources/flamingo/javascript.vm");

    // Required by $xwiki.getSkinFile.
    @MockComponent
    private DebugConfiguration debugConfiguration;

    @MockComponent
    private UIExtensionManager uiExtensionManager;

    @MockComponent
    private UIExtensionRenderer uiExtensionRenderer;

    @Mock
    private Skin skin;

    @XWikiTempDir
    private File exportDir;

    @Test
    void docSyntax() throws Exception
    {
        String syntaxType = "my\"syntax";
        XWikiDocument document =
            this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context).clone();
        document.setSyntax(new Syntax(new SyntaxType(syntaxType, syntaxType), "1"));
        this.context.setDoc(document);

        String result = renderTemplate();
        assertTrue(result.contains("XWiki.docsyntax = \"my\\\"syntax\\/1\";"), result);
    }

    @Test
    void requireJSModulesInHTMLExport() throws Exception
    {
        setUpHTMLExport();

        Map<String, String> requestedFiles = getFilesRequestedByRequireJS(renderTemplate());

        assertTrue(requestedFiles.keySet().containsAll(List.of("xwiki-meta", "xwiki-events-bridge", "xwiki-selectize")),
            requestedFiles.toString());
        assertNoDuplicatedSuffix(requestedFiles);
    }

    /**
     * The {@code scriptaculous-accordion} module, used by the Panels application, is a file of the skin declared by a
     * UI extension.
     */
    @Test
    void requireJSModuleFromUIExtensionInHTMLExport() throws Exception
    {
        setUpHTMLExport();
        String module = "scriptaculous-accordion";
        String path = this.xwiki.getSkinFile("js/xwiki/accordion/accordion.js", this.context);
        UIExtension uiExtension = mock(UIExtension.class);
        when(uiExtension.getParameters()).thenReturn(Map.of("id", module, "path", path));
        when(this.uiExtensionManager.get("org.xwiki.platform.requirejs.module")).thenReturn(List.of(uiExtension));

        Map<String, String> requestedFiles = getFilesRequestedByRequireJS(renderTemplate());

        assertTrue(requestedFiles.containsKey(module), requestedFiles.toString());
        // The modules declared by the template itself have their own test.
        assertNoDuplicatedSuffix(Map.of(module, requestedFiles.get(module)));
    }

    /**
     * In the wiki, the URLs of the skin files have a query string and RequireJS uses them as they are.
     */
    @Test
    void requireJSModulesInWiki() throws Exception
    {
        XWikiURLFactory wikiURLFactory = this.context.getURLFactory();
        setUpHTMLExport();
        // Keep the skin set up for the export, but with the URLs of the wiki.
        this.context.setURLFactory(wikiURLFactory);
        String module = "scriptaculous-accordion";
        String path = this.xwiki.getSkinFile("js/xwiki/accordion/accordion.js", this.context);
        UIExtension uiExtension = mock(UIExtension.class);
        when(uiExtension.getParameters()).thenReturn(Map.of("id", module, "path", path));
        when(this.uiExtensionManager.get("org.xwiki.platform.requirejs.module")).thenReturn(List.of(uiExtension));

        String config = StringUtils.substringBetween(renderTemplate(), "require.config(", ");\n");
        JsonNode paths = new ObjectMapper().readTree(config).get("paths");

        assertTrue(path.contains("accordion.js?"), path);
        assertEquals(path, paths.path(module).asText());
        assertEquals(this.xwiki.getSkinFile("js/xwiki/meta.js", this.context), paths.path("xwiki-meta").asText());
    }

    private void setUpHTMLExport() throws Exception
    {
        this.context.setDoc(this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context));

        // Resolve the JavaScript files from the skin, as in a wiki, so that their URLs are created with the parameters
        // that the export can drop.
        doReturn("19.0.0").when(this.xwiki).getVersion();
        Environment environment = this.componentManager.getInstance(Environment.class);
        URLConfiguration urlConfiguration = this.componentManager.getInstance(URLConfiguration.class);
        when(this.skin.getId()).thenReturn("flamingo");
        when(this.skin.getResource(endsWith(".js"))).thenAnswer(invocation -> {
            String fileName = invocation.getArgument(0);
            return new EnvironmentSkinResource("/skins/flamingo/" + fileName, fileName, this.skin, environment,
                () -> this.context, urlConfiguration);
        });
        InternalSkinManager skinManager = this.componentManager.registerMockComponent(InternalSkinManager.class);
        when(skinManager.getCurrentSkin(true)).thenReturn(this.skin);

        // The export writes the skin files containing Velocity code by calling the skin action, which has nothing to
        // render here.
        this.componentManager.registerComponent(LegacyAction.class, "skin", mock(SkinAction.class));
        ExportURLFactory urlFactory = new ExportURLFactory();
        urlFactory.init(List.of(), this.exportDir, new FilesystemExportContext(), this.context);
        this.context.setURLFactory(urlFactory);
    }

    private String renderTemplate() throws Exception
    {
        TemplateManager templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);
        StringWriter writer = new StringWriter();
        templateManager.render(templateManager.createStringTemplate("javascript.vm",
            Files.readString(TEMPLATE, StandardCharsets.UTF_8), (DocumentReference) null, (DocumentReference) null),
            writer);

        return writer.toString();
    }

    /**
     * @return the file requested by RequireJS for each module: RequireJS adds {@code .js} to the configured path, unless
     *     the path contains a query string
     */
    private Map<String, String> getFilesRequestedByRequireJS(String html) throws Exception
    {
        String config = StringUtils.substringBetween(html, "require.config(", ");\n");
        Map<String, String> requestedFiles = new TreeMap<>();
        new ObjectMapper().readTree(config).get("paths").properties().forEach(entry -> {
            String path = entry.getValue().asText();
            requestedFiles.put(entry.getKey(),
                path.contains("?") ? StringUtils.substringBefore(path, "?") : path + ".js");
        });
        return requestedFiles;
    }

    private void assertNoDuplicatedSuffix(Map<String, String> requestedFiles)
    {
        Map<String, String> missingFiles = new TreeMap<>(requestedFiles);
        missingFiles.values().removeIf(file -> !file.endsWith(".js.js"));
        assertEquals(Map.of(), missingFiles,
            "In a page exported to HTML, RequireJS requests files that don't exist for these modules");
    }
}
