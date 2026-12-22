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
package org.xwiki.repository.test.po;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.xwiki.administration.test.po.AdministrationSectionPage;

/**
 * @version $Id$
 * @since 4.2M1
 */
public class RepositoryAdminPage extends AdministrationSectionPage
{
    public static final String ADMINISTRATION_SECTION_ID = "Repository";

    @FindBy(id = "ExtensionCode.RepositoryConfigClass_0_defaultIdPrefix")
    private WebElement defaultIdPrefix;

    @FindBy(xpath = "//input[@type='submit'][@name='action_saveandcontinue']")
    private WebElement updateButton;

    @FindBy(id = "ExtensionCode.RepositoryConfigClass_0_allowManualDownloads")
    private WebElement allowManualDownloads;

    @FindBy(xpath = "//input[@type='submit'][@name='actionvalidateextenions']")
    private WebElement validateExtensionsButton;

    public static RepositoryAdminPage gotoPage()
    {
        AdministrationSectionPage.gotoPage(ADMINISTRATION_SECTION_ID);
        return new RepositoryAdminPage();
    }

    public RepositoryAdminPage()
    {
        super(ADMINISTRATION_SECTION_ID);
    }

    public void setDefaultIdPrefix(String defaultIdPrefix)
    {
        this.defaultIdPrefix.clear();
        this.defaultIdPrefix.sendKeys(defaultIdPrefix);
    }

    public String getDefaultIdPrefix()
    {
        return this.defaultIdPrefix.getAttribute("value");
    }

    public void clickUpdateButton()
    {
        this.updateButton.click();
    }

    /**
     * @param allowed {@code true} to accept extension downloads published by hand (attached file or download URL)
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public void setManualDownloadsAllowed(boolean allowed)
    {
        if (this.allowManualDownloads.isSelected() != allowed) {
            this.allowManualDownloads.click();
        }
    }

    /**
     * Save the configuration and wait until it's saved.
     *
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public RepositoryAdminPage clickUpdateButtonAndWait()
    {
        clickUpdateButton();
        waitForNotificationSuccessMessage("Saved");

        return this;
    }

    /**
     * Validate all the extensions of the repository and wait until it's done.
     *
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public RepositoryAdminPage validateExtensions()
    {
        this.validateExtensionsButton.click();
        getDriver().waitUntilElementIsVisible(By.xpath("//div[contains(@class, 'successmessage')"
            + " and contains(., 'Successfully validated extensions')]"));

        return new RepositoryAdminPage();
    }
}
