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
package org.xwiki.notifications;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.notifications.filters.watch.script.NotificationWatchScriptService;
import org.xwiki.notifications.script.NotificationScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.internal.macro.message.ErrorMessageMacro;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wikimacro.internal.WikiMacroFactoryComponentClass;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.script.SecurityScriptServiceComponentList;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.user.DefaultUserComponentList;
import org.xwiki.user.internal.converter.UserReferenceConverter;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.xwiki.test.page.WikiMacroSetup.loadWikiMacro;

/**
 * Page test of the wiki macros displaying the notification preferences.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@SecurityScriptServiceComponentList
@DefaultUserComponentList
@WikiMacroFactoryComponentClass
@ComponentList({
    ErrorMessageMacro.class,
    UserReferenceConverter.class
})
@WCAG
class NotificationsPreferencesPageTest extends PageTest
{
    private static final List<String> CODE_SPACE = List.of("XWiki", "Notifications", "Code");

    @BeforeEach
    void setUp() throws Exception
    {
        NotificationScriptService notificationScriptService = this.componentManager.registerMockComponent(
            ScriptService.class, NotificationScriptService.ROLE_HINT, NotificationScriptService.class, false);
        when(notificationScriptService.areEmailsEnabled()).thenReturn(true);
        NotificationWatchScriptService watchScriptService = mock();
        when(notificationScriptService.get("watch")).thenReturn(watchScriptService);
        when(watchScriptService.isEnabled()).thenReturn(true);

        this.context.setUserReference(new DocumentReference("xwiki", "XWiki", "U1"));
        loadPage(new DocumentReference("xwiki", CODE_SPACE, "NotificationsPreferencesMacros"));
    }

    @ParameterizedTest
    @CsvSource({
        "NotificationsApplicationsPreferencesMacro, notificationsApplicationsPreferences",
        "NotificationsAutoWatchPreferencesMacro, notificationsAutoWatchPreferences",
        "NotificationsCustomFiltersPreferencesMacro, notificationsCustomFiltersPreferences",
        "NotificationsEmailPreferencesMacro, notificationsEmailPreferences",
        "NotificationsSystemFiltersPreferencesMacro, notificationsSystemFiltersPreferences"
    })
    void preferencesOfAnotherUserWithoutAdminRight(String macroPage, String macroId) throws Exception
    {
        loadWikiMacro(this, this.componentManager, new DocumentReference("xwiki", CODE_SPACE, macroPage));

        assertForbiddenUser(macroId, "U2");
        // The name of the user is displayed as is, whatever the syntax it contains.
        assertForbiddenUser(macroId, "U\"2\", ~'{0}~'/}}{{/error}}{{velocity}}injected$xcontext{{/velocity}}**b**");
    }

    private void assertForbiddenUser(String macroId, String userName) throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        document.setSyntax(Syntax.XWIKI_2_1);
        // Escape all the characters of the name, to have the macro receive it unmodified.
        document.setContent("{{%s target=\"user\" user=\"XWiki.%s\"/}}".formatted(macroId,
            userName.replaceAll("(.)", "~$1")));
        this.xwiki.saveDocument(document, this.context);

        assertEquals("notifications.settings.error.userReferenceAdminForbidden [xwiki:XWiki.%s]".formatted(userName),
            renderHTMLPage(document).select(".errormessage").text());
    }
}
