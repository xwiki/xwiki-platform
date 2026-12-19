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
package org.xwiki.xclass.test.ui;

import java.util.List;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.pagetemplate.test.po.TemplatesAdministrationSectionPage;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.EditablePropertyPane;
import org.xwiki.test.ui.po.InlinePage;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.ClassEditPage;
import org.xwiki.test.ui.po.editor.ObjectEditPage;
import org.xwiki.test.ui.po.editor.ObjectEditPane;
import org.xwiki.xclass.test.po.ClassSheetPage;
import org.xwiki.xclass.test.po.DataTypesPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the default class sheet (XWiki.ClassSheet).
 *
 * @version $Id$
 * @since 12.4RC1
 */
@UITest
class ClassSheetIT
{
    @BeforeAll
    void setup(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        setup.setHierarchyMode("parentchild");
        // Create the Admin user (member of XWikiAdminGroup) and log in with it, since creating a class is done by
        // wiki administrators. Make it an advanced user, like the administrator created when installing XWiki, so that
        // the location of the new class can be edited.
        setup.createAdminUser();
        setup.updateObject("XWiki", TestUtils.ADMIN_CREDENTIALS.getUserName(), "XWiki.XWikiUsers", 0,
            "usertype", "Advanced");
    }

    @AfterEach
    void tearDown(TestUtils setup)
    {
        setup.setHierarchyMode("reference");
    }

    /**
     * Tests the process of creating a class, its template, its sheet and an instance.
     * <ol>
     * <li>Check that the class listing ({@code XWiki.XWikiClasses}) also works for guest users.</li>
     * <li>Log in as an advanced admin user and navigate to the {@code XWiki.XWikiClasses} page.</li>
     * <li>Type a name for the new class, click "Create this Class", then "Save &amp; View".</li>
     * <li>Check that the class sheet is applied to the new class.</li>
     * <li>Edit the class in Object mode and check that it has a single {@code XWiki.DocumentSheetBinding} object, bound
     * to {@code XWiki.ClassSheet}.</li>
     * <li>Add a property to the class, then create its template, its sheet and an instance.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Other%20Tests/Create%20a%20Class">Manual test: Create a
     *     Class</a>
     */
    @Test
    @Order(1)
    void createClass(TestUtils setup, TestReference reference) throws Exception
    {
        //TODO: rewrite the test to not rely on the breadcrumb based on parent/child mechanism.
        String spaceName = reference.getLastSpaceReference().getName();
        String className = reference.getClass().getSimpleName();
        String classDocName = className + "Class";
        String classTitle = className + " Class";
        String pageName = "createClass";
        // Make sure the document doesn't exist.
        setup.deletePage(spaceName, pageName);

        // Ensure that class listing also works as guest user.
        setup.forceGuestUser();
        DataTypesPage dataTypesPage = DataTypesPage.gotoPage();
        String dataTypesPageTitle = dataTypesPage.getDocumentTitle();
        assertTrue(dataTypesPage.isClassListed("XWiki", "XWikiRights"));
        assertFalse(dataTypesPage.isClassListed(spaceName, classDocName));
        setup.loginAsAdmin();
        dataTypesPage = DataTypesPage.gotoPage();
        // Create the class document.
        ClassSheetPage classSheetPage = dataTypesPage.createClass(spaceName, className);
        assertEquals(classTitle, classSheetPage.getDocumentTitle());
        assertTrue(classSheetPage.hasBreadcrumbContent(dataTypesPageTitle, false));
        // The newly created class has the class sheet applied to it: only XWiki.ClassSheet offers to create the sheet.
        assertTrue(classSheetPage.hasCreateSheetButton());

        ObjectEditPage classObjectEditPage = classSheetPage.editObjects();
        List<ObjectEditPane> sheetBindings = classObjectEditPage.getObjectsOfClass("XWiki.DocumentSheetBinding");
        assertEquals(1, sheetBindings.size());
        assertEquals(List.of("XWiki.ClassSheet"), sheetBindings.get(0).getSuggestInput("sheet").getValues());
        classObjectEditPage.clickCancel();
        classSheetPage = new ClassSheetPage();

        // Add a property.
        ClassEditPage classEditor = classSheetPage.clickDefineClassLink();
        classEditor.addProperty("color", "String").setPrettyName("Your favorite color");
        // Test that adding a property with an existing name returns a notification error.
        classEditor.addPropertyWithoutWaiting("color", "String");
        classEditor.waitForNotificationErrorMessage("Property color already exists");
        classEditor.clickSaveAndView();

        // Add a new property.
        classEditor = classSheetPage.clickEditClassLink();
        classEditor.addProperty("age", "Number").setPrettyName("Your current age");

        // Add a computed property.
        String titleDisplayer =
            IOUtils.toString(this.getClass().getResourceAsStream("/contentDisplayer.wiki"), "UTF-8");
        classEditor.addProperty("description", "ComputedField").setPrettyName("Description")
            .setMetaProperty("customDisplay", titleDisplayer);
        classEditor.clickSaveAndView();

        // Assert that the properties are listed.
        assertTrue(classSheetPage.hasProperty("color", "Your favorite color", "String"));
        assertTrue(classSheetPage.hasProperty("age", "Your current age", "Number"));
        assertTrue(classSheetPage.hasProperty("description", "Description", "Computed Field"));

        // Create and bind a sheet.
        classSheetPage = classSheetPage.clickCreateSheetButton().clickBindSheetLink();
        ViewPage sheetPage = classSheetPage.clickSheetLink();
        assertEquals(className + " Sheet", sheetPage.getDocumentTitle());
        // Go back to the class page directly (the breadcrumb is exercised by other tests).
        setup.gotoPage(spaceName, classDocName);
        classSheetPage = new ClassSheetPage();

        // Create the template.
        classSheetPage = classSheetPage.clickCreateTemplateButton().clickAddObjectToTemplateLink();
        ViewPage templatePage = classSheetPage.clickTemplateLink();
        assertEquals(className + " Template", templatePage.getDocumentTitle());
        // Check that the object is present in the template.
        ObjectEditPage objectEditPage = templatePage.editObjects();
        assertTrue(objectEditPage.hasObject(spaceName + "." + classDocName));
        objectEditPage.clickCancel();
        // The default edit button should take us to the In-line edit mode.
        templatePage.edit();
        InlinePage editPage = new InlinePage();
        editPage.setValue("color", "red");
        editPage.setValue("age", "13");
        editPage.clickSaveAndContinue();
        setup.gotoPage(spaceName, classDocName);
        classSheetPage = new ClassSheetPage();

        // Create the template provider from the class UI.
        classSheetPage = classSheetPage.clickCreateTemplateProviderButton();
        ViewPage templateProviderPage = classSheetPage.clickTemplateProviderLink();
        assertEquals(className + " Template Provider", templateProviderPage.getDocumentTitle());

        // The created template provider must be listed in the "Available Template Providers" list of the Page
        // Templates administration section.
        TemplatesAdministrationSectionPage templatesAdminPage = TemplatesAdministrationSectionPage.gotoPage();
        assertTrue(templatesAdminPage.getExistingTemplateNames().contains(className + " Template Provider"));

        // Go back to the class page to create a document based on the class template.
        setup.gotoPage(spaceName, classDocName);
        classSheetPage = new ClassSheetPage();

        // Create a document based on the class template.
        assertEquals(spaceName, classSheetPage.getNewPagePicker().getParentInput().getAttribute("value"));
        editPage = classSheetPage.createNewDocument(spaceName, pageName);

        assertEquals(pageName, editPage.getDocumentTitle());
        assertEquals("red", editPage.getValue("color"));
        assertEquals("13", editPage.getValue("age"));

        editPage.setValue("color", "blue");
        editPage.setValue("age", "27");
        ViewPage viewPage = editPage.clickSaveAndView();

        // Verify that the properties can be edited in-place.
        EditablePropertyPane<String> colorProperty =
            new EditablePropertyPane<>(String.format("%s.%s[0].color", spaceName, classDocName));
        assertEquals("blue", colorProperty.clickEdit().getValue());
        colorProperty.setValue("pink").clickSave();
        assertEquals("pink", colorProperty.getDisplayValue());

        EditablePropertyPane<String> descriptionProperty =
            new EditablePropertyPane<>(String.format("%s.%s[0].description", spaceName, classDocName));
        assertEquals("", descriptionProperty.clickEdit().getValue());
        descriptionProperty.setValue("Tester").clickSave();
        assertEquals("Tester", descriptionProperty.getDisplayValue());

        assertEquals(pageName, viewPage.getDocumentTitle());
        assertEquals("Your favorite color\npink\nYour current age\n27\nDescription\nTester", viewPage.getContent());
        setup.gotoPage(spaceName, classDocName);
        classSheetPage = new ClassSheetPage();

        // Assert the created document is listed.
        assertTrue(classSheetPage.hasDocument(pageName));
    }
}
