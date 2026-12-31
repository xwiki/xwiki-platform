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
package com.xpn.xwiki.web;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.job.event.status.JobProgressManager;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.classes.PropertyClass;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.component.XWikiDocumentFilterUtilsComponentList;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link PropAddAction}.
 *
 * @version $Id$
 */
@XWikiDocumentFilterUtilsComponentList
@OldcoreTest
class PropAddActionTest
{
    private static final DocumentReference CLASS_REFERENCE = new DocumentReference("xwiki", "Space", "MyClass");

    @InjectMockComponents
    private PropAddAction action;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private CSRFToken csrf;

    @MockComponent
    private ContextualLocalizationManager localization;

    @MockComponent
    private JobProgressManager progress;

    private XWikiContext context;

    private final StringWriter responseContent = new StringWriter();

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.context = this.oldcore.getXWikiContext();
        XWikiDocument document = new XWikiDocument(CLASS_REFERENCE);
        document.getXClass().addTextField("color", "Color", 30);
        this.oldcore.getSpyXWiki().saveDocument(document, this.context);

        when(this.csrf.isTokenValid("token")).thenReturn(true);
        when(this.localization.getTranslation(any(), eq(Syntax.PLAIN_1_0), any())).thenAnswer(
            invocation -> invocation.getArgument(0));
        XWikiResponse response = mock(XWikiResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(this.responseContent));
        this.context.setResponse(response);

        // The action redirects to the class editor after saving.
        XWikiURLFactory urlFactory = mock(XWikiURLFactory.class);
        when(urlFactory.getURL(any(), any())).thenReturn("/edit/Space/MyClass?editor=class");
        this.context.setURLFactory(urlFactory);
    }

    @Test
    void addAndSave() throws Exception
    {
        assertFalse(add("size", "Number", Map.of()));

        assertEquals(List.of("color", "size"), getSavedProperties());
    }

    @Test
    void addWithoutSaving() throws Exception
    {
        assertTrue(add("size", "Number", Map.of("save", new String[] {"false"},
            "addedProperties", new String[] {"notes:String"})));

        assertEquals("editclass", this.action.render(this.context));
        // The template displays the property from the context document.
        assertEquals("Number", ((PropertyClass) this.context.getDoc().getXClass().get("size")).getClassType());
        assertEquals(List.of("color"), getSavedProperties());
    }

    @Test
    void replaceDeletedPropertyWithoutSaving() throws Exception
    {
        assertTrue(add("color", "Number", Map.of("save", new String[] {"false"},
            "deletedProperties", new String[] {"color"})));

        assertEquals("Number", ((PropertyClass) this.context.getDoc().getXClass().get("color")).getClassType());
        assertEquals("String",
            ((PropertyClass) getSavedDocument().getXClass().get("color")).getClassType());
    }

    @Test
    void rejectNameOfUnsavedProperty() throws Exception
    {
        assertFalse(add("notes", "Number", Map.of("save", new String[] {"false"},
            "addedProperties", new String[] {"notes:String"})));

        assertBadRequest("action.addClassProperty.error.alreadyExists");
    }

    @Test
    void rejectWhenUnsavedPropertyWasSavedInTheMeantime() throws Exception
    {
        assertFalse(add("size", "Number", Map.of("save", new String[] {"false"},
            "addedProperties", new String[] {"color:String"})));

        assertBadRequest("action.addClassProperty.error.alreadyExists");
    }

    @Test
    void rejectWhenUnsavedPropertyHasInvalidName() throws Exception
    {
        assertFalse(add("size", "Number", Map.of("save", new String[] {"false"},
            "addedProperties", new String[] {"a b:String"})));

        assertBadRequest("action.addClassProperty.error.invalidName");
    }

    @Test
    void rejectUnknownTypeWithoutSaving() throws Exception
    {
        assertFalse(add("size", "Unknown", Map.of("save", new String[] {"false"})));

        assertBadRequest("core.editors.object.badParameters");
    }

    private void assertBadRequest(String message) throws Exception
    {
        verify(this.context.getResponse()).setStatus(400);
        assertEquals(message, this.responseContent.toString());
        assertEquals(List.of("color"), getSavedProperties());
    }

    private boolean add(String name, String type, Map<String, String[]> parameters) throws Exception
    {
        Map<String, String[]> allParameters = new HashMap<>(parameters);
        allParameters.put("propname", new String[] {name});
        allParameters.put("proptype", new String[] {type});
        allParameters.put("form_token", new String[] {"token"});
        this.context.setRequest(new XWikiServletRequestStub.Builder().setRequestParameters(allParameters).build());
        PropAddForm form = new PropAddForm();
        form.reset(this.context.getRequest());
        this.context.setForm(form);
        this.context.setDoc(getSavedDocument());
        return this.action.action(this.context);
    }

    private XWikiDocument getSavedDocument() throws Exception
    {
        return this.oldcore.getSpyXWiki().getDocument(CLASS_REFERENCE, this.context);
    }

    private List<String> getSavedProperties() throws Exception
    {
        List<String> properties = new ArrayList<>(getSavedDocument().getXClass().getPropertyList());
        properties.sort(null);
        return properties;
    }
}
