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
package org.xwiki.flamingo.test.docker;

import java.awt.Insets;
import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.WebElement;
import org.xwiki.index.tree.test.po.BreadcrumbTree;
import org.xwiki.index.tree.test.po.DocumentTreeElement;
import org.xwiki.livedata.test.po.LiveDataElement;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.docker.junit5.ScreenshotComparator;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.XWikiWebDriver;
import org.xwiki.test.ui.po.BreadcrumbElement;
import org.xwiki.test.ui.po.DrawerMenu;
import org.xwiki.test.ui.po.ViewPage;
import org.xwiki.test.ui.po.editor.WikiEditPage;
import org.xwiki.tree.test.po.TreeElement;

/**
 * Verify the styles of the skin by comparing screenshots of the page with reference screenshots committed in the test
 * resources (see {@link ScreenshotComparator}).
 * <p>
 * Each test covers one area of the skin styles, on a page of the {@code SkinVisualIT} space built to show all the
 * cases those styles handle. Those pages are provided by {@code xwiki-platform-flamingo-skin-test-content} and are
 * displayed with the Iceberg color theme and the Font Awesome icon theme, the defaults of XWiki Standard. When a
 * stylesheet is migrated, e.g. from LESS to CSS, generate the reference screenshots with the styles from before the
 * migration, by running the test with {@code -Dxwiki.test.ui.screenshots.update=true}, then check that the test
 * still passes with the migrated styles.
 * <p>
 * This test is not part of {@link AllIT}: it runs on an XWiki instance of its own, because the icon theme has to be
 * configured before the instance starts, while the other tests of the skin rely on the default icon theme.
 *
 * @version $Id$
 * @since 18.10.0RC1
 */
@UITest(properties = {
    // The icon theme has to be configured before the browser loads any page, because some icons, such as the one of
    // the section edit links, are rendered in the JavaScript of the skin, which the browser then keeps in its cache.
    "xwikiPropertiesAdditionalProperties=iconTheme=IconThemes.FontAwesome"
})
class SkinVisualIT
{
    private static final String SPACE = "SkinVisualIT";

    private static final LocalDocumentReference LONG_TITLE_PAGE =
        new LocalDocumentReference(List.of(SPACE, "Breadcrumbs"), "LongTitle");

    private static final LocalDocumentReference EDIT_PAGE = new LocalDocumentReference(SPACE, "Edit");

    private static final String LONG_TITLE = "Page with a title too long to fit on one line of the breadcrumb, even on "
        + "a line of its own and on a wide screen, so that its breadcrumb item has to wrap on more than one line, which "
        + "is the case the screenshot of the breadcrumb is meant to cover";

    @BeforeAll
    void beforeAll(TestUtils setup) throws Exception
    {
        // Only the users who can edit the pages see the section edit links.
        setup.loginAsSuperAdmin();
        setup.setWikiPreference("colorTheme", "FlamingoThemes.Iceberg");
    }

    /**
     * Verify the layout of the headings of all levels and of their section edit links, displayed at the end of the
     * heading row, including next to a floated box.
     */
    @Test
    @Order(1)
    void headings(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "Headings"));
        screenshots.assertMatches("headings", viewPage.getContentContainer());
    }

    /**
     * Verify the layout of the vertical menus, with their group headers and items, including the current item, the
     * current group and a group with a single item. It runs before the tests that move the mouse pointer, so that no
     * menu row is hovered.
     */
    @Test
    @Order(2)
    void verticalMenus(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "VerticalMenus"));
        screenshots.assertMatches("verticalMenus", viewPage.getContentContainer());
    }

    /**
     * Verify the layout of the panels: the title, the lists and the definition lists of a panel, a collapsible panel
     * with an expanded body, a panel with a radio button and a tree inside the navigation panel, with a current node
     * and long node labels. It runs before the tests that move the mouse pointer, so that no tree node is hovered.
     */
    @Test
    @Order(3)
    void panels(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "Panels"));
        TreeElement.getTreesInPageContent().forEach(TreeElement::waitForIt);
        screenshots.assertMatches("panels", viewPage.getContentContainer());
    }

    /**
     * Verify the layout of the drawer menu: the brand with the current user, the category headers, the menu items and
     * the separators.
     */
    @Test
    @Order(4)
    void drawer(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "Headings"));
        DrawerMenu drawerMenu = viewPage.getDrawerMenu();
        drawerMenu.show();
        screenshots.assertMatches("drawer", drawerMenu.getContainer());
    }

    /**
     * Verify the layout of a Live Data on a small screen: the property names and the filters are displayed as two
     * columns, the page size selector is hidden, and the actions that are otherwise only displayed on hover, in the
     * table and in the advanced panels, are always displayed.
     */
    @Test
    @Order(5)
    void liveDataSmallScreen(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "LiveData"));
        LiveDataElement liveData = new LiveDataElement("skinVisual");
        liveData.getTableLayout().waitUntilRowCountEqualsTo(2);
        setup.setBrowserWindowWidth(700);
        try {
            screenshots.assertMatches("liveData", viewPage.getContentContainer());

            liveData.openPropertiesPanel();
            liveData.openSortPanel();
            liveData.openFiltersPanel();
            // Capture the panels alone rather than the whole content, which no longer fits in the viewport once they
            // are open.
            screenshots.assertMatches("liveDataPanels", liveData.getAdvancedPanels());
        } finally {
            setup.maximizeBrowserWindow();
        }
    }

    /**
     * Verify the layout of the figures: the space between the image and its caption, the style of the caption and the
     * space below it, before the next figure and before the next paragraph.
     */
    @Test
    @Order(4)
    void figures(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "Figures"));
        screenshots.assertMatches("figures", viewPage.getContentContainer());
    }

    /**
     * Verify the layout of the breadcrumb: the separators, the tree toggles, the current page item that wraps because
     * it's too long to fit on one line, and the tree opened from an item.
     */
    @Test
    @Order(5)
    void breadcrumbs(TestUtils setup, ScreenshotComparator screenshots) throws Exception
    {
        setup.rest().savePage(new LocalDocumentReference(List.of(SPACE, "Breadcrumbs"), "WebHome"), "", "Breadcrumbs");
        setup.rest().savePage(LONG_TITLE_PAGE, "", LONG_TITLE);

        ViewPage viewPage = setup.gotoPage(LONG_TITLE_PAGE);
        BreadcrumbElement breadcrumb = viewPage.getBreadcrumb();
        screenshots.assertMatches("breadcrumb", breadcrumb.getContainer());

        // The tree opened from the current page item only shows the pages of this test, not the other pages of the
        // space.
        DocumentTreeElement tree = BreadcrumbTree.open(LONG_TITLE);
        screenshots.assertMatches("breadcrumbTree", tree.getElement());
    }

    /**
     * Verify the layout of the grid classes {@code full}, {@code half} and {@code third}, alone and combined with
     * {@code column}: on a large screen the halves and thirds take their share of the width and the columns are
     * displayed side by side, while on a small screen they all take the full width.
     */
    @Test
    @Order(6)
    void grid(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(new LocalDocumentReference(SPACE, "Grid"));
        screenshots.assertMatches("grid", viewPage.getContentContainer());

        setup.setBrowserWindowWidth(700);
        try {
            screenshots.assertMatches("gridSmallScreen", viewPage.getContentContainer());
        } finally {
            setup.maximizeBrowserWindow();
        }
    }

    /**
     * Verify the save bar of the edit form: docked below the editor, then fixed at the bottom of the window when the
     * editor doesn't fit in it, on a large screen and on a small screen where the fixed bar hides the comment and
     * autosave fields.
     */
    @Test
    @Order(7)
    void saveBar(TestUtils setup, ScreenshotComparator screenshots) throws Exception
    {
        // A page created by the test, because editing a page provided by an extension needs a confirmation.
        LocalDocumentReference saveBarPage = new LocalDocumentReference(SPACE, "SaveBar");
        setup.rest().savePage(saveBarPage, "Content of the page.", "Save bar");
        setup.gotoPage(saveBarPage, "edit", "editor=wiki");
        new WikiEditPage();
        XWikiWebDriver driver = setup.getDriver();
        screenshots.assertMatches("saveBar", driver.findElement(By.cssSelector(".bottom-editor")));

        Dimension windowSize = driver.manage().window().getSize();
        try {
            // A window too short for the editor, so that the save bar gets fixed at its bottom.
            driver.manage().window().setSize(new Dimension(windowSize.getWidth(), 500));
            screenshots.assertMatches("saveBarFixed", getFixedSaveBar(driver));

            setup.setBrowserWindowWidth(700);
            screenshots.assertMatches("saveBarFixedSmallScreen", getFixedSaveBar(driver));
        } finally {
            setup.maximizeBrowserWindow();
        }
    }

    /**
     * Verify the document title input displayed as an editable heading, filled and empty while mandatory, and the
     * action buttons of the editable properties, at rest, disabled, being edited, and focused.
     */
    @Test
    @Order(8)
    void editableTitleAndProperties(TestUtils setup, ScreenshotComparator screenshots) throws IOException
    {
        ViewPage viewPage = setup.gotoPage(EDIT_PAGE);
        WebElement content = viewPage.getContentContainer();
        // The heading overflows its container on the left, to align the input text with the content, and the
        // outline of the invalid input overflows it on the right.
        screenshots.assertMatches("editableTitle", content.findElement(By.id("document-title")),
            new Insets(5, 20, 5, 20));

        WebElement properties = content.findElement(By.id("editableProperties"));
        screenshots.assertMatches("editableProperties", properties);

        // The focused buttons look the same as the hovered ones, without depending on the mouse position.
        XWikiWebDriver driver = setup.getDriver();
        driver.executeScript("arguments[0].focus()", properties.findElement(By.className("editableProperty-edit")));
        screenshots.assertMatches("editablePropertyEditFocused", properties);
        driver.executeScript("arguments[0].focus()", properties.findElement(By.className("editableProperty-save")));
        screenshots.assertMatches("editablePropertySaveFocused", properties);
    }

    private WebElement getFixedSaveBar(XWikiWebDriver driver)
    {
        // The save bar is fixed or docked on scroll, depending on where its docked position is.
        driver.executeScript("window.scrollTo(0, 0); window.dispatchEvent(new Event('scroll'));");
        By fixedSaveBar = By.cssSelector(".sticky-buttons.sticky-buttons-fixed");
        driver.waitUntilElementIsVisible(fixedSaveBar);
        return driver.findElement(fixedSaveBar);
    }
}
