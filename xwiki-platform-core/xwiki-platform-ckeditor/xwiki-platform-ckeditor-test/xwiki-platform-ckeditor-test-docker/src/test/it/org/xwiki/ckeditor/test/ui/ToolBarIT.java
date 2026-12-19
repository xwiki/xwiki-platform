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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Keys;
import org.xwiki.ckeditor.test.po.CKEditorConfigurationPane;
import org.xwiki.ckeditor.test.po.CKEditorToolBar;
import org.xwiki.ckeditor.test.po.EmojiPanel;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the CKEditor tool bar actions that insert content.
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
class ToolBarIT extends AbstractCKEditorIT
{
    /**
     * The disabled plugins to restore after the current test, or {@code null} if the test didn't change them.
     */
    private List<String> disabledPluginsToRestore;

    @BeforeAll
    void beforeAll(TestUtils setup)
    {
        createAndLoginStandardUser(setup);
    }

    @AfterEach
    void afterEach(TestUtils setup)
    {
        setup.maybeLeaveEditMode();

        if (this.disabledPluginsToRestore != null) {
            setup.loginAsSuperAdmin();
            CKEditorConfigurationPane.open().setDisabledPlugins(this.disabledPluginsToRestore).clickSave();
            this.disabledPluginsToRestore = null;
            loginStandardUser(setup);
        }
    }

    @Test
    @Order(1)
    void insertSpecialCharactersAndEmojis(TestUtils setup, TestReference testReference)
    {
        WYSIWYGEditPage editPage = edit(setup, testReference);
        CKEditorToolBar toolBar = this.editor.getToolBar();

        // The special character dialog is closed after each inserted character.
        for (String character : List.of("©", "€", "½")) {
            toolBar.insertSpecialCharacter().insert(character);
        }
        this.textArea.waitUntilTextContains("©€½");

        // Select an emoji from the first category, which is displayed when opening the panel.
        toolBar.openEmojiPanel().selectEmoji("😀");

        // Select an emoji from another category.
        EmojiPanel emojiPanel = toolBar.openEmojiPanel().selectCategory(EmojiPanel.Category.FLAGS);
        assertEquals(EmojiPanel.Category.FLAGS, emojiPanel.getActiveCategory());
        emojiPanel.selectEmoji("🏁");

        // Search for an emoji.
        emojiPanel = toolBar.openEmojiPanel().search("pizza");
        assertEquals(List.of("🍕"), emojiPanel.getEmojis());
        emojiPanel.selectEmoji("🍕");

        String expectedContent = "©€½😀🏁🍕";
        this.textArea.waitUntilTextContains(expectedContent);
        assertSourceEquals(expectedContent);

        ViewPage viewPage = editPage.clickSaveAndView();
        assertEquals(expectedContent, viewPage.getContent());
    }

    /**
     * Verify that the tool bar buttons of the justify and bidi plugins align a paragraph and change its text direction.
     * <ol>
     * <li>Enable the justify and bidi CKEditor plugins, as superadmin.</li>
     * <li>Edit a page with CKEditor, as a standard user, and type a paragraph.</li>
     * <li>Select the text and press Align Center, Align Right, Justify and Align Left in turn: after each button the
     * source has the matching alignment, and none for Align Left, the default alignment.</li>
     * <li>Select the text and press Right to Left, then Left to Right: the source has the matching text direction,
     * and none for Left to Right, the default text direction.</li>
     * <li>Center the text, set its direction to right to left, save and check the saved content.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Text%20Alignment">Manual test: Text Alignment</a>
     */
    @Test
    @Order(3)
    void textAlignment(TestUtils setup, TestReference testReference) throws Exception
    {
        enablePlugins(setup, "justify", "bidi");

        WYSIWYGEditPage editPage = edit(setup, testReference);

        this.textArea.sendKeys("Some text");

        // Align Left is pressed last among the alignments, because it is the default alignment, so that it has to
        // remove the previous one.
        CKEditorToolBar toolBar = this.editor.getToolBar();
        selectAll();
        toolBar.alignText("center");
        assertSourceEquals("(% style=\"text-align: center;\" %)\nSome text");

        selectAll();
        toolBar.alignText("right");
        assertSourceEquals("(% style=\"text-align: right;\" %)\nSome text");

        selectAll();
        toolBar.alignText("block");
        assertSourceEquals("(% style=\"text-align: justify;\" %)\nSome text");

        selectAll();
        toolBar.alignText("left");
        assertSourceEquals("Some text");

        // Right to left is pressed first, because left to right is the default text direction.
        selectAll();
        toolBar.setTextDirection(true);
        assertSourceEquals("(% dir=\"rtl\" %)\nSome text");

        selectAll();
        toolBar.setTextDirection(false);
        assertSourceEquals("Some text");

        // Check that an alignment and a text direction are saved.
        selectAll();
        toolBar.alignText("center").setTextDirection(true);
        editPage.clickSaveAndView();
        Page savedPage = setup.rest().get(testReference);
        assertEquals("(% dir=\"rtl\" style=\"text-align: center;\" %)\nSome text", savedPage.getContent());
    }

    /**
     * Verify that the tool bar buttons of the colorbutton plugin apply a text color and a background color to the
     * selected text only.
     * <ol>
     * <li>Enable the colorbutton CKEditor plugin, as superadmin.</li>
     * <li>Edit a page with CKEditor, as a standard user, and type two lines.</li>
     * <li>Select the second line and choose a text color and a background color.</li>
     * <li>Check that the source has both colors on the second line only.</li>
     * <li>Save and check the saved content.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Text%20color%20and%20background%20color">Manual
     *     test: Text color and background color</a>
     */
    @Test
    @Order(4)
    void textColorAndBackgroundColor(TestUtils setup, TestReference testReference) throws Exception
    {
        enablePlugins(setup, "colorbutton");

        WYSIWYGEditPage editPage = edit(setup, testReference);

        this.textArea.sendKeys("first line", Keys.ENTER, "second line");

        this.textArea.sendKeys(Keys.HOME, Keys.chord(Keys.SHIFT, Keys.END));
        this.editor.getToolBar().setTextColor("C0392B").setBackgroundColor("F1C40F");
        String expectedSource =
            "first line\n\n(% style=\"color: rgb(192, 57, 43); background-color: rgb(241, 196, 15)\" %)second line";
        assertSourceEquals(expectedSource);

        editPage.clickSaveAndView();
        Page savedPage = setup.rest().get(testReference);
        assertEquals(expectedSource, savedPage.getContent());
    }

    private void selectAll()
    {
        this.textArea.sendKeys(Keys.chord(Keys.CONTROL, "a"));
    }

    private void enablePlugins(TestUtils setup, String... plugins)
    {
        setup.loginAsSuperAdmin();
        CKEditorConfigurationPane configurationPane = CKEditorConfigurationPane.open();
        List<String> disabledPlugins = configurationPane.getDisabledPlugins();
        List<String> newDisabledPlugins = new ArrayList<>(disabledPlugins);
        newDisabledPlugins.removeAll(List.of(plugins));
        // Remember what to restore before saving, so that the configuration is restored even if the save times out.
        this.disabledPluginsToRestore = disabledPlugins;
        configurationPane.setDisabledPlugins(newDisabledPlugins).clickSave();
        loginStandardUser(setup);
    }
}
