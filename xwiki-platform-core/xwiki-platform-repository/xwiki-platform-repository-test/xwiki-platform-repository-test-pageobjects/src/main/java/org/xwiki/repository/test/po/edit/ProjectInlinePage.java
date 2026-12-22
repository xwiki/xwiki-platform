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
package org.xwiki.repository.test.po.edit;

import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.xwiki.repository.test.po.ProjectPage;
import org.xwiki.test.ui.po.InlinePage;

/**
 * Represents the page of a project, in edit mode.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 */
public class ProjectInlinePage extends InlinePage
{
    @FindBy(id = "ExtensionCode.ProjectClass_0_deprecated")
    private WebElement deprecatedCheckBox;

    /**
     * @param deprecated {@code true} to mark the project as deprecated
     */
    public void setDeprecated(boolean deprecated)
    {
        if (this.deprecatedCheckBox.isSelected() != deprecated) {
            this.deprecatedCheckBox.click();
        }
    }

    @Override
    public ProjectPage clickSaveAndView()
    {
        super.clickSaveAndView();

        return new ProjectPage();
    }
}
