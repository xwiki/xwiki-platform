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

import java.util.List;

import org.openqa.selenium.By;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.repository.test.po.edit.ProjectInlinePage;
import org.xwiki.test.ui.po.ViewPage;

/**
 * Represents the page of a project, in view mode.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 */
public class ProjectPage extends ViewPage
{
    /**
     * @param pageName the name of the project page, located in the space holding the extensions
     * @return the project page
     */
    public static ProjectPage gotoPage(String pageName)
    {
        getUtil().gotoPage(new LocalDocumentReference(List.of("Extension", pageName), "WebHome"));

        return new ProjectPage();
    }

    /**
     * @return {@code true} if the page warns that the project is deprecated
     */
    public boolean isDeprecated()
    {
        return !getDriver().findElementsWithoutWaiting(By.cssSelector(".projectDeprecated")).isEmpty();
    }

    @Override
    protected ProjectInlinePage createInlinePage()
    {
        return new ProjectInlinePage();
    }
}
