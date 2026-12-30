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
package org.xwiki.platform.notifications.test.po;

import java.util.List;
import java.util.function.Predicate;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.xwiki.test.ui.po.BaseElement;

/**
 * Page object representing a notification macro container with different events.
 * This is used for any call of notification macro: in the macro notification area, in the dashboard, etc.
 *
 * @version $Id$
 * @since 18.1.0RC1
 * @since 17.10.3
 * @since 17.4.9
 * @since 16.10.17
 */
public class NotificationsContainerElement extends BaseElement
{
    private static final String NOTIFICATION_MACRO_CONTAINER_CLASS = "notifications-macro";

    private static final By LOAD_OLDER_BUTTON = By.cssSelector(".notifications-macro-load-more button");

    private static final By LOADING_OLDER = By.cssSelector(".notifications-macro-load-more.loading");

    private static final By NOTIFICATION_DETAILS = By.className("notification-event-details");

    private static final By TOGGLE_NOTIFICATION_DETAILS = By.className("toggle-notification-event-details");

    private static final String CLASS_ATTRIBUTE = "class";

    private static final By MARK_AS_READ_BUTTON = By.cssSelector("button.notification-event-read-button");

    /**
     * Maximum number of page reloads performed while waiting for the expected number of notifications. Events are
     * processed asynchronously, so the macro might not display all of them right after a page has been saved.
     */
    private static final int MAX_RELOAD_ATTEMPTS = 10;

    private final WebElement container;

    /**
     * Default constructor.
     * @param container the container representing the macro.
     */
    public NotificationsContainerElement(WebElement container)
    {
        this.container = container;
    }

    /**
     * @return an instance of {@link NotificationsContainerElement} for the first notification macro found in the page.
     */
    public static NotificationsContainerElement getElementForMacroInPage()
    {
        return new NotificationsContainerElement(
            getUtil().getDriver().findElement(By.className(NOTIFICATION_MACRO_CONTAINER_CLASS)));
    }

    /**
     * Wait for the notification macro of the current page to display at least the expected number of notifications,
     * reloading the page between attempts. The notification macro loads its events through an asynchronous REST
     * request that queries an asynchronously populated event store, so right after saving a page the corresponding
     * event might not be available yet. This method first waits for the macro's asynchronous request to complete
     * (through {@link #waitUntilPageIsReady()}) and, if the expected count is not reached, reloads the page to query
     * the event store again. This method assumes that the notifications are directly displayed again after a page
     * reload.
     *
     * @param expectedCount the minimum number of notifications to wait for
     * @return an instance of {@link NotificationsContainerElement} located on the up-to-date page
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.6.0RC1
     */
    public static NotificationsContainerElement waitUntilNotificationCount(int expectedCount)
    {
        return waitUntilNotifications(element -> element.getNotificationsListCount() >= expectedCount);
    }

    /**
     * Wait for the notification macro of the current page to display notifications matching the given condition,
     * reloading the page between attempts, for the same reasons as {@link #waitUntilNotificationCount(int)}. Use it
     * when the number of notifications is not known in advance, for instance because some events may be grouped.
     *
     * @param condition the condition that the displayed notifications must match
     * @return an instance of {@link NotificationsContainerElement} located on the up-to-date page
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public static NotificationsContainerElement waitUntilNotifications(
        Predicate<NotificationsContainerElement> condition)
    {
        NotificationsContainerElement element = getElementForMacroInPage();
        // Wait for the asynchronous REST request performed by the macro to complete before counting the events.
        element.waitUntilPageIsReady();
        int attempts = 0;
        while (!condition.test(element) && attempts < MAX_RELOAD_ATTEMPTS) {
            getUtil().getDriver().navigate().refresh();
            element = getElementForMacroInPage();
            element.waitUntilPageIsReady();
            attempts++;
        }
        return element;
    }

    /**
     * Test if the text "No notification available!" is displayed in the notification tray.
     *
     * @return true if the text is not displayed
     */
    public boolean areNotificationsAvailable()
    {
        return !getDriver().hasElement(this.container, By.className("noitems"));
    }

    private List<WebElement> getNotifications()
    {
        return getDriver().findElementsWithoutWaiting(this.container, By.className("notification-event"));
    }

    /**
     * Get the number of notifications displayed.
     *
     * @return number of notifications
     */
    public int getNotificationsListCount()
    {
        return this.getNotifications().size();
    }

    private void checkNotificationNumber(int notificationNumber)
    {
        if (notificationNumber < 0 || notificationNumber >= this.getNotificationsListCount()) {
            throw new IndexOutOfBoundsException();
        }
    }

    /**
     * Get the type of notification (bold text before notification content).
     *
     * @param notificationNumber index of the notification in the list
     * @return notification type
     */
    public String getNotificationType(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).getAttribute("data-eventtype");
    }

    /**
     * Get the index of the first notification of a given type. Useful when several notifications share the same date,
     * since their order in the list is then not deterministic.
     *
     * @param type the type of the notification to find, for instance {@code update} or {@code addComment}
     * @return the index of the first notification of that type in the list, or {@code -1} if there is none
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public int getNotificationIndex(String type)
    {
        int count = getNotificationsListCount();
        for (int i = 0; i < count; i++) {
            if (type.equals(getNotificationType(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Get the content of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return notification content
     */
    public String getNotificationContent(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).findElement(
            By.cssSelector(".notification-content")).getText();
    }

    /**
     * Get the page concerned by a notification (if any).
     *
     * @param notificationNumber index of the notification in the list
     * @return notification page
     */
    public String getNotificationPage(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).findElement(
            By.cssSelector(".notification-page")).getText();
    }

    /**
     * Check if the notification event page is coming from another wiki, by checking the presence of CSS class {@code
     * text-muted}.
     * @param notificationNumber index of the notification in the list
     * @return {@code true} if the notification event page has a text-muted CSS selector which by default contains
     * the name of the wiki where the page came from when related to another wiki.
     */
    public boolean isNotificationEventRelatedToOtherWiki(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);
        return getDriver().hasElement(
            this.getNotifications().get(notificationNumber), By.cssSelector(".notification-page .text-muted"));
    }

    /**
     * Get the description of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return notification description
     */
    public String getNotificationDescription(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).findElement(
            By.cssSelector(".notification-description")).getText();
    }

    /**
     * Get the raw content of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return the notification raw content
     */
    public String getNotificationRawContent(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).getText();
    }

    /**
     * @return {@code true} if the "Load older notifications" button is displayed, i.e. if there might be older
     *     notifications to load
     * @since 18.9.0RC1
     * @since 18.4.7
     * @since 17.10.14
     */
    public boolean hasOlderNotifications()
    {
        return getDriver().hasElementWithoutWaiting(this.container, LOAD_OLDER_BUTTON);
    }

    /**
     * Click the "Load older notifications" button and wait for the older notifications to be displayed.
     *
     * @since 18.9.0RC1
     * @since 18.4.7
     * @since 17.10.14
     */
    public void loadOlderNotifications()
    {
        getDriver().findElementWithoutWaiting(this.container, LOAD_OLDER_BUTTON).click();
        // The button is replaced by a loading indicator until the older notifications are displayed.
        getDriver().waitUntilCondition(driver -> !getDriver().hasElementWithoutWaiting(this.container, LOADING_OLDER));
    }

    /**
     * @param notificationNumber index of the notification in the list
     * @return {@code true} if the notification is displayed as unread
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public boolean isNotificationUnread(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return this.getNotifications().get(notificationNumber).getAttribute(CLASS_ATTRIBUTE)
            .contains("notification-event-unread");
    }

    /**
     * @param notificationNumber index of the notification in the list
     * @return {@code true} if the "check" button, which marks the notification as read, is displayed on the
     *     notification
     * @since 19.0.0RC1
     */
    public boolean hasMarkAsReadButton(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        // Don't rely on the visibility of the button, since the notification tray holding it might be closed. The
        // button is hidden on the notifications already read, and removed once it has been clicked.
        return getDriver().findElementsWithoutWaiting(getNotifications().get(notificationNumber), MARK_AS_READ_BUTTON)
            .stream().anyMatch(button -> !button.getAttribute(CLASS_ATTRIBUTE).contains("hidden"));
    }

    /**
     * @param notificationNumber index of the notification in the list
     * @return the background color of the notification, as a CSS color value (e.g. {@code rgba(0, 0, 0, 0)})
     * @since 19.0.0RC1
     */
    public String getNotificationBackgroundColor(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return getNotifications().get(notificationNumber).getCssValue("background-color");
    }

    /**
     * @param notificationNumber index of the notification in the list
     * @return {@code true} if the details of the notification (the list of the events it groups) are displayed
     * @since 18.10.1
     */
    public boolean isNotificationDetailsDisplayed(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        return getNotifications().get(notificationNumber).findElement(NOTIFICATION_DETAILS).isDisplayed();
    }

    /**
     * Show or hide the details of a notification (the list of the events it groups), and wait for them to be shown or
     * hidden.
     *
     * @param notificationNumber index of the notification in the list
     * @since 18.10.1
     */
    public void toggleNotificationDetails(int notificationNumber)
    {
        boolean displayed = isNotificationDetailsDisplayed(notificationNumber);
        getNotifications().get(notificationNumber).findElement(TOGGLE_NOTIFICATION_DETAILS).click();
        getDriver().waitUntilCondition(driver -> isNotificationDetailsDisplayed(notificationNumber) != displayed);
    }

    /**
     * Mark a notification as read.
     *
     * @param notificationNumber index of the notification in the list
     */
    public void markAsRead(int notificationNumber)
    {
        checkNotificationNumber(notificationNumber);

        getNotifications().get(notificationNumber)
            .findElement(MARK_AS_READ_BUTTON).click();
    }
}
