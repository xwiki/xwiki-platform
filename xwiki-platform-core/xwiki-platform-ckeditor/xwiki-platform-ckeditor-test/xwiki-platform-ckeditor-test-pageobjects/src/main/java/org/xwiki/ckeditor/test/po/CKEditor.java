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

import java.time.Duration;
import java.util.Objects;

import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.test.ui.XWikiWebDriver;
import org.xwiki.test.ui.po.BaseElement;

/**
 * Models a CKEditor instance.
 *
 * @version $Id$
 * @since 1.13
 */
public class CKEditor extends BaseElement
{
    /**
     * The editor field name.
     */
    private final String name;

    /**
     * The value of the refresh counter after the last content refresh waited for by a page object action, shared by
     * all the rich text area page objects of this editor so that none of them waits again for that refresh.
     */
    private String awaitedRefreshCounter;

    /**
     * Create a new instance that can be used to interact with the specified CKEditor instance.
     * 
     * @param name the editor field name
     */
    public CKEditor(String name)
    {
        this.name = name;
    }

    /**
     * @return the name of this editor instance (usually matches the name of the form field the editor is attached to)
     */
    public String getName()
    {
        return this.name;
    }

    /**
     * Waits for CKEditor to load.
     *
     * @return this editor instance
     */
    public CKEditor waitToLoad()
    {
        StringBuilder script = new StringBuilder();
        script.append("const name = arguments[0];\n");
        script.append("const callback = arguments[1];\n");
        script.append("require(['deferred!ckeditor'], ckeditorPromise => {\n");
        script.append("  ckeditorPromise.done(ckeditor => {\n");
        script.append("    // In case the editor instance is not ready yet.\n");
        script.append("    const handler = ckeditor.on('instanceReady', event => {\n");
        script.append("      if (name === event.editor.name) {\n");
        script.append("        handler.removeListener();\n");
        script.append("        callback();\n");
        script.append("      }\n");
        script.append("    });\n");
        script.append("    // In case the editor instance is ready.\n");
        script.append("    ckeditor.instances[name]?.status === 'ready' && callback();\n");
        script.append("  });\n");
        script.append("});\n");

        XWikiWebDriver driver = getDriver();
        driver.manage().timeouts().scriptTimeout(Duration.ofSeconds(10));
        driver.executeAsyncScript(script.toString(), this.name);

        return this;
    }

    /**
     * @return the page object used to interact with the CKEditor tool bar
     * @since 15.5.1
     * @since 15.6RC1
     */
    public CKEditorToolBar getToolBar()
    {
        return new CKEditorToolBar(this);
    }

    /**
     * @return the page object used to interact with the CKEditor balloon tool bar
     * @since 15.10.6
     * @since 16.0.0RC1
     */
    public CKEditorBalloonToolBar getBalloonToolBar()
    {
        return new CKEditorBalloonToolBar(this);
    }

    /**
     * @return the rich text area
     */
    public RichTextAreaElement getRichTextArea()
    {
        return getRichTextArea(true);
    }

    /**
     * @param wait whether to wait or not for the content to be editable
     * @return the rich text area
     */
    public RichTextAreaElement getRichTextArea(boolean wait)
    {
        return new RichTextAreaElement(this, wait);
    }

    /**
     * @return the value of the refresh counter after the last content refresh waited for by a page object action, or
     *         {@code null} if there was none
     */
    String getAwaitedRefreshCounter()
    {
        return this.awaitedRefreshCounter;
    }

    /**
     * Run an action that refreshes the edited content, such as inserting or updating a macro (macros are rendered
     * server-side), and wait for that refresh.
     *
     * @param action the action to run
     */
    void runAndWaitForContentRefresh(Runnable action)
    {
        RichTextAreaElement textArea = getRichTextArea(false);
        String refreshCounter = textArea.getRefreshCounter();
        action.run();
        getDriver().waitUntilCondition(driver -> !Objects.equals(refreshCounter, textArea.getRefreshCounter()));
        this.awaitedRefreshCounter = textArea.getRefreshCounter();
    }

    /**
     * @return the source text area, but you need to switch to Source first
     */
    public WebElement getSourceTextArea()
    {
        WebElement sourceTextArea =
            (WebElement) getDriver().executeScript("return CKEDITOR.instances[arguments[0]].editable().$;", this.name);
        getDriver().waitUntilCondition(ExpectedConditions.domPropertyToBe(sourceTextArea, "readOnly", "false"));
        return sourceTextArea;
    }

    /**
     * @return the edited source, but you need to switch to Source first
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public String getSource()
    {
        return getSourceTextArea().getDomProperty("value");
    }

    /**
     * @return the offset in the edited source where the selection starts, but you need to switch to Source first
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public int getSourceSelectionStart()
    {
        return Integer.parseInt(getSourceTextArea().getDomProperty("selectionStart"));
    }

    /**
     * @return the offset in the edited source where the selection ends, but you need to switch to Source first
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public int getSourceSelectionEnd()
    {
        return Integer.parseInt(getSourceTextArea().getDomProperty("selectionEnd"));
    }

    /**
     * @return the source text that is currently selected, but you need to switch to Source first
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public String getSourceSelectedText()
    {
        return getSource().substring(getSourceSelectionStart(), getSourceSelectionEnd());
    }

    /**
     * Clicks at the bottom of the space reserved for the edited source, which is below the last line when the source is
     * short, and types the given keys wherever the click has put the focus. You need to switch to Source first.
     *
     * @param keys the keys to type
     * @since 19.0.0RC1
     * @since 18.10.3
     */
    public void clickAtSourceBottomAndType(CharSequence... keys)
    {
        // Wait for the source to be editable.
        getSourceTextArea();
        WebElement container = getContentContainer();
        int bottomOffset = container.getSize().getHeight() / 2 - 10;
        getDriver().createActions().moveToElement(container, 0, bottomOffset).click().perform();
        getDriver().switchTo().activeElement().sendKeys(keys);
    }

    protected WebElement getContentContainer()
    {
        return (WebElement) getDriver()
            .executeScript("return CKEDITOR.instances[arguments[0]].ui.contentsElement.$;", this.name);
    }

    /**
     * Marks every CKEditor instance on the current page as clean, so that leaving the page doesn't ask the user to
     * confirm that they want to discard their changes. Meant to be called when cleaning up after a test that may have
     * been interrupted in the middle of an edit: the confirmation dialog would otherwise block the next navigation,
     * including the navigation done by the tests that come after in the same browser session.
     *
     * @since 18.8.0RC1
     */
    public static void discardUnsavedChanges()
    {
        getUtil().getDriver()
            .executeScript("Object.values(window.CKEDITOR?.instances ?? {}).forEach(editor => editor.resetDirty());");
    }
}
