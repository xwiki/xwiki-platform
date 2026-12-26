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
package org.xwiki.blocknote.test.po;

import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.NonNull;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.remote.FileDetector;
import org.openqa.selenium.remote.LocalFileDetector;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.test.ui.po.BaseElement;
import org.xwiki.wysiwyg.test.po.MacroDialogEditModal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openqa.selenium.support.ui.ExpectedConditions.presenceOfNestedElementLocatedBy;
import static org.openqa.selenium.support.ui.ExpectedConditions.visibilityOfNestedElementsLocatedBy;

/**
 * Represents the BlockNote rich text area.
 *
 * @version $Id$
 * @since 18.1.0RC1
 */
public class BlockNoteRichTextArea extends BaseElement
{
    private static final By IMAGE = By.tagName("img");

    private static final By LINK = By.tagName("a");

    /**
     * The distance, in pixels, from the top left corner of a macro output to the point where it is clicked.
     */
    private static final int MACRO_OUTPUT_CLICK_INSET = 3;

    private static final String MACRO_BLOCK_CLASS = "xwiki-macro-block";

    @NonNull
    private WebElement container;

    /**
     * Create a new instance that can be used to interact with the specified BlockNote rich text area instance.
     *
     * @param container the rich text area container element
     */
    public BlockNoteRichTextArea(@NonNull WebElement container)
    {
        this.container = container;
        waitUntilContentEditable();
    }

    /**
     * Waits for the rich text area to be editable.
     *
     * @return this rich text area instance
     */
    public BlockNoteRichTextArea waitUntilContentEditable()
    {
        getDriver().waitUntilCondition(ExpectedConditions.domAttributeToBe(this.container, "contenteditable", "true"));
        return this;
    }

    /**
     * @return the inner text of the rich text area
     */
    public String getText()
    {
        return this.container.getText();
    }

    /**
     * @return the HTML content of the rich text area
     * @since 18.4.0RC1
     */
    public String getContent()
    {
        return this.container.getDomProperty("innerHTML");
    }

    /**
     * Clears the content of the rich text area.
     *
     * @return this rich text area instance
     */
    public BlockNoteRichTextArea clear()
    {
        this.container.clear();
        return this;
    }

    /**
     * Clicks on the rich text area.
     *
     * @return this rich text area instance
     */
    public BlockNoteRichTextArea click()
    {
        // Click on the top left corner of the rich text area to place the caret at the beginning of the content.
        getDriver().createActions().moveToElement(this.container, 0, 0).click().perform();
        waitUntilFocused();
        return this;
    }

    /**
     * Clicks in the middle of the specified block, e.g. to place the caret inside its text, and waits for the editor to
     * have its selection in that block.
     *
     * @param index the index of the block to click, starting from 0
     * @return this rich text area instance
     * @since 18.9.0RC1
     */
    public BlockNoteRichTextArea clickBlock(int index)
    {
        // Don't let the click give the focus to the editor. The browser moves the caret before the editor finds out
        // about it, and if the editor is updated in between, while handling the focus, it puts the caret back where it
        // was.
        focus();
        getBlock(index).click();
        waitUntilSelectionIsInBlock(index);
        return this;
    }

    /**
     * Waits until the editor has its selection in the specified block, or has the block itself selected.
     *
     * @param index the index of the block, starting from 0
     */
    private void waitUntilSelectionIsInBlock(int index)
    {
        String script = """
            const [richTextArea, block] = arguments;
            const view = richTextArea.editor.view;
            const {from, node} = view.state.selection;
            const selected = node ? view.nodeDOM(from) : view.domAtPos(from).node;
            return block.contains(selected) || (!!node && !!selected?.contains(block));
            """;
        // Look up the block each time because the editor can render it again when it's selected.
        getDriver().waitUntilCondition(
            driver -> (boolean) getDriver().executeScript(script, this.container, getBlock(index)));
    }

    /**
     * Simulate typing in the rich text area, at the current caret position. The rich text area is focused first, if
     * needed, which preserves the caret position (the start of the content if the editor has just been loaded).
     * 
     * @param keysToSend the sequence of keys to by typed
     * @return this rich text area instance
     */
    public BlockNoteRichTextArea sendKeys(CharSequence... keysToSend)
    {
        if (keysToSend.length > 0) {
            focus();
            // Unlike CKEditor, BlockNote has a single editable element, the root one, which has the focus wherever the
            // caret is, so this is always where the keys have to be sent.
            this.container.sendKeys(keysToSend);
        }
        return this;
    }

    /**
     * Appends a new paragraph at the end of the content and types the given keys in it.
     * <p>
     * Since BlockNote 0.51 the trailing block (the empty area at the bottom of the editor) is no longer a real,
     * editable paragraph but a non-editable decoration widget that inserts a new paragraph (and places the caret in it)
     * only when clicked. As a consequence we can't simply move the caret to the end of the content (e.g. with
     * {@code PAGE_DOWN}) and type, because the typed text would have no editable target and would be dropped. We have
     * to click the trailing block first to materialize a real paragraph.
     * <p>
     * An alternative way to insert an end-of-content new line is to move the caret to the end of the last line, then
     * press {@code ENTER}.
     *
     * @param keysToSend the sequence of keys to type in the new paragraph
     * @return this blocknote rich text area instance
     * @since 18.6.0RC1
     */
    public BlockNoteRichTextArea appendParagraph(CharSequence... keysToSend)
    {
        By trailingBlock = By.cssSelector(".bn-trailing-block");
        getDriver().waitUntilCondition(visibilityOfNestedElementsLocatedBy(this.container, trailingBlock));
        // When the trailing block is below the content (i.e., outside the viewport when the content is long) we need
        // to scroll first.
        WebElement trailingBlockElement = getDriver().scrollTo(this.container.findElement(trailingBlock));
        getDriver().createActions().click(trailingBlockElement).perform();
        return sendKeys(keysToSend);
    }

    /**
     * Focuses the rich text area, if it's not already focused, preserving the caret position.
     */
    private void focus()
    {
        // Use the editor API because it sets the browser selection from the editor selection, so that they match, and
        // because clicking could activate something from the edited content (e.g. select a macro).
        boolean alreadyFocused = (boolean) getDriver().executeScript("""
            const view = arguments[0].editor.view;
            const alreadyFocused = view.hasFocus();
            if (!alreadyFocused) {
              view.focus();
            }
            return alreadyFocused;
            """, this.container);
        if (!alreadyFocused) {
            waitUntilFocused();
        }
    }

    /**
     * Types in a form field from the edited content, e.g. a text input output by a macro.
     *
     * @param fieldName the name of the form field
     * @param keysToSend the keys to type in the form field
     * @return this rich text area instance
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public BlockNoteRichTextArea sendKeysToFormField(String fieldName, CharSequence... keysToSend)
    {
        this.container.findElement(By.name(fieldName)).sendKeys(keysToSend);
        return this;
    }

    /**
     * Clicks on the image with the specified index in the rich text area.
     *
     * @param index the index of the image to click, starting from 0
     * @return this rich text area instance
     * @since 18.3.0RC1
     */
    public BlockNoteRichTextArea clickImage(int index)
    {
        // Note that this doesn't wait for the image to be loaded: an image that is still being fetched (or that failed
        // to load, which some tests do on purpose) is already clickable, with the height of a single text line.
        WebElement image = getImage(index);
        getDriver().waitUntilCondition(ExpectedConditions.elementToBeClickable(image));
        image.click();
        return this;
    }

    /**
     * Returns the image with the specified index in the rich text area.
     *
     * @param index the index of the image to return, starting from 0
     * @return the image element
     * @since 18.6.0
     */
    public WebElement getImage(int index)
    {
        return this.container.findElements(IMAGE).get(index);
    }

    /**
     * Waits until the image with the specified index has been loaded successfully, i.e. until its size reflects the
     * image content rather than the size of a not yet loaded image. Don't call this for an image that is expected to
     * fail to load, e.g. one pointing to a missing attachment.
     *
     * @param index the index of the image to wait for, starting from 0
     * @return the image element
     * @since 18.7.0RC1
     */
    public WebElement waitUntilImageIsLoaded(int index)
    {
        getDriver().waitUntilCondition(driver -> {
            try {
                return (Boolean) getDriver()
                    .executeScript("return arguments[0].complete && arguments[0].naturalWidth > 0", getImage(index));
            } catch (StaleElementReferenceException | IndexOutOfBoundsException e) {
                // The editor is re-rendering the image, e.g. because its source has just been changed.
                return false;
            }
        });
        return getImage(index);
    }

    /**
     * Waits until all the images in the rich text area have been loaded successfully, including the ones that are part
     * of a macro output, such as the icon of an info box. Don't call this when an image is expected to fail to load.
     *
     * @return this rich text area instance
     * @since 18.9.0RC1
     */
    public BlockNoteRichTextArea waitUntilImagesAreLoaded()
    {
        int imageCount = this.container.findElements(IMAGE).size();
        for (int i = 0; i < imageCount; i++) {
            waitUntilImageIsLoaded(i);
        }
        return this;
    }

    /**
     * Double clicks on the macro with the specified index in the rich text area to open the macro edit modal.
     * 
     * @param index the index of the macro to double click, starting from 0
     * @return the opened macro edit modal
     * @since 18.3.0RC1
     */
    public MacroDialogEditModal doubleClickMacro(int index)
    {
        WebElement macro = getMacro(index);
        getDriver().createActions().moveToElement(macro, getOutputOffsetX(macro), getOutputOffsetY(macro))
            .doubleClick().perform();
        return new MacroDialogEditModal().waitUntilReady();
    }

    /**
     * Single clicks on the macro with the specified index in the rich text area to select it (node selection). This is
     * what makes the macro toolbar (e.g. the edit macro button) show up.
     *
     * @param index the index of the macro to select, starting from 0
     * @return this rich text area instance
     * @since 18.6.0
     */
    public BlockNoteRichTextArea selectMacro(int index)
    {
        WebElement macro = getMacro(index);
        getDriver().createActions().moveToElement(macro, getOutputOffsetX(macro), getOutputOffsetY(macro)).click()
            .perform();
        return this;
    }

    /**
     * Waits until the output of all the macro calls is displayed. The macro calls that are inserted or modified, by
     * the current user or by the other users editing the same content in realtime, are rendered asynchronously,
     * server-side, and their placeholder is displayed meanwhile.
     *
     * @return this rich text area instance
     * @since 19.0.0RC1
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public BlockNoteRichTextArea waitUntilMacrosAreRendered()
    {
        // The placeholder is displayed only for the macro calls that are not rendered yet. This has to change once the
        // placeholder is displayed also for the rendered macro calls that don't have a visible output (XWIKI-24062:
        // Macros without (visible) output are not visible in the BlockNote editor): the macro calls that are not
        // rendered yet must then be told apart by something else.
        getDriver().waitUntilCondition(
            driver -> this.container.findElements(By.className("xwiki-macro-placeholder")).isEmpty());
        return this;
    }

    private WebElement getMacro(int index)
    {
        // The click event listeners are registered on the macro output wrapper: the frame of a block macro, which holds
        // its editable areas, and the first child of the inline content section for an inline macro.
        return this.container.findElements(By.cssSelector("""
            .%s,
            .bn-inline-content-section[data-inline-content-type="xwikiInlineMacro"] > :first-child"""
            .formatted(MACRO_BLOCK_CLASS))).get(index);
    }

    // The output of a block macro is clicked near its top left corner rather than at its center, which can be inside
    // an editable area of the macro (e.g. the content of a box), where a click places the caret instead of selecting
    // the macro. An inline macro has no editable areas so it is clicked at its center, which keeps the click away from
    // the toolbar of a block macro selected below it. The offsets are relative to the center of the element.
    private int getOutputOffsetX(WebElement macro)
    {
        return isBlockMacro(macro) ? -Math.max(0, macro.getSize().getWidth() / 2 - MACRO_OUTPUT_CLICK_INSET) : 0;
    }

    private int getOutputOffsetY(WebElement macro)
    {
        return isBlockMacro(macro) ? -Math.max(0, macro.getSize().getHeight() / 2 - MACRO_OUTPUT_CLICK_INSET) : 0;
    }

    private boolean isBlockMacro(WebElement macro)
    {
        return String.valueOf(macro.getDomAttribute("class")).contains(MACRO_BLOCK_CLASS);
    }

    /**
     * Waits until the rich text area contains the specified plain text.
     * 
     * @param textFragment the text fragment to wait for
     * @return this rich text area instance
     * @since 18.4.0RC1
     */
    public BlockNoteRichTextArea waitUntilTextContains(String textFragment)
    {
        try {
            getDriver().waitUntilCondition(driver -> getText().contains(textFragment));
        } catch (Exception e) {
            String text = getText();
            assertTrue(text.contains(textFragment), "Unexpected content: " + text);
        }
        return this;
    }

    /**
     * Waits until the rich text area text is exactly the specified plain text.
     *
     * @param text the expected text, optionally including the position of the user cursors using the "%s" placeholder
     * @param cursors the list of users whose cursor position is displayed inside the edited content
     * @return this rich text area instance
     * @since 18.4.0RC1
     */
    public BlockNoteRichTextArea waitUntilTextIs(String text, String... cursors)
    {
        String expectedText = getExpectedText(text, cursors);
        try {
            getDriver().waitUntilCondition(driver -> expectedText.equals(getText()));
        } catch (Exception e) {
            assertEquals(expectedText, getText());
        }
        return this;
    }

    private String getExpectedText(String expectedText, String... cursors)
    {
        Object[] args = new Object[cursors.length];
        for (int i = 0; i < cursors.length; i++) {
            args[i] = "\u2060%n%s%n\u2060".formatted(cursors[i]);
        }
        return expectedText.formatted(args);
    }

    /**
     * Asserts that the rich text area text is exactly the specified plain text.
     *
     * @param expectedText the expected text, optionally including the position of the user cursors using the "%s"
     *            placeholder
     * @param cursors the list of users whose cursor position is displayed inside the edited content
     * @since 18.4.0RC1
     */
    public void assertTextIs(String expectedText, String... cursors)
    {
        assertEquals(getExpectedText(expectedText, cursors), getText());
    }

    /**
     * Waits until the rich text area is focused. This is especially needed when switching between browser tabs because:
     * <ul>
     * <li>when a browser tab becomes inactive its active element gets blurred (loses the focus)</li>
     * <li>when a browser tab becomes active its active element gets back the focus; however, this doesn't always happen
     * instantly; moreover, besides the focus, the selection (caret position) also needs to be restored; if you try to
     * send keys to the active element right after activating the tab they might be ignored</li>
     * </ul>
     * 
     * @return this rich text area instance
     * @since 18.4.0RC1
     */
    public BlockNoteRichTextArea waitUntilFocused()
    {
        // Wait for the rich text area to be focused for two consecutive ticks.
        String script = """
            const richTextArea = arguments[0];
            const selectionContainer = window.getSelection()?.getRangeAt(0)?.commonAncestorContainer;
            const focused = document.visibilityState === 'visible'
              && document.hasFocus()
              && richTextArea.contains(document.activeElement)
              && richTextArea.contains(selectionContainer);
            if (focused) {
              richTextArea.__focusCount = (richTextArea.__focusCount || 0) + 1;
              if (richTextArea.__focusCount > 1) {
                delete richTextArea.__focusCount;
                return true;
              } else {
                return false;
              }
            } else {
              delete richTextArea.__focusCount;
              return false;
            }
            """;
        getDriver().waitUntilCondition(driver -> (boolean) getDriver().executeScript(script, this.container));
        return this;
    }

    /**
     * Selects content with the keyboard. The specified range is relative to the start of the current line.
     *
     * @param offset how far from the start of the current line to move the caret (the selection start)
     * @param length the selection length (the distance from the selection start to the selection end)
     * @return this rich text area instance
     * @since 18.7.0RC1
     */
    public BlockNoteRichTextArea select(int offset, int length)
    {
        moveCaretTo(offset);
        if (length > 0) {
            sendKeys(Keys.chord(Keys.SHIFT, Keys.ARROW_RIGHT.toString().repeat(length)));
        }
        return this;
    }

    /**
     * Moves the caret with the keyboard at the specified offset from the start of the current line.
     *
     * @param offset how far from the start of the current line to move the caret
     * @return this rich text area instance
     * @since 18.8.0RC1
     */
    public BlockNoteRichTextArea moveCaretTo(int offset)
    {
        // The browser moves the caret on its own for the keys the editor doesn't handle, and the editor only learns
        // about it when the asynchronous selectionchange event fires. Keys sent in the same batch are processed before
        // that, against an outdated selection, which makes the editor swallow them (e.g. it discards an arrow key
        // because it still believes the caret is at the end of the line). So send HOME on its own and wait for the
        // editor to see the caret at the start of the line, before asking it to move further.
        sendKeys(Keys.HOME);
        waitUntilCaretIsAt(0);
        if (offset > 0) {
            sendKeys(Keys.ARROW_RIGHT.toString().repeat(offset));
            waitUntilCaretIsAt(offset);
        }
        return this;
    }

    /**
     * Waits until the editor sees the caret at the specified offset from the start of the line it is on.
     *
     * @param offset the expected offset of the caret from the start of its line
     */
    private void waitUntilCaretIsAt(int offset)
    {
        // Read the offset from the editor rather than from the DOM selection: the editor is the one lagging behind,
        // and thus the one we need to be in sync. Tiptap exposes its editor on the root editable element.
        String script = "return arguments[0].editor.view.state.selection.$from.parentOffset";
        getDriver().waitUntilCondition(
            driver -> ((Number) getDriver().executeScript(script, this.container)).intValue() == offset);
    }

    /**
     * Hovers the block with the specified index, in order to show its side menu.
     *
     * @param index the index of the block to hover, starting from 0
     * @return the side menu of the hovered block
     * @since 18.9.0RC1
     */
    public SideMenu hoverBlock(int index)
    {
        // A macro block is hovered on its output, rather than on its editable areas, whose blocks have their own side
        // menu.
        WebElement block = getBlock(index);
        WebElement target = block.findElements(By.className(MACRO_BLOCK_CLASS)).stream().findFirst().orElse(block);
        getDriver().createActions().moveToElement(target, getOutputOffsetX(target), getOutputOffsetY(target)).perform();
        return new SideMenu();
    }

    /**
     * @param index the index of the block, starting from 0, in document order: the blocks in the editable areas of a
     *            macro (its parameters and content edited in place) come after the macro
     * @return the element holding the content of the specified block (the macro output for a macro)
     * @since 18.9.0RC1
     */
    public WebElement getBlock(int index)
    {
        // A macro block draws its output, which holds its editable areas, in its own frame instead of the content of a
        // block.
        return this.container.findElements(By.cssSelector(".bn-block-content, .xwiki-macro-block-frame")).get(index);
    }

    /**
     * Pastes several files at once into the rich text area, as one transfer, at the caret.
     *
     * @param filePaths the paths of the files to paste, relative to the test resources
     * @return this rich text area instance
     * @throws URISyntaxException if one of the given files can't be located
     * @since 18.10.0RC1
     */
    public BlockNoteRichTextArea pasteFiles(String... filePaths) throws URISyntaxException
    {
        return insertFiles("paste", 0, filePaths);
    }

    /**
     * Drops several files at once over the rich text area, as one transfer, at the given offset of the line holding
     * the caret.
     *
     * @param offset how far from the start of that line the files land
     * @param filePaths the paths of the files to drop, relative to the test resources
     * @return this rich text area instance
     * @throws URISyntaxException if one of the given files can't be located
     * @since 18.10.0RC1
     */
    public BlockNoteRichTextArea dropFiles(int offset, String... filePaths) throws URISyntaxException
    {
        return insertFiles("drop", offset, filePaths);
    }

    /**
     * Inserts files using a synthetic event, because WebDriver can drag and drop DOM elements but not files, and
     * can't put one on the clipboard at all.
     *
     * @param eventType either {@code paste} or {@code drop}
     * @param offset where a drop lands, as an offset of the line holding the caret; ignored for a paste
     * @param filePaths the paths of the files to insert, relative to the test resources
     * @return this rich text area instance
     * @throws URISyntaxException if one of the given files can't be located
     */
    private BlockNoteRichTextArea insertFiles(String eventType, int offset, String... filePaths)
        throws URISyntaxException
    {
        List<WebElement> fileInputs = new ArrayList<>();
        for (String filePath : filePaths) {
            fileInputs.add(loadFile(filePath));
        }
        String script = """
            const [editor, eventType, offset, fileInputs] = arguments;
            const dataTransfer = new DataTransfer();
            fileInputs.forEach((fileInput) => dataTransfer.items.add(fileInput.files[0]));
            const eventInit = {bubbles: true, cancelable: true};
            if (eventType === 'paste') {
                const paste = new ClipboardEvent('paste', eventInit);
                // Firefox ignores clipboardData passed to the constructor, so define it as an own property instead.
                Object.defineProperty(paste, 'clipboardData', {value: dataTransfer, configurable: true});
                editor.dispatchEvent(paste);
            } else {
                // Only a DOM range can turn the offset into the pixels the drop event needs.
                // An empty one has no rectangle, so measure a neighbouring character and take the edge at it.
                // Measure the paragraph holding the caret, since that's the line the offset refers to.
                const anchor = editor.ownerDocument.getSelection().anchorNode;
                const paragraph = (anchor.nodeType === Node.ELEMENT_NODE ? anchor : anchor.parentElement)
                    .closest('p');
                const text = paragraph.firstChild;
                const range = document.createRange();
                range.setStart(text, Math.max(offset - 1, 0));
                range.setEnd(text, Math.max(offset, 1));
                const {left, right, top, height} = range.getBoundingClientRect();
                editor.dispatchEvent(new DragEvent('drop', {...eventInit, clientX: offset > 0 ? right : left,
                    clientY: top + height / 2, dataTransfer}));
            }
            // The browser empties a real transfer once the event has been dispatched, so code that reads its items
            // after awaiting an upload gets nothing. Do the same, otherwise the test passes against a transfer no
            // browser ever hands the editor.
            dataTransfer.items.clear();
            fileInputs.forEach((fileInput) => fileInput.remove());
            """;
        getDriver().executeScript(script, this.container, eventType, offset, fileInputs);
        return this;
    }

    /**
     * Gets the file into the browser, which runs in a different container than the test, through a throwaway file
     * input. Same approach as the CKEditor page objects.
     *
     * @param filePath the path of the file to load, relative to the test resources
     * @return the file input holding the loaded file
     * @throws URISyntaxException if the given file can't be located
     */
    private WebElement loadFile(String filePath) throws URISyntaxException
    {
        FileDetector originalFileDetector = getDriver().getFileDetector();
        try {
            getDriver().setFileDetector(new LocalFileDetector());
            WebElement fileInput = (WebElement) getDriver().executeScript("""
                const fileInput = document.createElement('input');
                fileInput.type = 'file';
                document.body.append(fileInput);
                return fileInput;
                """);
            fileInput.sendKeys(Paths.get(getClass().getResource(filePath).toURI()).toFile().getAbsolutePath());
            return fileInput;
        } finally {
            getDriver().setFileDetector(originalFileDetector);
        }
    }

    /**
     * Waits for a link with the given label. Waiting for the text alone wouldn't do: the block BlockNote inserts
     * while uploading already shows the file name.
     *
     * @param label the expected link label
     * @return the link element
     * @since 18.10.0RC1
     */
    public WebElement waitUntilLinkIsPresent(String label)
    {
        By locator = By.xpath(".//a[normalize-space(.) = " + getUtil().escapeXPath(label) + "]");
        return getDriver().waitUntilCondition(presenceOfNestedElementLocatedBy(this.container, locator));
    }

    /**
     * Waits until the given number of links are present, whatever their labels. Needed when the labels can't be
     * predicted, e.g. the generated names several pasted files are attached under.
     *
     * @param count the number of links to wait for
     * @return this rich text area instance
     * @since 18.10.0RC1
     */
    public BlockNoteRichTextArea waitUntilLinkCountIs(int count)
    {
        getDriver().waitUntilCondition(
            driver -> this.container.findElements(LINK).size() == count);
        return this;
    }

    /**
     * Waits for a link, whatever its label. Needed when the label can't be predicted, e.g. the generated name a
     * pasted file is attached under.
     *
     * @return the link element
     * @since 18.10.0RC1
     */
    public WebElement waitUntilLinkIsPresent()
    {
        return getDriver().waitUntilCondition(presenceOfNestedElementLocatedBy(this.container, LINK));
    }

}
