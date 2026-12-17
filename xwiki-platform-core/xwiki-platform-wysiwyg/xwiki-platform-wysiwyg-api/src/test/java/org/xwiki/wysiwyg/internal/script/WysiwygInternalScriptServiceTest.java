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
package org.xwiki.wysiwyg.internal.script;

import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.platform.security.requiredrights.RequiredRight;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalysisResult;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.platform.security.requiredrights.RequiredRightsException;
import org.xwiki.rendering.block.MacroBlock;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWikiContext;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WysiwygInternalScriptService}.
 *
 * @version $Id$
 */
@ComponentTest
class WysiwygInternalScriptServiceTest
{
    private static final DocumentReference DOCUMENT_REFERENCE = new DocumentReference("xwiki", "Sandbox", "MyPage");

    private static final DocumentReference USER_REFERENCE = new DocumentReference("xwiki", "XWiki", "Alice");

    private static final MacroId GROOVY_MACRO_ID = new MacroId("groovy");

    @InjectMockComponents
    private WysiwygInternalScriptService scriptService;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    @Named("context")
    private Provider<ComponentManager> contextComponentManagerProvider;

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private AuthorizationManager authorizationManager;

    @MockComponent
    private RequiredRightAnalyzer<MacroBlock> macroBlockRequiredRightAnalyzer;

    @BeforeEach
    void beforeEach()
    {
        when(this.contextComponentManagerProvider.get()).thenReturn(this.componentManager);
        XWikiContext xcontext = mock();
        when(xcontext.getUserReference()).thenReturn(USER_REFERENCE);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
    }

    @Test
    void canInsertMacroWithoutDocument()
    {
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, null));
        assertTrue(this.scriptService.canInsertMacro(null, DOCUMENT_REFERENCE));
        verifyNoInteractions(this.macroBlockRequiredRightAnalyzer);
    }

    @Test
    void canInsertMacro() throws Exception
    {
        // Programming right is checked on the farm, so without an entity reference.
        mockMacroAnalysis(RequiredRight.PROGRAM);
        assertFalse(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
        when(this.authorizationManager.hasAccess(Right.PROGRAM, USER_REFERENCE, null)).thenReturn(true);
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));

        // Script right is checked on the edited document.
        mockMacroAnalysis(RequiredRight.SCRIPT);
        assertFalse(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
        when(this.authorizationManager.hasAccess(Right.SCRIPT, USER_REFERENCE, DOCUMENT_REFERENCE)).thenReturn(true);
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    @Test
    void canInsertMacroIgnoresManualReviewRights() throws Exception
    {
        mockMacroAnalysis(RequiredRight.MAYBE_PROGRAM);
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    @Test
    void canInsertMacroWhenRequiredRightsAreUnknown() throws Exception
    {
        when(this.macroBlockRequiredRightAnalyzer.analyze(any()))
            .thenThrow(new RequiredRightsException("Analysis failed", null));
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));

        this.componentManager.unregisterComponent(
            new DefaultParameterizedType(null, RequiredRightAnalyzer.class, MacroBlock.class), "default");
        assertTrue(this.scriptService.canInsertMacro(GROOVY_MACRO_ID, DOCUMENT_REFERENCE));
    }

    private void mockMacroAnalysis(RequiredRight requiredRight) throws RequiredRightsException
    {
        RequiredRightAnalysisResult result = mock();
        when(result.getRequiredRights()).thenReturn(List.of(requiredRight));
        // The analyzed macro call has no parameters and an empty content.
        when(this.macroBlockRequiredRightAnalyzer.analyze(argThat(macroBlock -> macroBlock != null
            && GROOVY_MACRO_ID.getId().equals(macroBlock.getId()) && macroBlock.getParameters().isEmpty()
            && "".equals(macroBlock.getContent())))).thenReturn(List.of(result));
    }
}
