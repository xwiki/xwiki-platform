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
package org.xwiki.edit.test.po;

import java.util.List;
import java.util.Locale;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.xwiki.test.ui.po.ViewPage;

/**
 * Represents the in-place editor for a wiki page.
 * 
 * @version $Id$
 * @since 12.10.6
 * @since 13.2RC1
 */
public class InplaceEditablePage extends ViewPage
{
    private static final By TITLE_INPUT = By.id("document-title-input");

    private static final By EDIT_LOCK_CONFIRMATION = By.cssSelector(".force-edit-lock-modal.in .modal-body");

    private static final String ARIA_DESCRIBEDBY = "aria-describedby";

    private static final String SAVED_MESSAGE = "Saved";

    @FindBy(id = "commentinput")
    private WebElement versionSummaryInput;

    /**
     * Click on the Edit button and wait for the in-place editor to load.
     * 
     * @return this page object
     */
    public InplaceEditablePage editInplace()
    {
        edit();
        return waitForInplaceEditor();
    }

    /**
     * Clicks on the edit link for the specified section and waits for the in-place editor to be load.
     * 
     * @param sectionNumber indicates the section to edit
     * @return this page object
     */
    public InplaceEditablePage editSectionInplace(int sectionNumber)
    {
        editSection(sectionNumber);
        waitForInplaceEditor();
        return this;
    }

    /**
     * Click on the Translate button and wait for the in-place editor to load.
     * 
     * @return this page object
     */
    public InplaceEditablePage translateInplace()
    {
        getTranslateButton().click();
        return waitForInplaceEditor();
    }

    /**
     * Click on the Translate button without waiting for the in-place editor, e.g. because the translation is locked by
     * another user and thus the edit lock confirmation is expected instead.
     * 
     * @return this page object
     * @since 17.10.15
     * @since 18.4.8
     * @since 18.8.0RC1
     */
    public InplaceEditablePage clickTranslate()
    {
        getTranslateButton().click();
        return this;
    }

    /**
     * Wait for the modal asking the user to confirm that they want to take over the edit lock held by another user.
     * 
     * @return the message displayed by the edit lock confirmation modal
     * @since 17.10.15
     * @since 18.4.8
     * @since 18.8.0RC1
     */
    public String waitForEditLockConfirmation()
    {
        getDriver().waitUntilElementIsVisible(EDIT_LOCK_CONFIRMATION);
        return getDriver().findElement(EDIT_LOCK_CONFIRMATION).getText();
    }

    /**
     * Hover the Translate button and wait for its popover.
     *
     * @return the title of the popover displayed when hovering the Translate button, i.e. the button tooltip
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public String getTranslateButtonHint()
    {
        getDriver().createActions().moveToElement(getTranslateButton()).perform();
        return getPopoverOf(getTranslateButton()).findElement(By.className("popover-title")).getText();
    }

    /**
     * Wait for the popover displayed below the page title input when starting to translate the page.
     *
     * @return the hint displayed below the page title input
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public String getDocumentTitleHint()
    {
        return getPopoverOf(getDriver().findElement(TITLE_INPUT)).findElement(By.className("popover-content"))
            .getText();
    }

    private WebElement getPopoverOf(WebElement element)
    {
        // Bootstrap links the element to its popover once the popover is shown.
        getDriver().waitUntilCondition(driver -> element.getDomAttribute(ARIA_DESCRIBEDBY) != null);
        By popover = By.id(element.getDomAttribute(ARIA_DESCRIBEDBY));
        getDriver().waitUntilElementIsVisible(popover);
        return getDriver().findElement(popover);
    }

    /**
     * Switch to the given locale using the Languages menu of the drawer, and wait for the page to be reloaded.
     *
     * @param locale the locale to switch to
     * @return the page object for the reloaded page
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public InplaceEditablePage switchToLocale(Locale locale)
    {
        getDriver().addPageNotYetReloadedMarker();
        clickLocale(locale);
        getDriver().waitUntilPageIsReloaded();
        return new InplaceEditablePage();
    }

    /**
     * Wait until the in-place editor is editing the document translation for the given locale. Needed when switching
     * from editing one translation to editing another (e.g. from the original translation to a new one), because
     * {@link #waitForInplaceEditor()} returns right away in that case, while the editor is still switching.
     * 
     * @param locale the locale of the translation being edited, the empty string for the default translation
     * @return this page object
     * @since 17.10.15
     * @since 18.4.8
     * @since 18.8.0RC1
     */
    public InplaceEditablePage waitForEditedLocale(String locale)
    {
        getDriver().waitUntilElementHasAttributeValue(By.tagName("html"), "data-xwiki-locale", locale);
        return this;
    }

    /**
     * Wait until the user can interact with the in-place editor.
     * 
     * @return this page object
     */
    public InplaceEditablePage waitForInplaceEditor()
    {
        // The loading class is not added immediately when the Edit button is clicked (because the code of the in-place
        // editor is fetched on demand) so we need to also wait for something that stays after the in-place editor is
        // ready.
        getDriver().waitUntilElementsAreVisible(
            new By[] {By.cssSelector(".xcontent.form"), By.cssSelector("#xwikicontent:not(.loading)")}, true);
        return this;
    }

    /**
     * Sets the page title.
     * 
     * @param title the new page title
     * @return this page object
     */
    public InplaceEditablePage setDocumentTitle(String title)
    {
        WebElement titleInput = getDriver().findElement(TITLE_INPUT);
        titleInput.clear();
        titleInput.sendKeys(title);
        return this;
    }

    /**
     * Moves the focus to the page title input, e.g. to take the focus away from the content editor.
     *
     * @return this page object
     * @since 18.9.0RC1
     */
    public InplaceEditablePage focusDocumentTitle()
    {
        getDriver().findElement(TITLE_INPUT).click();
        return this;
    }

    /**
     * Takes the focus away from the page title input, e.g. to hide the text cursor before taking a screenshot.
     *
     * @return this page object
     * @since 19.0.0RC1
     */
    public InplaceEditablePage blurDocumentTitle()
    {
        getDriver().executeScript("arguments[0].blur()", getDriver().findElement(TITLE_INPUT));
        return this;
    }

    /**
     * @return the element holding the page title, or the page title input while editing in-place, e.g. to take a
     *         screenshot of it
     * @since 19.0.0RC1
     */
    public WebElement getDocumentTitleContainer()
    {
        return getDriver().findElement(By.id("document-title"));
    }

    @Override
    public String getDocumentTitle()
    {
        List<WebElement> titleInput = getDriver().findElementsWithoutWaiting(TITLE_INPUT);
        if (titleInput.isEmpty()) {
            // View mode.
            return super.getDocumentTitle();
        } else {
            // Edit (in-place) mode.
            return titleInput.get(0).getDomProperty("value");
        }
    }

    /**
     * @return {@code true} if the document title input has an invalid value (e.g. empty value when document titles are
     *         mandatory), {@code false} otherwise
     */
    public boolean isDocumentTitleInvalid()
    {
        return !getDriver().findElementsWithoutWaiting(By.cssSelector("input#document-title-input:invalid")).isEmpty();
    }

    /**
     * @return the message displayed when the document title validation fails
     */
    public String getDocumentTitleValidationMessage()
    {
        return getDriver().findElement(TITLE_INPUT).getDomProperty("validationMessage");
    }

    /**
     * @return the value displayed in the document title input when there's no value set by the user
     */
    public String getDocumentTitlePlaceholder()
    {
        return getDriver().findElement(TITLE_INPUT).getDomAttribute("placeholder");
    }

    /**
     * Sets the value of the version summary field.
     * 
     * @param versionSummary the new version summary
     * @return this page object
     */
    public InplaceEditablePage setVersionSummary(String versionSummary)
    {
        this.versionSummaryInput.clear();
        this.versionSummaryInput.sendKeys(versionSummary);
        return this;
    }

    /**
     * Clicks on the Cancel button and waits for the page to be rendered in view mode.
     * 
     * @return this page object
     */
    public InplaceEditablePage cancel()
    {
        clickActionButton("cancel");
        return waitForView();
    }

    /**
     * Clicks on the Save button and waits for the save confirmation message.
     * 
     * @return this page object
     */
    public InplaceEditablePage save()
    {
        return save(true);
    }

    /**
     * Clicks on the Save button and maybe waits for the save confirmation message.
     * 
     * @param wait whether to wait or not for the save success confirmation
     * @return this page object
     */
    public InplaceEditablePage save(boolean wait)
    {
        return save(wait ? SAVED_MESSAGE : null);
    }

    /**
     * Clicks on the Save button and waits for the specified save confirmation message.
     * 
     * @param expectedSuccessMessage the save success confirmation to wait for
     * @return this page object
     * @since 13.2
     * @since 12.10.6
     */
    public InplaceEditablePage save(String expectedSuccessMessage)
    {
        clickActionButton("saveandcontinue");
        if (expectedSuccessMessage != null) {
            waitForNotificationSuccessMessage(expectedSuccessMessage);
        }
        return this;
    }

    /**
     * Clicks on the Save and View button and waits for the page to be rendered in view mode.
     * 
     * @return this page object
     */
    public InplaceEditablePage saveAndView()
    {
        return saveAndView(true);
    }

    /**
     * Clicks on the Save and View button and maybe waits for the page to be rendered in view mode.
     * 
     * @param wait whether to wait or not for the save success confirmation
     * @return this page object
     */
    public InplaceEditablePage saveAndView(boolean wait)
    {
        return saveAndView(wait ? SAVED_MESSAGE : null);
    }

    /**
     * Clicks on the Save and View button and waits for the specified save confirmation message and for the page to be
     * rendered in view mode.
     * 
     * @param expectedSuccessMessage the save success confirmation to wait for
     * @return this page object
     * @since 13.2
     * @since 12.10.6
     */
    public InplaceEditablePage saveAndView(String expectedSuccessMessage)
    {
        clickActionButton("save");
        if (expectedSuccessMessage != null) {
            waitForNotificationSuccessMessage(expectedSuccessMessage);
            return waitForView();
        }
        return this;
    }

    /**
     * Waits for the page to be rendered in view mode, usually after a Save &amp; View or Cancel operation.
     * 
     * @return this page object
     */
    public InplaceEditablePage waitForView()
    {
        getDriver().waitUntilElementIsVisible(By.cssSelector(".xcontent:not(.form)"));
        return this;
    }

    private void clickActionButton(String actionName)
    {
        By actionButtonLocator = By.cssSelector("input[name='action_" + actionName + "']");
        getDriver().waitUntilCondition(ExpectedConditions.elementToBeClickable(actionButtonLocator));
        getDriver().findElement(actionButtonLocator).click();
    }
}
