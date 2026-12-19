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
package org.xwiki.ckeditor.test.po;

import java.util.function.Predicate;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.xwiki.test.ui.po.BaseElement;
import org.xwiki.wysiwyg.test.po.MacroDialogSelectModal;
import org.xwiki.wysiwyg.test.po.OfficeImporterDialog;
import org.xwiki.wysiwyg.test.po.image.ImageDialogEditModal;
import org.xwiki.wysiwyg.test.po.image.ImageDialogSelectModal;

/**
 * Represents the CKEditor tool bar.
 * 
 * @version $Id$
 * @since 15.5.1
 * @since 15.6RC1
 */
public class CKEditorToolBar extends BaseElement
{
    private static final String SOURCE = "source";

    private static final String UNDO = "undo";

    private static final String REDO = "redo";

    private static final String MAXIMIZE = "maximize";

    private static final String CLASS = "class";

    protected final WebElement container;

    protected final CKEditor editor;

    /**
     * Create a new tool bar instance for the given editor.
     * 
     * @param editor the editor that owns the tool bar
     */
    public CKEditorToolBar(CKEditor editor)
    {
        this.editor = editor;
        this.container = findContainer(editor);
    }

    /**
     * Click the numbered list action, by first unfolding the list menu and selecting the numbered list item.
     *
     * @since 15.10.9
     * @since 16.3.0RC1
     */
    public void clickNumberedList()
    {
        clickButton("lists");
        WebElement subMenuFrame = getDriver().findElement(By.cssSelector("iframe.cke_panel_frame"));

        try {
            getDriver().switchTo().frame(subMenuFrame);
            getDriver().findElement(By.className("cke_menubutton__toolbar_numberedlist")).click();
        } finally {
            getDriver().switchTo().parentFrame();
        }
    }

    /**
     * Click the bold button and wait for its state to be toggled.
     *
     * @return this tool bar instance
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public CKEditorToolBar bold()
    {
        return toggleButton("bold");
    }

    /**
     * Click the italic button and wait for its state to be toggled.
     *
     * @return this tool bar instance
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public CKEditorToolBar italic()
    {
        return toggleButton("italic");
    }

    /**
     * Click the underline entry of the basic styles menu (the underline action has no dedicated tool bar button).
     *
     * @return this tool bar instance
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public CKEditorToolBar underline()
    {
        clickMenuItem("basicstyles", "underline");
        return this;
    }

    /**
     * Click one of the text alignment buttons (available only when the justify plugin is enabled) and wait for it to be
     * toggled on.
     *
     * @param alignment the text alignment: {@code left}, {@code center}, {@code right} or {@code block} (justify)
     * @return this tool bar instance
     * @since 19.0.0RC1
     */
    public CKEditorToolBar alignText(String alignment)
    {
        return clickButtonAndWaitUntilToggledOn("justify" + alignment);
    }

    /**
     * Click one of the text direction buttons (available only when the bidi plugin is enabled) and wait for it to be
     * toggled on.
     *
     * @param rightToLeft {@code true} for the text direction from right to left, {@code false} for the text direction
     *     from left to right
     * @return this tool bar instance
     * @since 19.0.0RC1
     */
    public CKEditorToolBar setTextDirection(boolean rightToLeft)
    {
        return clickButtonAndWaitUntilToggledOn(rightToLeft ? "bidirtl" : "bidiltr");
    }

    /**
     * Pick a color from the text color panel (available only when the colorbutton plugin is enabled), to apply it to
     * the selected text.
     *
     * @param color the color to pick, as hexadecimal RGB code without the leading {@code #} (e.g. {@code C0392B}), as
     *     listed in the color panel
     * @return this tool bar instance
     * @since 19.0.0RC1
     */
    public CKEditorToolBar setTextColor(String color)
    {
        pickColor("textcolor", color);
        return this;
    }

    /**
     * Pick a color from the background color panel (available only when the colorbutton plugin is enabled), to apply
     * it to the selected text.
     *
     * @param color the color to pick, as hexadecimal RGB code without the leading {@code #} (e.g. {@code F1C40F}), as
     *     listed in the color panel
     * @return this tool bar instance
     * @since 19.0.0RC1
     */
    public CKEditorToolBar setBackgroundColor(String color)
    {
        pickColor("bgcolor", color);
        return this;
    }

    private CKEditorToolBar clickButtonAndWaitUntilToggledOn(String feature)
    {
        clickButton(feature);
        getDriver().waitUntilCondition(driver -> isButtonToggledOn(feature));
        return this;
    }

    private void pickColor(String button, String color)
    {
        clickButton(button);
        WebElement panelFrame = waitForOpenedPanelFrame();
        try {
            getDriver().switchTo().frame(panelFrame);
            By colorBox = By.cssSelector(String.format("a.cke_colorbox[data-value$='%s' i]", color));
            // The text color and background color panels share the same frame, where only the color palette of the
            // clicked button is displayed.
            getDriver().waitUntilCondition(driver -> getDriver().findElementsWithoutWaiting(colorBox).stream()
                .filter(WebElement::isDisplayed).findFirst().orElse(null)).click();
        } finally {
            getDriver().switchTo().parentFrame();
        }
        // The panel is closed after a color is picked.
        getDriver().waitUntilCondition(driver -> !panelFrame.isDisplayed());
    }

    /**
     * Insert an Info Box using the Insert menu, and wait for the inserted info macro to be rendered. The info macro
     * is inserted with a default content, and the caret is placed at the start of this content.
     *
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public void insertInfoBox()
    {
        this.editor.runAndWaitForContentRefresh(() -> clickInsertMenuItem("infoBox"));
    }

    /**
     * Open the macro selection modal using the Other Macros entry of the Insert menu. Submitting the macro edit modal
     * that follows waits for the inserted macro to be rendered.
     *
     * @return the page object for the macro selection modal
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public MacroDialogSelectModal insertOtherMacro()
    {
        clickInsertMenuItem("xwiki-macro");
        return new MacroDialogSelectModal(this.editor::runAndWaitForContentRefresh).waitUntilReady();
    }

    /**
     * Open the office importer modal using the Insert menu. The office server must be connected, otherwise the menu
     * entry is disabled.
     *
     * @return the page object for the office importer modal
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public OfficeImporterDialog importOfficeFile()
    {
        clickInsertMenuItem("officeImporter");
        return new OfficeImporterDialog();
    }

    /**
     * Open the special character dialog using the Insert menu.
     *
     * @return the page object for the special character dialog
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public SpecialCharacterDialog insertSpecialCharacter()
    {
        clickInsertMenuItem("specialchar");
        return new SpecialCharacterDialog();
    }

    /**
     * Open the emoji panel using the dedicated tool bar button.
     *
     * @return the page object for the emoji panel
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public EmojiPanel openEmojiPanel()
    {
        clickButton("emojipanel");
        return new EmojiPanel(waitForOpenedPanelFrame());
    }

    private void clickInsertMenuItem(String item)
    {
        clickMenuItem("insert", item);
    }

    private void clickMenuItem(String menu, String item)
    {
        clickButton(menu);
        WebElement menuFrame = waitForOpenedPanelFrame();
        try {
            getDriver().switchTo().frame(menuFrame);
            // The tool bar menu items are prefixed in order to prevent conflicts with the context menu items.
            getDriver().findElement(By.className("cke_menubutton__toolbar_" + item)).click();
        } finally {
            getDriver().switchTo().parentFrame();
        }
        // The menu is closed after an item is clicked.
        getDriver().waitUntilCondition(driver -> !menuFrame.isDisplayed());
    }

    private CKEditorToolBar toggleButton(String feature)
    {
        boolean wasToggledOn = isButtonToggledOn(feature);
        clickButton(feature);
        getDriver().waitUntilCondition(driver -> isButtonToggledOn(feature) != wasToggledOn);
        return this;
    }

    /**
     * CKEditor keeps the panels (menus, drop downs) it has already opened in the DOM, hidden, so we need to look for
     * the one that is currently displayed.
     *
     * @return the frame of the currently opened panel
     */
    private WebElement waitForOpenedPanelFrame()
    {
        return getDriver().waitUntilCondition(driver -> getDriver()
            .findElementsWithoutWaiting(By.cssSelector("iframe.cke_panel_frame")).stream()
            .filter(WebElement::isDisplayed).findFirst().orElse(null));
    }

    protected WebElement findContainer(CKEditor editor)
    {
        return (WebElement) getDriver().executeScript("return CKEDITOR.instances[arguments[0]].ui.space('top').$;",
            editor.getName());
    }

    /**
     * Click on the CKEditor image button from the tool bar to insert an image (i.e. when there's no image selected in
     * the editing area).
     *
     * @return a page object for the image selection modal
     */
    public ImageDialogSelectModal insertImage()
    {
        clickImageButton();
        return new ImageDialogSelectModal();
    }

    /**
     * Click on the CKEditor image button from the tool bar when an image widget is on focus (i.e., the image modal will
     * be opened in edit mode).
     *
     * @return a page object for the image edit modal
     */
    public ImageDialogEditModal editImage()
    {
        clickImageButton();
        return new ImageDialogEditModal();
    }

    private void clickImageButton()
    {
        clickButton("image");
    }

    /**
     * Click on the link button from the tool bar to insert or edit a link.
     *
     * @return the page object to interact with the link modal
     */
    public LinkDialog insertOrEditLink()
    {
        clickButton("link");
        return new LinkDialog();
    }

    protected void clickButton(String feature)
    {
        getDriver().findElementWithoutWaiting(this.container, By.className("cke_button__" + feature)).click();
    }

    protected boolean hasButton(String feature, Predicate<WebElement> predicate)
    {
        return getDriver().findElementsWithoutWaiting(this.container, By.className("cke_button__" + feature)).stream()
            .anyMatch(predicate);
    }

    /**
     * Switch between the WYSIWYG and Source mode, using the dedicated tool bar button.
     */
    public void toggleSourceMode()
    {
        clickButton(SOURCE);
        // Wait for the conversion between HTML and wiki syntax (source) to be done.
        getDriver().waitUntilElementDisappears(this.container, By.cssSelector(".cke_button__source_icon.loading"));
    }

    /**
     * @return {@code true} if the Source button is present on the toolbar and is enabled, {@code false} otherwise
     */
    public boolean canToggleSourceMode()
    {
        return hasButton(SOURCE, sourceButton -> sourceButton.isDisplayed() && sourceButton.isEnabled());
    }

    /**
     * @return {@code true} if the editor is currently in Source mode, {@code false} otherwise
     * @since 16.10.12
     * @since 17.4.5
     * @since 17.8.0
     */
    public boolean isInSourceMode()
    {
        return isButtonToggledOn(SOURCE);
    }

    /**
     * Toggle the full screen mode by clicking the dedicated tool bar button.
     *
     * @since 16.10.12
     * @since 17.4.5
     * @since 17.8.0
     */
    public void toggleFullScreenMode()
    {
        clickButton(MAXIMIZE);
    }

    /**
     * @return {@code true} if the editor is currently in full screen mode, {@code false} otherwise
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public boolean isInFullScreenMode()
    {
        return isButtonToggledOn(MAXIMIZE);
    }

    /**
     * Opens the table properties dialog to insert a new table.
     *
     * @return the page object to interact with the table properties dialog
     * @since 16.8.0RC1
     * @since 16.4.4
     * @since 15.10.13
     */
    public TablePropertiesDialog insertTable()
    {
        clickButton("table");
        return new TablePropertiesDialog();
    }

    /**
     * @return the element containing the tool bar
     */
    protected WebElement getContainer()
    {
        return this.container;
    }

    /**
     * @return {@code true} if the Undo button is present on the toolbar and is enabled, {@code false} otherwise
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public boolean canUndo()
    {
        return isButtonToggledOff(UNDO);
    }

    /**
     * @return {@code true} if the Undo button is present on the toolbar and is disabled, {@code false} otherwise
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public boolean isUndoDisabled()
    {
        return isButtonDisabled(UNDO);
    }

    /**
     * Clicks the Undo button.
     *
     * @return this toolbar instance
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public CKEditorToolBar undo()
    {
        clickButton(UNDO);
        return this;
    }

    /**
     * @return {@code true} if the Redo button is present on the toolbar and is enabled, {@code false} otherwise
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public boolean canRedo()
    {
        return isButtonToggledOff(REDO);
    }

    /**
     * @return {@code true} if the Redo button is present on the toolbar and is disabled, {@code false} otherwise
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public boolean isRedoDisabled()
    {
        return isButtonDisabled(REDO);
    }

    /**
     * Clicks the Redo button.
     *
     * @return this toolbar instance
     * @since 17.10.2
     * @since 17.4.8
     * @since 16.10.16
     */
    public CKEditorToolBar redo()
    {
        clickButton(REDO);
        return this;
    }

    private boolean isButtonDisabled(String feature)
    {
        return hasButton(feature,
            button -> button.isDisplayed() && button.getAttribute(CLASS).contains("cke_button_disabled"));
    }

    private boolean isButtonToggledOn(String feature)
    {
        return hasButton(feature,
            button -> button.isDisplayed() && button.getAttribute(CLASS).contains("cke_button_on"));
    }

    private boolean isButtonToggledOff(String feature)
    {
        return hasButton(feature,
            button -> button.isDisplayed() && button.getAttribute(CLASS).contains("cke_button_off"));
    }
}
