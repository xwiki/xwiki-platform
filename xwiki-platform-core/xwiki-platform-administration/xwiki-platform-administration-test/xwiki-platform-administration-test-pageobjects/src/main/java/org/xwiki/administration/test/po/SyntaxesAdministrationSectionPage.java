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
package org.xwiki.administration.test.po;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;

/**
 * Represents the Syntaxes administration section (Editing category), where the syntaxes users can pick for their pages
 * are configured.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class SyntaxesAdministrationSectionPage extends AdministrationSectionPage
{
    private static final String SECTION_ID = "Syntaxes";

    /**
     * The section has two forms, the default syntax one and this one, each with its own save button.
     */
    private static final By DISABLED_SYNTAXES_FORM = By.id("syntaxes_Rendering.RenderingConfigClass");

    /**
     * Default constructor.
     */
    public SyntaxesAdministrationSectionPage()
    {
        super(SECTION_ID);
    }

    /**
     * Open the Syntaxes administration section.
     *
     * @return the Syntaxes administration section
     */
    public static SyntaxesAdministrationSectionPage gotoPage()
    {
        AdministrationSectionPage.gotoPage(SECTION_ID);
        return new SyntaxesAdministrationSectionPage();
    }

    /**
     * @param syntaxId the identifier of a syntax (e.g. {@code xhtml/1.0})
     * @return {@code true} if the syntax is not ticked in the list of disabled syntaxes, {@code false} otherwise
     */
    public boolean isSyntaxEnabled(String syntaxId)
    {
        return !getDisabledSyntaxCheckBox(syntaxId).isSelected();
    }

    /**
     * Enable the given syntax, by un-ticking it from the list of disabled syntaxes, and save the disabled syntaxes.
     *
     * @param syntaxId the identifier of the syntax to enable (e.g. {@code xhtml/1.0})
     */
    public void enableSyntax(String syntaxId)
    {
        WebElement checkBox = getDisabledSyntaxCheckBox(syntaxId);
        if (checkBox.isSelected()) {
            checkBox.click();
        }
        WebElement saveButton =
            getDriver().findElement(DISABLED_SYNTAXES_FORM).findElement(By.cssSelector("input[type='submit']"));
        // The button submits the form, which reloads the administration section.
        getDriver().addPageNotYetReloadedMarker();
        saveButton.click();
        getDriver().waitUntilPageIsReloaded();
    }

    private WebElement getDisabledSyntaxCheckBox(String syntaxId)
    {
        return getDriver().findElement(DISABLED_SYNTAXES_FORM).findElement(By.cssSelector(String.format(
            "input[type='checkbox'][name='Rendering.RenderingConfigClass_0_disabledSyntaxes'][value='%s']", syntaxId)));
    }
}
