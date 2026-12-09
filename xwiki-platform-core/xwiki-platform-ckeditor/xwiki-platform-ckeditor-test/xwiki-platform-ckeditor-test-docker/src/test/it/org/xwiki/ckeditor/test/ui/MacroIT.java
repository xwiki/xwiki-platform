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
package org.xwiki.ckeditor.test.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Keys;
import org.xwiki.flamingo.skin.test.po.CompactLocationPickerElement;
import org.xwiki.http.internal.XWikiCredentials;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.test.docker.junit5.TestConfiguration;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.MessageBoxElement;
import org.xwiki.test.ui.po.SuggestInputElement;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests how rendering macros are integrated in CKEditor.
 * 
 * @version $Id$
 */
@UITest(
    properties = {
        "xwikiDbHbmCommonExtraMappings=notification-filter-preferences.hbm.xml"
    },
    extraJARs = {
        // It's currently not possible to install a JAR contributing a Hibernate mapping file as an Extension. Thus
        // we need to provide the JAR inside WEB-INF/lib. See https://jira.xwiki.org/browse/XWIKI-8271
        "org.xwiki.platform:xwiki-platform-notifications-filters-default",

        // The macro service uses the extension index script service to get the list of uninstalled macros (from
        // extensions) which expects an implementation of the extension index. The extension index script service is a
        // core extension so we need to make the extension index also core.
        "org.xwiki.platform:xwiki-platform-extension-index",
        // Solr search is used to get suggestions for the link quick action.
        "org.xwiki.platform:xwiki-platform-search-solr-query"
    },
    resolveExtraJARs = true
)
class MacroIT extends AbstractCKEditorIT
{
    @BeforeAll
    void beforeAll(TestUtils setup, TestConfiguration testConfiguration)
    {
        createAndLoginStandardUser(setup);
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();
    }

    @Test
    @Order(1)
    void children(TestUtils setup, TestReference testReference)
    {
        // Create a child page.
        LocalDocumentReference childReference =
            new LocalDocumentReference("Child", testReference.getLastSpaceReference());
        setup.createPage(childReference, "Child page content", "Child page title");

        // Use the Children Macro.
        edit(setup, testReference, false);
        setSource("before\n\n{{children/}}\n\nafter");
        textArea.waitUntilContentContains("Child page title");

        // Verify that the macro output is properly protected (not converted to wiki syntax).
        textArea.sendKeys(" end");
        assertSourceEquals("before\n\n{{children/}}\n\nafter end");
    }

    @Test
    @Order(2)
    void macroContent(TestUtils setup, TestReference testReference)
    {
        WYSIWYGEditPage editPage = edit(setup, testReference, true);

        // An empty macro content without a dedicated placeholder shows the generic one, and stays empty.
        setSource("{{box}}{{/box}}");
        textArea.waitForNestedEditablePlaceholders("Type the content here.");
        assertSourceEquals("{{box}}{{/box}}");

        setSource("""
            {{box}}
            Inline {{box}}<param></param>{{/box}}.
            {{/box}}""");

        ViewPage viewPage = editPage.clickSaveAndView();
        assertThat(viewPage.getContent(), containsString("<param></param>"));
    }

    @Test
    @Order(3)
    void macroPlaceholder(TestUtils setup, TestReference testReference)
    {
        edit(setup, testReference, true);
        setSource("before\n\n{{id name='test'/}}\n\nafter");
        assertEquals("before\nmacro:id\nafter", this.textArea.getText());

        // The macro name is displayed next to the move handle, but only while the macro is hovered.
        assertNull(this.textArea.getMacroNameNextToMoveHandle(0));
        this.textArea.hoverMacro(0);
        assertEquals("id", this.textArea.getMacroNameNextToMoveHandle(0));

        this.textArea.sendKeys(Keys.HOME, Keys.LEFT);
        MacroDialogEditModal macroEditModal = this.textArea.editSelectedMacro();
        assertEquals("test", macroEditModal.getMacroParameter("name"));
        macroEditModal.setMacroParameter("name", "foo").clickSubmit();

        assertEquals("before\nmacro:id\nafter", this.textArea.getText());
        assertSourceEquals("before\n\n{{id name=\"foo\"/}}\n\nafter");
    }

    @Test
    @Order(4)
    void editInlineParametersWithTheMacroEditModal(TestUtils setup, TestReference testReference)
    {
        edit(setup, testReference, true);
        setSource("""
            before

            {{info title="Parent Info"}}
            **one**

            {{success title="Child Success"}}
            __two__
            {{/success}}

            //three//
            {{/info}}

            after""");

        // Change the title parameter and the macro content inline.
        this.textArea.sendKeys(Keys.PAGE_UP, Keys.DOWN, Keys.HOME, "The ", Keys.DOWN, Keys.END, ".1");

        // Edit the outer macro and assert the parameter values.
        MacroDialogEditModal macroEditModal = this.editor.getBalloonToolBar().editMacro();
        assertEquals("The Parent Info", macroEditModal.getMacroParameter("title"));
        assertEquals("""
            **one.1**

            {{success title="Child Success"}}
            __two__
            {{/success}}

            //three//""", macroEditModal.getMacroContent());

        macroEditModal.setMacroParameter("title", "Modified Parent Info");
        macroEditModal.setMacroContent("""
            **one.1**

            {{success title="Child Success"}}
            --two--
            {{/success}}

            //three//""").clickSubmit();

        // Modify again the tile parameter and the macro content inline.
        this.textArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.SHIFT, Keys.RIGHT));
        this.textArea.sendKeys("Final");
        this.textArea.sendKeys(Keys.PAGE_UP, Keys.UP, Keys.DOWN, Keys.DOWN, Keys.HOME, "zero ");

        assertSourceEquals("""
            before

            {{info title="Final Parent Info"}}
            **zero one.1**

            {{success title="Child Success"}}
            --two--
            {{/success}}

            //three//
            {{/info}}

            after""");
    }

    @Test
    @Order(5)
    void insertInfoBoxFromInsertMenu(TestUtils setup, TestReference testReference)
    {
        WYSIWYGEditPage editPage = edit(setup, testReference, true);

        // The Info Box is inserted directly, with an empty message showing a placeholder, and the caret is in it.
        this.editor.getToolBar().insertInfoBox();
        this.textArea.waitForNestedEditablePlaceholders("Type your information message here.");
        this.textArea.sendKeys("This is an info macro!");
        this.textArea.waitForNestedEditablePlaceholders();
        assertThat(this.textArea.getText(), containsString("This is an info macro!"));

        // The editor keeps an empty paragraph after the inserted macro, so that the user can type after it.
        assertSourceEquals("{{info}}\nThis is an info macro!\n{{/info}}\n\n ", true);

        List<MessageBoxElement> messageBoxes = editPage.clickSaveAndView().getMessageBoxes();
        assertEquals(1, messageBoxes.size());
        MessageBoxElement infoBox = messageBoxes.get(0);
        assertEquals(MessageBoxElement.Type.INFO, infoBox.getType());
        assertEquals("This is an info macro!", infoBox.getText());
    }

    @Test
    @Order(6)
    void inlineEditMacroInsertedFromOtherMacros(TestUtils setup, TestReference testReference)
    {
        WYSIWYGEditPage editPage = edit(setup, testReference, true);
        this.textArea.sendKeys("before", Keys.ENTER);

        // The Page Tree macro is found by its id.
        MacroDialogEditModal macroEditModal =
            this.editor.getToolBar().insertOtherMacro().filterByText("documentTree", 1).clickSelect();
        assertEquals("Page Tree", macroEditModal.getMacroName());
        macroEditModal.clickCancel();

        macroEditModal = this.editor.getToolBar().insertOtherMacro().filterByText("Info Message", 1).clickSelect();
        macroEditModal.setMacroParameter("title", "This is a title!");
        macroEditModal.setMacroContent("This is an info macro!");
        macroEditModal.clickSubmit();
        assertThat(this.textArea.getText(), containsString("This is an info macro!"));

        // Edit the title parameter and then the macro content in-line, moving the caret from the paragraph placed
        // before the macro.
        this.textArea.sendKeys(Keys.PAGE_UP, Keys.UP, Keys.DOWN, Keys.END, " More title.", Keys.DOWN, Keys.END,
            " More content.");

        // Format the last word of the macro content.
        this.textArea.sendKeys(Keys.LEFT, Keys.chord(Keys.CONTROL, Keys.SHIFT, Keys.LEFT));
        this.editor.getToolBar().bold().italic().underline();

        assertSourceEquals("""
            before

            {{info title="This is a title! More title."}}
            This is an info macro! More __//**content**//__.
            {{/info}}""");

        List<MessageBoxElement> messageBoxes = editPage.clickSaveAndView().getMessageBoxes();
        assertEquals(1, messageBoxes.size());
        MessageBoxElement infoBox = messageBoxes.get(0);
        assertEquals(MessageBoxElement.Type.INFO, infoBox.getType());
        assertEquals("This is a title! More title.\nThis is an info macro! More content.", infoBox.getText());
        assertTrue(infoBox.isBold("content"));
        assertTrue(infoBox.isItalic("content"));
        assertTrue(infoBox.isUnderlined("content"));
    }

    @Test
    @Order(7)
    void insertDisplayMacroFromOtherMacros(TestUtils setup, TestReference testReference) throws Exception
    {
        LocalDocumentReference displayedReference =
            new LocalDocumentReference("Displayed", testReference.getLastSpaceReference());
        setup.createPage(displayedReference, "Displayed page content", "Displayed page title");
        // The page picker of the macro reference parameter uses the search to get its suggestions.
        waitForSolrIndexing(setup);

        WYSIWYGEditPage editPage = edit(setup, testReference, true);

        MacroDialogEditModal macroEditModal =
            this.editor.getToolBar().insertOtherMacro().filterByText("Display other pages", 1).clickSelect();
        // Submitting without the required reference keeps the modal open and gives the focus to the reference picker.
        macroEditModal.clickSubmit(false);
        SuggestInputElement referencePicker = macroEditModal.getMacroParameterSuggestInput("reference");
        assertTrue(referencePicker.hasFocus());

        referencePicker.sendKeys("Displayed").selectByIndex(0);
        macroEditModal.clickSubmit();
        assertThat(this.textArea.getText(), containsString("Displayed page content"));

        assertSourceEquals(
            String.format("{{display reference=\"%s\"/}}", setup.serializeLocalReference(displayedReference)));

        ViewPage viewPage = editPage.clickSaveAndView();
        assertEquals("Displayed page content", viewPage.getContent());
    }

    /**
     * Verify that a macro parameter whose type has a dedicated picker (e.g. a list of space references) is edited with
     * that picker rather than with a plain text input, and that its value is properly loaded and saved. Also verify that
     * the default value of a mandatory parameter or feature is kept in the macro call.
     */
    @Test
    @Order(8)
    void editTypedParametersWithPickers(TestUtils setup, TestReference testReference) throws Exception
    {
        // One parameter per type that has a picker, in order to check that each type selects the expected displayer
        // template.
        Map<String, String> parameterTypes = new LinkedHashMap<>();
        parameterTypes.put("wikis", "java.util.List<org.xwiki.model.reference.WikiReference>");
        parameterTypes.put("spaces", "java.util.List<org.xwiki.model.reference.SpaceReference>");
        parameterTypes.put("pages", "java.util.List<org.xwiki.model.reference.DocumentReference>");
        parameterTypes.put("users", "java.util.List<org.xwiki.user.UserReference>");
        parameterTypes.put("tags", "java.util.List<org.xwiki.tag.Tag>");

        // Only a user with script rights can define a wiki macro.
        setup.loginAsSuperAdmin();
        String macroId = "typedParameters";
        DocumentReference macroReference =
            new DocumentReference("TypedParametersMacro", testReference.getLastSpaceReference());
        setup.deletePage(macroReference);
        setup.createPage(macroReference, "", "Typed Parameters Macro");
        setup.addObject(macroReference, "XWiki.WikiMacroClass",
            "id", macroId,
            "name", "Typed Parameters",
            "description", "One parameter per type that has a picker.",
            "contentType", "No content",
            "visibility", "Current Wiki",
            "code", "{{velocity}}ok{{/velocity}}");
        for (Map.Entry<String, String> parameterType : parameterTypes.entrySet()) {
            setup.addObject(macroReference, "XWiki.WikiMacroParameterClass",
                "name", parameterType.getKey(),
                "type", parameterType.getValue());
        }
        // A mandatory parameter and the parameter of a mandatory feature, both with a default value and missing from
        // the macro call we edit below.
        setup.addObject(macroReference, "XWiki.WikiMacroParameterClass",
            "name", "mode",
            "mandatory", "1",
            "defaultValue", "all");
        setup.addObject(macroReference, "XWiki.WikiMacroParameterClass",
            "name", "level",
            "feature", "level",
            "featureMandatory", "1",
            "defaultValue", "1");
        // The space, page, tag and user we're going to select with the pickers.
        SpaceReference targetSpace = new SpaceReference("Target", testReference.getLastSpaceReference());
        String targetSpaceValue = setup.serializeLocalReference(targetSpace);
        setup.createPage(new DocumentReference("WebHome", targetSpace), "", "Target Space");
        DocumentReference targetPage = new DocumentReference("TargetPage", testReference.getLastSpaceReference());
        String targetPageValue = setup.serializeLocalReference(targetPage);
        setup.createPage(targetPage, "", "Target Page");
        String targetTag = "MacroITPickerTag";
        setup.addObject(targetPage, "XWiki.TagClass", "tags", targetTag);
        String targetUser = "MacroITPickerUser";
        setup.deletePage(new DocumentReference("xwiki", "XWiki", targetUser));
        setup.rest().createUser(new XWikiCredentials(targetUser, targetUser));

        loginStandardUser(setup);
        edit(setup, testReference, true);
        setSource(String.format(
            "before\n\n{{%s spaces=\"Main\" pages=\"Main.WebHome\" users=\"XWiki.alice\"/}}\n\nafter", macroId));

        this.textArea.sendKeys(Keys.HOME, Keys.LEFT);
        MacroDialogEditModal macroEditModal = this.textArea.editSelectedMacro();

        // Every typed parameter is edited with a picker. Note that looking up the picker already asserts that the
        // suggestion widget has been applied to the parameter field.
        for (String parameterName : parameterTypes.keySet()) {
            macroEditModal.getMacroParameterSuggestInput(parameterName);
        }
        // The spaces are edited with the compact location picker, which also allows browsing for them in a tree.
        assertEquals("Browse for locations", CompactLocationPickerElement.get("spaces").getBrowseLabel());

        // The values of the macro call are loaded in the pickers.
        assertEquals(List.of("Main"), macroEditModal.getMacroParameterSuggestInput("spaces").getValues());
        assertEquals(List.of("Main.WebHome"), macroEditModal.getMacroParameterSuggestInput("pages").getValues());
        assertEquals(List.of("XWiki.alice"), macroEditModal.getMacroParameterSuggestInput("users").getValues());
        assertEquals(List.of(), macroEditModal.getMacroParameterSuggestInput("tags").getValues());

        // Select a wiki, an additional space, an additional page, a tag and an additional user with their pickers and
        // check that they end up in the macro call, so that the save round-trip is verified for every picker.
        macroEditModal.getMacroParameterSuggestInput("wikis").sendKeys("xwiki").waitForNonTypedSuggestions()
            .selectByValue("xwiki");
        macroEditModal.getMacroParameterSuggestInput("spaces").sendKeys("Target Space").waitForNonTypedSuggestions()
            .selectByValue(targetSpaceValue);
        macroEditModal.getMacroParameterSuggestInput("pages").sendKeys("Target Page").waitForNonTypedSuggestions()
            .selectByValue(targetPageValue);
        // The tags are suggested from part of their name.
        macroEditModal.getMacroParameterSuggestInput("tags").sendKeys("PickerT").waitForNonTypedSuggestions()
            .selectByValue(targetTag);
        macroEditModal.getMacroParameterSuggestInput("users").sendKeys(targetUser).waitForNonTypedSuggestions()
            .selectByValue("XWiki." + targetUser);
        macroEditModal.clickSubmit();

        assertSourceContains("wikis=\"xwiki\"");
        assertSourceContains(String.format("spaces=\"Main,%s\"", targetSpaceValue));
        assertSourceContains(String.format("pages=\"Main.WebHome,%s\"", targetPageValue));
        assertSourceContains(String.format("tags=\"%s\"", targetTag));
        assertSourceContains(String.format("users=\"XWiki.alice,XWiki.%s\"", targetUser));
        // The pre-filled default values of the mandatory parameter and of the mandatory feature are written in the
        // macro call.
        assertSourceContains("mode=\"all\"");
        assertSourceContains("level=\"1\"");
    }

    @Test
    @Order(9)
    void collectionParameterWithSeparators(TestUtils setup, TestReference testReference)
    {
        // A wiki macro listing the locations it gets from a parameter converted into a list.
        setup.loginAsSuperAdmin();
        LocalDocumentReference macroReference =
            new LocalDocumentReference("LocationsMacro", testReference.getLastSpaceReference());
        setup.deletePage(macroReference);
        setup.createPage(macroReference, "");
        setup.addObject(macroReference, "XWiki.WikiMacroClass",
            "id", "locations",
            "contentType", "No content",
            "visibility", "Current Wiki",
            "code", """
                {{velocity}}
                #foreach ($location in $wikimacro.parameters.locations)
                * $services.rendering.escape($services.model.serialize($location, 'local'), 'xwiki/2.1')
                #end
                {{/velocity}}""");
        setup.addObject(macroReference, "XWiki.WikiMacroParameterClass",
            "name", "locations",
            "type", "java.util.List<org.xwiki.model.reference.SpaceReference>");
        loginStandardUser(setup);

        // The test page isn't deleted because the macro page is one of its children.
        WYSIWYGEditPage editPage = edit(setup, testReference, false);
        setSource("before\n\n{{locations/}}\n\nafter");

        // A single location wrapped in braces, which the macro removes from the whole value unless it is quoted.
        this.textArea.sendKeys(Keys.HOME, Keys.LEFT);
        MacroDialogEditModal macroEditModal = this.textArea.editSelectedMacro();
        macroEditModal.getMacroParameterSuggestInput("locations").sendKeys("{Draft}").selectTypedText();
        macroEditModal.clickSubmit();

        // The double quotes are escaped with a tilde by the wiki syntax.
        String draftMacroCall = "{{locations locations=\"~\"{Draft}~\"\"/}}";
        assertSourceEquals("before\n\n" + draftMacroCall + "\n\nafter");

        // Locations written by hand inside braces, which the macro removes: one in single quotes because it holds a
        // comma, one holding a whitespace without quotes and one in double quotes, holding double quotes escaped with a
        // backslash. The dialog reads them as the macro does, and puts them all in double quotes when submitted.
        setSource("before\n\n" + draftMacroCall
            + "\n\n{{locations locations=\"{'Space.My, Page',My Space,~\"Say \\~\"Hi\\~\"~\"}\"/}}\n\nafter");
        this.textArea.sendKeys(Keys.HOME, Keys.LEFT);
        macroEditModal = this.textArea.editSelectedMacro();
        assertEquals(List.of("Space.My, Page", "My Space", "Say \"Hi\""),
            macroEditModal.getMacroParameterSuggestInput("locations").getValues());
        macroEditModal.clickSubmit();
        assertSourceEquals("before\n\n" + draftMacroCall
            + "\n\n{{locations locations=\"~\"Space.My, Page~\",~\"My Space~\",~\"Say \\~\"Hi\\~\"~\"\"/}}\n\nafter");

        ViewPage viewPage = editPage.clickSaveAndView();
        assertEquals("before\n{Draft}\nSpace.My, Page\nMy Space\nSay \"Hi\"\nafter", viewPage.getContent());
    }

    @Test
    @Order(10)
    void javaScriptMacroOutput(TestUtils setup, TestReference testReference)
    {
        // Creating a JavaScript skin extension requires script right.
        setup.loginAsSuperAdmin();

        LocalDocumentReference scriptReference =
            new LocalDocumentReference("Script", testReference.getLastSpaceReference());
        setup.createPage(scriptReference, "");
        setup.addObject(scriptReference, "XWiki.JavaScriptExtension", "use", "onDemand", "code",
            "require(['jquery'], function($) {\n"
            + "  var update = function(container) {\n"
            + "    $(container).find('.clientSideOutput').text('Output set by JavaScript');\n"
            + "  };\n"
            + "  $(document).on('xwiki:dom:updated', function(event, data) {\n"
            + "    data.elements.forEach(update);\n"
            + "  });\n"
            + "  $(function() {\n"
            + "    update(document.body);\n"
            + "  });\n"
            + "});");
        String scriptName = setup.serializeLocalReference(scriptReference);
        String macroCall = String.format("{{velocity}}\n$xwiki.jsx.use('%s')\n"
            + "{{html}}<p class=\"clientSideOutput\">Output set by Velocity</p>{{/html}}\n{{/velocity}}", scriptName);
        setup.createPage(testReference, macroCall + "\n\nafter");

        WYSIWYGEditPage editPage = edit(setup, testReference, false);
        this.textArea.waitUntilContentContains("Output set by JavaScript");

        // The changes made by the JavaScript code to the macro output are not saved.
        this.textArea.sendKeys(Keys.chord(Keys.CONTROL, Keys.END));
        this.textArea.sendKeys(" end");
        assertEquals(macroCall + "\n\nafter end", editPage.clickSaveAndView().editWiki().getContent());
    }

    @Test
    @Order(11)
    void emptyMandatoryMacroContent(TestUtils setup, TestReference testReference)
    {
        // Only a user with script rights can define a wiki macro.
        setup.loginAsSuperAdmin();
        String macroId = "mandatoryContent";
        DocumentReference macroReference =
            new DocumentReference("MandatoryContentMacro", testReference.getLastSpaceReference());
        setup.deletePage(macroReference);
        setup.createPage(macroReference, "", "Mandatory Content Macro");
        setup.addObject(macroReference, "XWiki.WikiMacroClass",
            "id", macroId,
            "name", "Mandatory Content",
            "description", "A macro whose content is mandatory and edited in place.",
            "contentType", "Mandatory",
            "contentJavaType", "Wiki",
            "visibility", "Current Wiki",
            "code", "{{wikimacrocontent/}}");

        loginStandardUser(setup);
        // The test page isn't deleted because the macro page is one of its children.
        edit(setup, testReference, false);
        setSource(String.format("before\n\n{{%1$s}}\ncontent\n{{/%1$s}}", macroId));

        // Empty the macro content in place.
        this.textArea.sendKeys(Keys.DOWN, Keys.END, Keys.chord(Keys.SHIFT, Keys.HOME), Keys.BACK_SPACE);
        this.textArea.waitForNestedEditablePlaceholders("Type the content here.");

        // The mandatory content is not saved empty, so that the macro can still be rendered.
        assertSourceEquals(String.format("before\n\n{{%1$s}}\n \n{{/%1$s}}", macroId), true);
        this.editor.getRichTextArea().waitForNestedEditablePlaceholders("Type the content here.");
    }
}
