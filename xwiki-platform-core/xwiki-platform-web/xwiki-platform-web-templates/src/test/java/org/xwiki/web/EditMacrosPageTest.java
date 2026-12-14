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
package org.xwiki.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.inject.Named;
import javax.script.ScriptContext;

import jakarta.servlet.http.HttpSession;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.xwiki.container.Container;
import org.xwiki.container.servlet.ServletSession;
import org.xwiki.csrf.script.CSRFTokenScriptService;
import org.xwiki.icon.IconManagerScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.validation.edit.EditConfirmationChecker;
import org.xwiki.model.validation.edit.EditConfirmationCheckerResult;
import org.xwiki.model.validation.edit.EditConfirmationScriptService;
import org.xwiki.model.validation.edit.internal.DefaultEditConfirmationCheckersManager;
import org.xwiki.model.validation.internal.ReplaceCharacterEntityNameValidationConfiguration;
import org.xwiki.model.validation.internal.SlugEntityNameValidationConfiguration;
import org.xwiki.model.validation.script.ModelValidationScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.block.GroupBlock;
import org.xwiki.rendering.block.WordBlock;
import org.xwiki.rendering.internal.configuration.DefaultExtendedRenderingConfiguration;
import org.xwiki.rendering.internal.configuration.RenderingConfigClassDocumentConfigurationSource;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.script.ScriptContextManager;
import org.xwiki.script.service.ScriptService;
import org.xwiki.template.internal.macro.TemplateMacro;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Test the {@code edit_macros.vm} template.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@ComponentList({
    TemplateMacro.class,
    EditConfirmationScriptService.class,
    DefaultEditConfirmationCheckersManager.class,
    ModelValidationScriptService.class,
    // Start - Required in addition of RenderingScriptServiceComponentList
    DefaultExtendedRenderingConfiguration.class,
    RenderingConfigClassDocumentConfigurationSource.class,
    // End - Required in additional of RenderingScriptServiceComponentList
})
@WCAG
class EditMacrosPageTest extends PageTest
{
    @MockComponent
    private ReplaceCharacterEntityNameValidationConfiguration replaceCharacterEntityNameValidationConfiguration;

    @MockComponent
    private SlugEntityNameValidationConfiguration slugEntityNameValidationConfiguration;

    @MockComponent(classToMock = IconManagerScriptService.class)
    @Named("icon")
    private ScriptService iconManagerScriptService;

    @MockComponent(classToMock = CSRFTokenScriptService.class)
    @Named("csrf")
    private ScriptService csrfScriptService;

    @MockComponent
    private Container container;

    @Mock
    private HttpSession httpSession;

    @BeforeEach
    void setUp()
    {
        when(this.container.getSession()).thenReturn(new ServletSession(this.httpSession));
        when(((IconManagerScriptService)this.iconManagerScriptService).renderHTML(any(String.class)))
            .then(invocationOnMock -> { return invocationOnMock.getArgument(0) + "Icon";});
    }

    @Test
    void allChecksPassing() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "testChecker",
            (EditConfirmationChecker) Optional::empty);

        document.getRenderedContent(this.context);
        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        assertNull(scriptContext.getAttribute("editConfirmation"));
    }

    @Test
    void oneWarningCheck() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "testChecker",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Warning")), Map.of("id", "warning1")), false)));
        document.getRenderedContent(this.context);
        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        Map<String, String> editConfirmation = (Map<String, String>) scriptContext.getAttribute("editConfirmation");
        assertEquals("warning", editConfirmation.get("title"));
        Document message = Jsoup.parse(editConfirmation.get("message"));
        assertEquals("warningIcon warning " 
            + "platform.core.editConfirmation.warnings", message.selectFirst(".warningmessage").text());
        assertEquals("Warning", message.selectFirst("#warning1").text());
        assertEquals("cancel", editConfirmation.get("reject"));
        assertEquals("forcelock", editConfirmation.get("confirm"));
    }

    @Test
    void twoWarningsTwoErrorsCheck() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "warningChecker1",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Warning 1")), Map.of("id", "warning1")), false)));
        this.componentManager.registerComponent(EditConfirmationChecker.class, "warningChecker2",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Warning 2")), Map.of("id", "warning2")), false)));
        this.componentManager.registerComponent(EditConfirmationChecker.class, "errorChecker1",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Error 1")), Map.of("id", "error1")), true)));
        this.componentManager.registerComponent(EditConfirmationChecker.class, "errorChecker2",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Error 2")), Map.of("id", "error2")), true)));
        document.getRenderedContent(this.context);
        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        Map<String, String> editConfirmation = (Map<String, String>) scriptContext.getAttribute("editConfirmation");
        assertEquals("error", editConfirmation.get("title"));
        Document message = Jsoup.parse(editConfirmation.get("message"));
        // This test is not to test the structure, but to verify the order in which the text are displayed.
        assertEquals("exclamationIcon error " 
            + "platform.core.editConfirmation.errors Error 1 Error 2 platform.core.editConfirmation"
            + ".additionalWarnings Warning 1 Warning 2", message.text());
        assertEquals("cancel", editConfirmation.get("reject"));
        assertNull(editConfirmation.get("confirm"));
    }

    @Test
    void oneWarningEditForcedInSession() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "warningChecker1",
            (EditConfirmationChecker) () -> Optional.of(
                new EditConfirmationCheckerResult(new WordBlock("Warning 1"), false, true)));

        when(this.httpSession.getAttribute("force_edit_xwiki:Space.Page_forced_warningChecker1")).thenReturn(true);
        
        this.request.put("force", "true");
        document.getRenderedContent(this.context);
        this.request.put("force", "");
        document.getRenderedContent(this.context);

        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        assertNull(scriptContext.getAttribute("editConfirmation"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void oneWarningEditForcedInRequest(boolean validToken) throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "warningChecker1",
            (EditConfirmationChecker) () -> Optional.of(
                new EditConfirmationCheckerResult(new WordBlock("Warning 1"), false, true)));

        String forceToken = "forceToken";
        this.request.put("force_token", forceToken);
        when(((CSRFTokenScriptService) this.csrfScriptService).isTokenValid(forceToken)).thenReturn(validToken);

        this.request.put("force", "true");
        document.getRenderedContent(this.context);

        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        if (validToken) {
            assertNull(scriptContext.getAttribute("editConfirmation"));
        } else {
            Map<?, ?> editConfirmation = (Map<?, ?>) scriptContext.getAttribute("editConfirmation");
            assertEquals("warning", editConfirmation.get("title"));
        }
    }

    @Test
    void oneErrorEditForced() throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setContent("{{template name=\"edit_macros.vm\" output='false'/}}\n"
            + "{{velocity}}#getEditConfirmation(){{/velocity}}"
        );
        document.setSyntax(Syntax.XWIKI_2_1);
        this.context.setDoc(document);
        this.componentManager.registerComponent(EditConfirmationChecker.class, "errorChecker",
            (EditConfirmationChecker) () -> Optional.of(new EditConfirmationCheckerResult(
                new GroupBlock(List.of(new WordBlock("Error")), Map.of("id", "error1")), true)));

        when(this.httpSession.getAttribute("force_edit_xwiki:Space.Page_forced_errorChecker")).thenReturn(true);
        
        this.request.put("force", "true");
        document.getRenderedContent(this.context);
        this.request.put("force", "");
        document.getRenderedContent(this.context);
        
        ScriptContext scriptContext =
            this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class).getScriptContext();
        Map<String, String> editConfirmation = (Map<String, String>) scriptContext.getAttribute("editConfirmation");
        assertEquals("error", editConfirmation.get("title"));
        Document message = Jsoup.parse(editConfirmation.get("message"));
        assertEquals("exclamationIcon error platform.core.editConfirmation.errors", message.selectFirst(".errormessage").text());
        assertEquals("Error", message.selectFirst("#error1").text());
        assertEquals("cancel", editConfirmation.get("reject"));
        assertNull(editConfirmation.get("confirm"));
    }
}
