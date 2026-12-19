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
package org.xwiki.panels.test.ui.docker;

import java.util.List;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.panels.test.po.RecentlyVisitedPanel;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.DeletePageOutcomePage;
import org.xwiki.test.ui.po.ViewPage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the Recently Visited panel.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@UITest
class RecentlyVisitedPanelIT
{
    private static final String RIGHT_PANELS = "rightPanels";

    private static final String SHOW_RIGHT_PANELS = "showRightPanels";

    private static final String SIMPLE_USER = "RecentlyVisitedPanelUser";

    private static final String SIMPLE_USER_TYPE = "User";

    private static final String ADMIN_USER_TYPE = "Admin";

    private static final DocumentReference HOME_PAGE = new DocumentReference("xwiki", "Main", "WebHome");

    private static final String DELETED_PAGE_TITLE = "PageDeleted";

    private static final String OTHER_PAGE_TITLE = "OtherPage";

    /**
     * Verify that the Recently Visited panel hides a visited page while it is deleted and lists it again once it is
     * restored, as a simple user and as an administrator. Automates the two manual tests below, the second one
     * continuing the first one.
     * <ol>
     * <li>Log in as an administrator and add the Recently Visited panel to the right column, over REST.</li>
     * <li>Log in as a simple user.</li>
     * <li>Create a page with some content.</li>
     * <li>Visit another page (create it).</li>
     * <li>Check that the panel lists the first page.</li>
     * <li>Delete the first page.</li>
     * <li>Go to the Home page: the deleted page is no longer listed but the other visited page still is.</li>
     * <li>Go to the deleted page and restore it.</li>
     * <li>Check that the restored page is listed again in the panel, along with the other visited page.</li>
     * <li>Log in as an administrator and repeat the scenario from the page creation, with other pages.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Panels%20Tests/Recently%20Visited%20Panel%20displays%20does%20not%20display%20deleted%20documents">Manual test: Recently Visited Panel displays does not display deleted documents</a>
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Panels%20Tests/Recently%20Visited%20Panel%20displays%20restored%20documents">Manual test: Recently Visited Panel displays restored documents</a>
     */
    @Test
    @Order(1)
    void displaysOnlyExistingVisitedPages(TestUtils setup, TestReference testReference) throws Exception
    {
        // The panel is added over REST, the Panels administration UI being tested elsewhere.
        String[] previousPanels = showRecentlyVisitedPanel(setup);

        try {
            setup.createUserAndLogin(SIMPLE_USER, "pass");
            assertDeletedPageHiddenUntilRestored(setup, testReference, SIMPLE_USER_TYPE);

            loginAsAdmin(setup);
            assertDeletedPageHiddenUntilRestored(setup, testReference, ADMIN_USER_TYPE);
        } finally {
            restoreRightPanels(setup, previousPanels);
        }
    }

    /**
     * Verify that the Recently Visited panel doesn't list a page that was viewed while it doesn't exist, as a simple
     * user and as an administrator.
     * <ol>
     * <li>Log in as an administrator and add the Recently Visited panel to the right column, over REST.</li>
     * <li>Log in as a simple user.</li>
     * <li>Visit two existing pages (created over REST).</li>
     * <li>Open the URL of a page that doesn't exist, without creating it.</li>
     * <li>Go to the Home page: the panel lists the Home page and the two visited pages, but not the page that doesn't
     * exist.</li>
     * <li>Log in as an administrator and repeat the scenario with other pages.</li>
     * </ol>
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Panels%20Tests/Recently%20Visited%20Panel%20displays%20does%20not%20display%20non-existing%20documents">Manual test: Recently Visited Panel displays does not display non-existing documents</a>
     */
    @Test
    @Order(2)
    void doesNotDisplayNonExistingPages(TestUtils setup, TestReference testReference) throws Exception
    {
        // The panel is added over REST, the Panels administration UI being tested elsewhere.
        String[] previousPanels = showRecentlyVisitedPanel(setup);
        // The Home page is not part of the panels test instance: create it if needed (and remove it at the end).
        boolean createdHomePage = !setup.rest().exists(HOME_PAGE);
        if (createdHomePage) {
            setup.rest().savePage(HOME_PAGE, "Home page", "Home");
        }

        try {
            setup.createUserAndLogin(SIMPLE_USER, "pass");
            assertNonExistingPageNotListed(setup, testReference, SIMPLE_USER_TYPE);

            loginAsAdmin(setup);
            assertNonExistingPageNotListed(setup, testReference, ADMIN_USER_TYPE);
        } finally {
            restoreRightPanels(setup, previousPanels);
            if (createdHomePage) {
                setup.rest().delete(HOME_PAGE);
            }
        }
    }

    private void assertNonExistingPageNotListed(TestUtils setup, TestReference testReference, String userType)
        throws Exception
    {
        // Each user gets its own pages, with their own titles, so that the pages visited by the previous user don't
        // matter.
        SpaceReference spaceReference =
            new SpaceReference(userType, new SpaceReference("NonExisting", testReference.getLastSpaceReference()));
        String firstPageTitle = userType + "FirstPage";
        String secondPageTitle = userType + "SecondPage";
        DocumentReference firstPageReference = new DocumentReference("FirstPage", spaceReference);
        DocumentReference secondPageReference = new DocumentReference("SecondPage", spaceReference);
        DocumentReference nonExistingPageReference =
            new DocumentReference(userType + "PageDoesNotExist", spaceReference);
        setup.rest().savePage(firstPageReference, "First page", firstPageTitle);
        setup.rest().savePage(secondPageReference, "Second page", secondPageTitle);
        setup.rest().delete(nonExistingPageReference);

        setup.gotoPage(firstPageReference);
        setup.gotoPage(secondPageReference);

        setup.gotoPage(nonExistingPageReference);

        // The page that doesn't exist would be listed by its name, since it has no title. A view is recorded once the
        // page is rendered, so the Home page is listed from its next view: the Home page is displayed twice.
        String homeTitle = setup.gotoPage(HOME_PAGE).getDocumentTitle();
        setup.gotoPage(HOME_PAGE);
        List<String> visitedPageTitles = new RecentlyVisitedPanel().getVisitedPageTitles();
        assertTrue(visitedPageTitles.containsAll(List.of(homeTitle, firstPageTitle, secondPageTitle)),
            visitedPageTitles.toString());
        assertFalse(visitedPageTitles.contains(nonExistingPageReference.getName()), visitedPageTitles.toString());
    }

    private String[] showRecentlyVisitedPanel(TestUtils setup) throws Exception
    {
        setup.loginAsSuperAdmin();
        return new String[] {
            setup.setWikiPreference(RIGHT_PANELS, "Panels.RecentlyVisited"),
            setup.setWikiPreference(SHOW_RIGHT_PANELS, "1")
        };
    }

    private void restoreRightPanels(TestUtils setup, String[] previousValues) throws Exception
    {
        // Restore the page layout since the Docker instance is shared by all the panel tests.
        setup.loginAsSuperAdmin();
        setup.setWikiPreference(RIGHT_PANELS, previousValues[0] == null ? "" : previousValues[0]);
        setup.setWikiPreference(SHOW_RIGHT_PANELS, previousValues[1] == null ? "" : previousValues[1]);
    }

    private void loginAsAdmin(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        // Creates the Admin user, member of XWikiAdminGroup, and logs in as this user.
        setup.createAdminUser();
    }

    private void assertDeletedPageHiddenUntilRestored(TestUtils setup, TestReference testReference, String userType)
    {
        // Each user gets its own pages, with their own titles, so that the pages visited by the previous user don't
        // matter.
        SpaceReference spaceReference = new SpaceReference(userType, testReference.getLastSpaceReference());
        String deletedPageTitle = userType + DELETED_PAGE_TITLE;
        String otherPageTitle = userType + OTHER_PAGE_TITLE;

        DocumentReference deletedPageReference = new DocumentReference(DELETED_PAGE_TITLE, spaceReference);
        setup.createPage(deletedPageReference, "Page to delete", deletedPageTitle);

        DocumentReference otherPageReference = new DocumentReference(OTHER_PAGE_TITLE, spaceReference);
        setup.createPage(otherPageReference, "Other page", otherPageTitle);

        List<String> visitedPageTitles = new RecentlyVisitedPanel().getVisitedPageTitles();
        assertTrue(visitedPageTitles.contains(deletedPageTitle), visitedPageTitles.toString());

        ViewPage deletedPage = setup.gotoPage(deletedPageReference);
        deletedPage.deletePage().confirmDeletePage().waitUntilFinished();

        setup.gotoPage("Main", "WebHome");
        visitedPageTitles = new RecentlyVisitedPanel().getVisitedPageTitles();
        assertFalse(visitedPageTitles.contains(deletedPageTitle), visitedPageTitles.toString());
        assertTrue(visitedPageTitles.contains(otherPageTitle), visitedPageTitles.toString());

        setup.gotoPage(deletedPageReference);
        new DeletePageOutcomePage().getDeletedTerminalPagesEntries().get(0).clickRestore();

        // The panel is checked once the restored page is displayed.
        visitedPageTitles = new RecentlyVisitedPanel().waitUntilPageIsListed(deletedPageTitle).getVisitedPageTitles();
        assertTrue(visitedPageTitles.contains(otherPageTitle), visitedPageTitles.toString());
    }
}
