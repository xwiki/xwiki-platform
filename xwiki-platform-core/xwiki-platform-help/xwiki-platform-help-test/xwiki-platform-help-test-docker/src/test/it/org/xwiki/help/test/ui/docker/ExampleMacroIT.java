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
package org.xwiki.help.test.ui.docker;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.ckeditor.test.po.CKEditor;
import org.xwiki.help.test.po.ExampleMacroElement;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.editor.WYSIWYGEditPage;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Functional tests of the Example macro.
 *
 * @version $Id$
 */
@UITest(
    extraJARs = {
        // The macro service uses the extension index script service to get the list of uninstalled macros (from
        // extensions) which expects an implementation of the extension index. The extension index script service is a
        // core extension so we need to make the extension index also core.
        "org.xwiki.platform:xwiki-platform-extension-index"
    }
)
class ExampleMacroIT
{
    /**
     * Verify that a simple user can insert the Example macro with CKEditor and switch between its rendered content and
     * its source once the page is saved.
     * <ol>
     * <li>Log in as a simple user and edit a new page with CKEditor.</li>
     * <li>Open Insert &gt; Other Macros, search for "Example" and select the Example macro.</li>
     * <li>Fill in the macro content (with some bold text) and submit the macro dialog.</li>
     * <li>Save and view the page: the Example tab is selected and shows the rendered content.</li>
     * <li>Switch to the Source tab: it shows the source of the content.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Insert%20Example%20Macro">Manual test: Insert
     *      Example Macro</a>
     */
    @Test
    @Order(1)
    void insertExampleMacro(TestUtils setup, TestReference testReference)
    {
        setup.loginAsSuperAdmin();
        setup.deletePage(testReference, true);
        setup.loginAs(StandardUser.SIMPLE);

        WYSIWYGEditPage editPage = WYSIWYGEditPage.gotoPage(testReference);
        CKEditor editor = new CKEditor("content").waitToLoad();
        // The tool bar is floating: it is displayed once the editing area has the focus.
        editor.getRichTextArea().click();

        // The search also lists the Id macro, whose description mentions an example, after the Example macro which is
        // thus the one selected.
        MacroDialogEditModal macroEditModal =
            editor.getToolBar().insertOtherMacro().filterByText("Example", 2).clickSelect();
        assertEquals("Example", macroEditModal.getMacroName());

        // The bold markup tells the rendered content from its source.
        macroEditModal.setMacroContent("Some **example** code");

        macroEditModal.clickSubmit();
        editor.getRichTextArea().waitUntilTextContains("Some example code");

        editPage.clickSaveAndView();
        ExampleMacroElement exampleMacro = new ExampleMacroElement();
        assertEquals("Example", exampleMacro.getSelectedTab());
        assertEquals("Some example code", exampleMacro.getExampleText());
        assertTrue(exampleMacro.isExampleTextBold("example"));
        assertFalse(exampleMacro.isSourceDisplayed());

        exampleMacro.clickSourceTab();
        assertEquals("Source", exampleMacro.getSelectedTab());
        assertFalse(exampleMacro.isExampleDisplayed());
        assertEquals("Some **example** code", exampleMacro.getSourceText());
    }
}
