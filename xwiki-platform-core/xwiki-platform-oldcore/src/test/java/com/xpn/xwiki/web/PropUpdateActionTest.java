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

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.job.event.status.JobProgressManager;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.classes.PropertyClass;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.component.XWikiDocumentFilterUtilsComponentList;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

/**
 * Tests for {@link PropUpdateAction}.
 *
 * @version $Id$
 */
@XWikiDocumentFilterUtilsComponentList
@OldcoreTest
class PropUpdateActionTest
{
    private static final DocumentReference CLASS_REFERENCE = new DocumentReference("xwiki", "Space", "MyClass");

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockComponents
    private PropUpdateAction action;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private CSRFToken csrf;

    @MockComponent
    private ContextualLocalizationManager localization;

    @MockComponent
    private JobProgressManager progress;

    private XWikiContext context;

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.context = this.oldcore.getXWikiContext();
        XWikiDocument document = new XWikiDocument(CLASS_REFERENCE);
        document.getXClass().addTextField("color", "Color", 30);
        document.getXClass().addNumberField("size", "Size", 5, "integer");
        this.oldcore.getSpyXWiki().saveDocument(document, this.context);
    }

    @Test
    void addUpdateAndRemoveInASingleSave() throws Exception
    {
        String version = getSavedDocument().getVersion();

        assertFalse(update(Map.of(
            "addedProperties", new String[] {"tags:StaticList", "notes:String"},
            "deletedProperties", new String[] {"size"},
            "color_prettyName", new String[] {"Favorite color"},
            "tags_multiSelect", new String[] {"1"},
            "notes_name", new String[] {"remarks"})));

        XWikiDocument document = getSavedDocument();
        assertEquals(List.of("color", "remarks", "tags"),
            document.getXClass().getPropertyList().stream().sorted().toList());
        assertEquals("Favorite color", getProperty("color").getPrettyName());
        assertEquals("notes", getProperty("remarks").getPrettyName());
        assertEquals("StaticList", getProperty("tags").getClassType());
        assertEquals(1, getProperty("tags").getIntValue("multiSelect"));
        // All the changes are saved in a single (minor) version.
        assertEquals("1.1", version);
        assertEquals("1.2", document.getVersion());
    }

    @Test
    void replacePropertyWithSameNameAndDifferentType() throws Exception
    {
        assertFalse(update(Map.of(
            "addedProperties", new String[] {"size:String"},
            "deletedProperties", new String[] {"size"})));

        assertEquals("String", getProperty("size").getClassType());
    }

    @Test
    void renameUpdatesTheObjectsOfTheClassDocument() throws Exception
    {
        XWikiDocument document = getSavedDocument().clone();
        document.newXObject(CLASS_REFERENCE, this.context).setStringValue("color", "red");
        this.oldcore.getSpyXWiki().saveDocument(document, this.context);
        doReturn(List.of()).when(this.oldcore.getMockStore()).searchDocumentsNames(any(), any(XWikiContext.class));

        assertFalse(update(Map.of("color_name", new String[] {"tint"})));

        assertEquals("red", getSavedDocument().getXObject(CLASS_REFERENCE).getStringValue("tint"));
        assertNull(getSavedDocument().getXClass().get("color"));
    }

    @Test
    void nameAlreadyUsed() throws Exception
    {
        assertTrue(update(Map.of("addedProperties", new String[] {"color:Number"})));
        assertEquals("action.addClassProperty.error.alreadyExists", this.context.get("message"));
        assertArrayEquals(new Object[] {"color"}, (Object[]) this.context.get("messageParameters"));

        // Renaming to an existing name must not overwrite the other property.
        assertTrue(update(Map.of("color_name", new String[] {"size"})));

        assertEquals("1.1", getSavedDocument().getVersion());
        assertEquals("String", getProperty("color").getClassType());
        assertEquals("Number", getProperty("size").getClassType());
    }

    @Test
    void invalidName() throws Exception
    {
        assertTrue(update(Map.of("addedProperties", new String[] {"a b:String"})));

        assertEquals("propertynamenotcorrect", this.context.get("message"));
        assertEquals("1.1", getSavedDocument().getVersion());
    }

    @Test
    void unknownType() throws Exception
    {
        assertFalse(update(Map.of("addedProperties", new String[] {"notes:Unk\nnown"})));

        assertNull(getProperty("notes"));
        assertEquals("Ignoring the property [notes] added to the xclass [xwiki:Space.MyClass] because its type "
            + "[Unk_nown] is unknown.", this.logCapture.getMessage(0));
    }

    private boolean update(Map<String, String[]> parameters) throws Exception
    {
        this.context.setRequest(new XWikiServletRequestStub.Builder().setRequestParameters(parameters).build());
        EditForm form = new EditForm();
        form.reset(this.context.getRequest());
        this.context.setForm(form);
        this.context.setDoc(getSavedDocument());
        return this.action.propUpdate(this.context);
    }

    private XWikiDocument getSavedDocument() throws Exception
    {
        return this.oldcore.getSpyXWiki().getDocument(CLASS_REFERENCE, this.context);
    }

    private PropertyClass getProperty(String name) throws Exception
    {
        return (PropertyClass) getSavedDocument().getXClass().get(name);
    }
}
