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

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import javax.ws.rs.core.UriBuilder;

import org.apache.commons.io.IOUtils;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.xwiki.notifications.rest.NotificationsResource;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;

import com.fasterxml.jackson.databind.ObjectMapper;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Represents the user Notifications tab.
 *
 * @version $Id$
 * @since 9.4RC1
 */
public class NotificationsTrayPage extends ViewPage
{
    private static final String CLASS = "class";

    private static final String NOTIFICATION_BUTTON_CSS_SELECTOR = "li#tmNotifications";

    @FindBy(css = "li#tmNotifications div.notifications-area")
    private WebElement notificationsArea;

    @FindBy(css = "li#tmNotifications button[title='Notifications']")
    private WebElement bellButton;

    @FindBy(css = NOTIFICATION_BUTTON_CSS_SELECTOR)
    private WebElement notificationsButton;

    @FindBy(css = "span.notifications-count")
    private WebElement countBadge;

    @FindBy(className = "notifications-rss-link")
    private WebElement rssLink;

    /**
     * Constructor.
     */
    public NotificationsTrayPage()
    {
    }

    /**
     * Wait until the given number of unread notification is received. This method uses a request to the REST
     * notification endpoint to compute how many unread notifications the given user has on the given wiki, using user
     * preferences.
     * Note that the given userId needs to be the logged-in user.
     *
     * @param userId the serialized user reference for which to get notifications
     * @param wiki the wiki on which to get notifications
     * @param expectedUnread the number of expected unread notifications to wait for
     * @since 12.6
     */
    public static void waitOnNotificationCount(String userId, String wiki, int expectedUnread)
    {
        waitOnRestValue(UriBuilder.fromUri(getUtil().rest().createUri(NotificationsResource.class, Map.of()))
            .segment("count")
            .queryParam("userId", userId)
            .queryParam("useUserPreferences", Boolean.TRUE.toString())
            .queryParam("currentWiki", wiki), expectedUnread,
            map -> getOptionalLong(String.valueOf(map.get("unread"))));
        // Ensure to refresh the page after calling this wait, so the notification tray is updated.
        getUtil().getDriver().navigate().refresh();
    }

    /**
     * Wait until the REST notification endpoint returns the given number of notifications for the given query
     * parameters (e.g. {@code userId}, {@code useUserPreferences}, {@code displayOwnEvents}, {@code wikis},
     * {@code pages}). Unlike {@link #waitOnNotificationCount(String, String, int)}, this method does not reload
     * the current page.
     * Note that the {@code userId} parameter needs to be the logged-in user.
     *
     * @param parameters the query parameters of the request to the REST notification endpoint
     * @param expectedCount the number of expected notifications to wait for
     * @since 18.10.1
     */
    public static void waitOnNotifications(Map<String, String> parameters, int expectedCount)
    {
        UriBuilder uriBuilder = UriBuilder.fromUri(getUtil().rest().createUri(NotificationsResource.class, Map.of()));
        parameters.forEach(uriBuilder::queryParam);
        waitOnRestValue(uriBuilder, expectedCount,
            map -> map.get("notifications") instanceof List<?> notifications
                ? Optional.of((long) notifications.size()) : Optional.empty());
    }

    private static void waitOnRestValue(UriBuilder uriBuilder, long expectedValue,
        Function<Map<?, ?>, Optional<Long>> valueExtractor)
    {
        uriBuilder.queryParam("media", "json").queryParam("async", Boolean.FALSE.toString());
        // Note: This number of attempts should be enough, with 10 seconds of delay between the first and the last
        // attempt.
        int maxAttempts = 10;
        long lastValue = -1;
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            URI attemptURI = uriBuilder.clone().queryParam("_", System.currentTimeMillis()).build();
            Optional<Long> optionalValue = attemptGet(attemptURI, getUtil()).flatMap(valueExtractor);
            if (optionalValue.isPresent()) {
                lastValue = optionalValue.get();
                if (lastValue == expectedValue) {
                    return;
                }
            }
            try {
                // A delay before the next attempt, to leave server-side processing the notifications asynchronously.
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        }

        // Throw an exception if despite all attempts, the expected value is never reached.
        throw new TimeoutException(
            String.format("Failed after [%s] attempts. Expected: [%s] - Latest value received: [%s].", maxAttempts,
                expectedValue, lastValue));
    }

    private static Optional<Map<?, ?>> attemptGet(URI uri, TestUtils testUtils)
    {
        try {
            CloseableHttpResponse response = testUtils.rest().executeGet(uri);
            if (Set.of(200, 202).contains(response.getCode())) {
                String responseBody = IOUtils.toString(response.getEntity().getContent(), UTF_8);
                return Optional.of(new ObjectMapper().readValue(responseBody, Map.class));
            } else {
                return Optional.empty();
            }
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Optional<Long> getOptionalLong(String str)
    {
        try {
            return Optional.of(Long.parseLong(str));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /**
     * @return either or not the notification menu is open
     */
    public boolean isMenuOpen()
    {
        return Arrays.asList(getNotificationsButton().getAttribute(CLASS).split(" ")).contains("open");
    }

    /**
     * @return {@code true} only if the notification menu icon (small bell) is displayed.
     * @since 12.6
     * @since 12.5.1
     */
    public boolean isNotificationMenuVisible()
    {
        List<WebElement> buttons =
            getDriver().findElementsWithoutWaiting(By.cssSelector(NOTIFICATION_BUTTON_CSS_SELECTOR));
        return !buttons.isEmpty() && buttons.getFirst().isDisplayed();
    }

    /**
     * @return the container element containing the actual notifications.
     * @since 18.1.0RC1
     * @since 17.10.3
     * @since 17.4.9
     * @since 16.10.17
     */
    public NotificationsContainerElement getNotificationsContainerElement()
    {
        this.showNotificationTray();
        return new NotificationsContainerElement(this.notificationsArea);
    }

    /**
     * Get the number of available notifications.
     *
     * @return Number of unread notifications, 0 if no notification available and MAX_INT if 20+ notifications
     */
    public int getNotificationsCount()
    {
        // This part is async
        if (!this.getNotificationsContainerElement().areNotificationsAvailable()) {
            return 0;
        }
        if ("20+".equals(this.countBadge.getText())) {
            return Integer.MAX_VALUE;
        } else {
            return Integer.parseInt(this.countBadge.getText());
        }
    }

    /**
     * @return {@code true} if the badge holding the number of unread notifications is displayed on the bell, without
     *     opening the notification tray
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.9.0RC1
     */
    public boolean isCountBadgeDisplayed()
    {
        // The badge is added asynchronously, once the number of unread notifications is known, and removed when there
        // is no unread notification.
        List<WebElement> badges = getDriver().findElementsWithoutWaiting(
            By.cssSelector(NOTIFICATION_BUTTON_CSS_SELECTOR + " .notifications-count"));
        return !badges.isEmpty() && badges.getFirst().isDisplayed();
    }

    /**
     * Click the button «Clear All» in the notification tray.
     */
    public void clearAllNotifications()
    {
        if (!this.getNotificationsContainerElement().areNotificationsAvailable()) {
            return;
        } else {
            this.showNotificationTray();
            WebElement clearAllLink = getDriver().findElement(By.className("notification-event-clean"));
            if (!clearAllLink.isDisplayed()) {
                throw new RuntimeException("'Clear All' link is not displayed!");
            }
            // Calling click() doesn't have the expected result: the mouse is moved over the link (we can see that the
            // link is hovered because it gets underlined and the link URL is displayed in the browser status bar) but
            // the link is not clicked (the event listeners are not fired and neither the browser's default behavior,
            // because the window location doesn't change). If we pause the test and click the link ourselves everything
            // is fine. Moreover, if I change the link style to display:block and height:100px the click also works. So
            // it seems this is a Selenium / WebDriver bug. The workaround is to use the Enter / Return key.
            clearAllLink.sendKeys(Keys.RETURN);
            // Wait for the confirm box to be visible
            getDriver().waitUntilElementIsVisible(By.className("xdialog-content"));
            // Enter is like clicking on "yes"
            WebElement yesButton = getDriver().findElement(
                By.cssSelector(".xdialog-content input.button[value='Yes']"));
            yesButton.click();
            this.waitForNotificationSuccessMessage("Notifications have been cleared");
        }
    }

    /**
     * Ensure that the notifications tray is visible.
     */
    public void showNotificationTray()
    {
        getDriver().scrollTo(this.bellButton);
        if (!isMenuOpen()) {
            this.bellButton.click();
            getDriver().waitUntilCondition(webDriver -> isMenuOpen());
            waitUntilNotificationsAreLoaded();
        }
        if (!isMenuOpen()) {
            throw new RuntimeException("Failed to open the notification menu!");
        }
    }

    private void waitUntilNotificationsAreLoaded()
    {
        getDriver().waitUntilCondition(webDriver -> {
            if (!notificationsArea.getAttribute(CLASS).contains("loading")) {
                try {
                    getDriver().findElementWithoutWaiting(notificationsArea, By.className("xwiki-async"));
                } catch (NoSuchElementException e) {
                    return true;
                }
            }
            return false;
        });
    }

    /**
     * Get the number of unread notifications.
     *
     * @return number of unread notifications
     */
    public int getUnreadNotificationsCount()
    {
        return getDriver().findElementsWithoutWaiting(By.cssSelector(
            "li#tmNotifications div.notification-event-unread")).size();
    }

    /**
     * Get the number of read notifications.
     *
     * @return number of read notifications
     */
    public int getReadNotificationsCount()
    {
        return getDriver().findElementsWithoutWaiting(By.cssSelector(
            "li#tmNotifications div.notification-event:not(.notification-event-unread)")).size();
    }

    /**
     * @param username name of the current user
     * @param password password of the current user
     * @return the rss feed
     * @since 11.5RC1
     * @since 11.4
     * @since 11.3.1
     */
    public NotificationsRSS getNotificationRSS(String username, String password)
    {
        String url = this.rssLink.getAttribute("href");
        return new NotificationsRSS(url, username, password);
    }

    /**
     * @return The tray notification button.
     * @since 12.8RC1
     */
    public WebElement getNotificationsButton()
    {
        return this.notificationsButton;
    }

    /**
     * @return a new instance of {@link GroupedNotificationElementPage}.
     * @since 15.5
     */
    public GroupedNotificationElementPage getGroupedNotificationsPage()
    {
        return new GroupedNotificationElementPage(getNotificationsButton());
    }

    /**
     * Test if the text "No notification available!" is displayed in the notification tray.
     *
     * @return true if the text is not displayed
     */
    public boolean areNotificationsAvailable()
    {
        return getNotificationsContainerElement().areNotificationsAvailable();
    }

    /**
     * Get the number of notifications displayed.
     *
     * @return number of notifications
     */
    public int getNotificationsListCount()
    {
        return getNotificationsContainerElement().getNotificationsListCount();
    }

    /**
     * Get the type of notification (bold text before notification content).
     *
     * @param notificationNumber index of the notification in the list
     * @return notification type
     */
    public String getNotificationType(int notificationNumber)
    {
        return getNotificationsContainerElement().getNotificationType(notificationNumber);
    }

    /**
     * Get the index of the first notification of a given type. Useful when several notifications share the same date,
     * since their order in the list is then not deterministic.
     *
     * @param type the type of the notification to find, for instance {@code update} or {@code addComment}
     * @return the index of the first notification of that type in the list, or {@code -1} if there is none
     * @since 18.9.0RC1
     */
    public int getNotificationIndex(String type)
    {
        return getNotificationsContainerElement().getNotificationIndex(type);
    }

    /**
     * Get the content of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return notification content
     */
    public String getNotificationContent(int notificationNumber)
    {
        return getNotificationsContainerElement().getNotificationContent(notificationNumber);
    }

    /**
     * Get the page concerned by a notification (if any).
     *
     * @param notificationNumber index of the notification in the list
     * @return notification page
     */
    public String getNotificationPage(int notificationNumber)
    {
        return getNotificationsContainerElement().getNotificationPage(notificationNumber);
    }

    /**
     * Get the description of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return notification description
     */
    public String getNotificationDescription(int notificationNumber)
    {
        return getNotificationsContainerElement().getNotificationDescription(notificationNumber);
    }

    /**
     * Get the raw content of a notification.
     *
     * @param notificationNumber index of the notification in the list
     * @return the notification raw content
     */
    public String getNotificationRawContent(int notificationNumber)
    {
        return getNotificationsContainerElement().getNotificationRawContent(notificationNumber);
    }

    /**
     * @return {@code true} if the "Load older notifications" button is displayed in the notification tray
     * @since 18.9.0RC1
     * @since 18.4.7
     * @since 17.10.14
     */
    public boolean hasOlderNotifications()
    {
        return getNotificationsContainerElement().hasOlderNotifications();
    }

    /**
     * Click the "Load older notifications" button of the notification tray and wait for the older notifications to be
     * displayed.
     *
     * @since 18.9.0RC1
     * @since 18.4.7
     * @since 17.10.14
     */
    public void loadOlderNotifications()
    {
        getNotificationsContainerElement().loadOlderNotifications();
    }

    /**
     * Mark a notification as read.
     *
     * @param notificationNumber index of the notification in the list
     */
    public void markAsRead(int notificationNumber)
    {
        getNotificationsContainerElement().markAsRead(notificationNumber);
    }
}
