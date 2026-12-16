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
package org.xwiki.user.test.po;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.xwiki.test.ui.po.BasePage;
import org.xwiki.test.ui.po.ConfirmationBox;

/**
 * User profile, change avatar action.
 */
public class ChangeAvatarPage extends BasePage
{
    @FindBy(xpath = "//input[@id='attachfile']")
    private WebElement avatarInput;

    @FindBy(xpath = "//*[@id='uploadAttachment']//input[@type='submit']")
    private WebElement submitButton;

    @FindBy(xpath = "//*[@id='attachment-picker-close']")
    private WebElement cancelButton;

    public void setAvatarImage(String filePath)
    {
        this.avatarInput.sendKeys(filePath);
    }

    public void submit()
    {
        this.submitButton.click();
    }

    public void cancel()
    {
        this.cancelButton.click();
    }

    /**
     * Deletes an attachment from the gallery, confirming the deletion, and waits until it is removed.
     *
     * @param attachmentName the name of the attachment to delete
     * @since 19.0.0RC1
     */
    public void deleteAttachment(String attachmentName)
    {
        getDriver().findElement(By.xpath(getAttachmentBoxXPath(attachmentName)
            + "//*[contains(@class, 'tool') and contains(@class, 'delete')]")).click();
        new ConfirmationBox().clickYes();
        getDriver().waitUntilCondition(driver -> !hasAttachment(attachmentName));
    }

    /**
     * @param attachmentName the name of an attachment
     * @return {@code true} if the gallery displays the attachment, {@code false} otherwise
     * @since 19.0.0RC1
     */
    public boolean hasAttachment(String attachmentName)
    {
        return !getDriver().findElementsWithoutWaiting(By.xpath(getAttachmentBoxXPath(attachmentName))).isEmpty();
    }

    private String getAttachmentBoxXPath(String attachmentName)
    {
        return "//*[contains(@class, 'gallery_attachmentbox') and .//*[contains(@class, 'gallery_attachmenttitle')"
            + " and @title = '" + attachmentName + "']]";
    }
}
