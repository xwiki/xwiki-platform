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
package org.xwiki.web;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import javax.script.ScriptContext;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.xwiki.diff.display.UnifiedDiffBlock;
import org.xwiki.diff.display.UnifiedDiffElement;
import org.xwiki.diff.script.DiffDisplayerScriptService;
import org.xwiki.diff.script.DiffScriptService;
import org.xwiki.eventstream.Event;
import org.xwiki.eventstream.RecordableEventDescriptor;
import org.xwiki.eventstream.internal.DefaultEvent;
import org.xwiki.eventstream.script.EventStreamScriptService;
import org.xwiki.icon.IconManagerScriptService;
import org.xwiki.localization.script.LocalizationScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.notifications.CompositeEvent;
import org.xwiki.platform.date.script.DateScriptService;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.script.ScriptContextManager;
import org.xwiki.script.service.ScriptService;
import org.xwiki.template.TemplateManager;
import org.xwiki.template.script.TemplateScriptService;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.user.DefaultUserComponentList;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the {@code notification/email/default.html.vm} template.
 *
 * @version $Id$
 */
@ComponentList({
    TemplateScriptService.class
})
@HTML50ComponentList
@DefaultUserComponentList
@WCAG
class NotificationMailDefaultHtmlTest extends PageTest
{
    /**
     * The part of the {@code notification} script service API that the template calls. The real script service can't
     * be used: its module depends, transitively, on this one.
     */
    public interface NotificationScriptServiceStub extends ScriptService
    {
        /**
         * @param serviceName the name of the sub script service
         * @return the sub script service
         */
        Object get(String serviceName);
    }

    /**
     * The part of the {@code notification.preferences} script service API that the template calls.
     */
    public interface NotificationPreferenceScriptServiceStub
    {
        /**
         * @param user the user receiving the email
         * @return the name of the type of diff the user wants in the notification emails
         */
        String getDiffType(String user);
    }

    private static final DocumentReference TEST_DOCUMENT_REFERENCE = new DocumentReference("xwiki", "Test", "WebHome");

    private static final DocumentReference USER_REFERENCE = new DocumentReference("xwiki", "XWiki", "User");

    private static final String MAIL_NOTIF_TEMPLATE = "notification/email/default.html.vm";

    private static final String EMAIL_USER = "xwiki:XWiki.U1";

    private static final String DETAILS_DESCRIPTION = "A page was updated";

    private static final String SEE_DETAILS = "See details";

    @Mock
    private EventStreamScriptService eventStreamScriptService;

    @Mock
    private LocalizationScriptService localizationScriptService;

    @Mock
    private DateScriptService dateScriptService;

    @Mock
    private IconManagerScriptService iconManagerScriptService;

    @Mock
    private DiffScriptService diffScriptService;

    @Mock
    private DiffDisplayerScriptService diffDisplayerScriptService;

    @Mock
    private NotificationScriptServiceStub notificationScriptService;

    @Mock
    private NotificationPreferenceScriptServiceStub notificationPreferenceScriptService;

    private TemplateManager templateManager;

    private ScriptContext scriptContext;

    @BeforeEach
    void setUp() throws Exception
    {
        this.scriptContext = this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class)
            .getCurrentScriptContext();
        this.templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);
        this.oldcore.getMocker().registerComponent(ScriptService.class, "eventstream", this.eventStreamScriptService);
        this.oldcore.getMocker().registerComponent(ScriptService.class, "localization", this.localizationScriptService);
        this.oldcore.getMocker().registerComponent(ScriptService.class, "date", this.dateScriptService);
        this.oldcore.getMocker().registerComponent(ScriptService.class, "icon", this.iconManagerScriptService);

        this.oldcore.getMocker().registerComponent(ScriptService.class, "diff", this.diffScriptService);
        when(this.diffScriptService.get("display")).thenReturn(this.diffDisplayerScriptService);

        this.oldcore.getMocker().registerComponent(ScriptService.class, "notification",
            this.notificationScriptService);
        when(this.notificationScriptService.get("preferences")).thenReturn(this.notificationPreferenceScriptService);
    }

    /**
     * Verifies that the notification email of a page update shows the changes as a diff for a user whose "Details of
     * the changes" email preference is "Standard".
     * <ol>
     * <li>Set the "Details of the changes" preference of the user receiving the email to "Standard".</li>
     * <li>Create a page, then update its content.</li>
     * <li>Render the email notifying the update (or, when grouped, the two changes of the page).</li>
     * <li>Check that the changes are displayed as a diff, the added content being in green.</li>
     * <li>Check that the details of the grouped events are listed and that no link replaces the diff.</li>
     * </ol>
     *
     * @param grouped whether the email notifies two grouped updates of the page instead of a single one
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Notification%20Tests/Configure%20notification%20email%20details">
     *     Manual test: Configure notification email details</a>
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void diffTypeStandard(boolean grouped) throws Exception
    {
        Document document = renderPageUpdateEmail("STANDARD", grouped);

        Element diff = document.selectFirst("dl.diff-group");
        assertNotNull(diff);
        Element addedLine = diff.selectFirst("td:containsOwn(+Content)");
        assertNotNull(addedLine);
        assertEquals("background-color: #ccffcc;", addedLine.attr("style"));
        // The details of grouped events are listed too, and there's no link replacing the diff.
        assertEquals(grouped, document.text().contains(DETAILS_DESCRIPTION));
        assertNull(document.selectFirst("a:containsOwn(" + SEE_DETAILS + ")"));
    }

    /**
     * Verifies that the notification email of a page update has only links, neither the diff nor the details of the
     * changes, for a user whose "Details of the changes" email preference is "Nothing".
     * <ol>
     * <li>Set the "Details of the changes" preference of the user receiving the email to "Nothing".</li>
     * <li>Create a page, then update its content.</li>
     * <li>Render the email notifying the update (or, when grouped, the two changes of the page).</li>
     * <li>Check that the email links to the page and to its changes.</li>
     * <li>Check that neither the diff nor the details of the grouped events are displayed.</li>
     * </ol>
     *
     * @param grouped whether the email notifies two grouped updates of the page instead of a single one
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Notification%20Tests/Configure%20notification%20email%20details">
     *     Manual test: Configure notification email details</a>
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void diffTypeNothing(boolean grouped) throws Exception
    {
        Document document = renderPageUpdateEmail("NOTHING", grouped);

        Element pageLink = document.selectFirst("a:containsOwn(Hello & Co)");
        assertNotNull(pageLink);
        assertEquals("/xwiki/bin/view/Test/", pageLink.attr("href"));
        Element changesLink = document.selectFirst("a:containsOwn(" + SEE_DETAILS + ")");
        assertNotNull(changesLink);
        String expectedChangesURL = grouped ? "/xwiki/bin/view/Test/?viewer=changes&rev1=1.1&rev2=2.1"
            : "/xwiki/bin/view/Test/?viewer=changes&rev2=2.1";
        assertEquals(expectedChangesURL, changesLink.attr("href"));
        // Neither the diff nor the details of the grouped events are displayed.
        assertNull(document.selectFirst("dl.diff-group"));
        assertFalse(document.text().contains("+Content"));
        assertFalse(document.text().contains(DETAILS_DESCRIPTION));
    }

    /**
     * Render the email notifying the update of a page, for a user having the given diff type.
     *
     * @param grouped whether the email notifies the two updates of the page (versions 1.1 and 2.1) as a group, or
     *     only the last one (version 2.1)
     */
    private Document renderPageUpdateEmail(String diffType, boolean grouped) throws Exception
    {
        // The page is saved in version 1.1, then updated in version 2.1.
        XWikiDocument testDocument = new XWikiDocument(TEST_DOCUMENT_REFERENCE);
        testDocument.setTitle("Hello & Co");
        testDocument.setSyntax(Syntax.XWIKI_2_1);
        this.oldcore.getSpyXWiki().saveDocument(testDocument, this.context);
        testDocument = testDocument.clone();
        testDocument.setContent("Content");
        this.oldcore.getSpyXWiki().saveDocument(testDocument, this.context);

        CompositeEvent compositeEvent = new CompositeEvent(createUpdateEvent("2.1", new Date(20)));
        if (grouped) {
            compositeEvent.add(createUpdateEvent("1.1", new Date(10)));
        }

        when(this.notificationPreferenceScriptService.getDiffType(EMAIL_USER)).thenReturn(diffType);

        when(this.dateScriptService.displayTimeAgo(any(Date.class))).thenReturn("A few minutes ago");
        when(this.oldcore.getSpyXWiki().getPlainUserName(USER_REFERENCE, this.context)).thenReturn("User");
        RecordableEventDescriptor recordableEventDescriptor = mock(RecordableEventDescriptor.class);
        when(this.eventStreamScriptService.getDescriptorForEventType("update", true))
            .thenReturn(recordableEventDescriptor);
        when(recordableEventDescriptor.getApplicationName()).thenReturn("update.application");
        when(this.localizationScriptService.render("update.application")).thenReturn("Pages");
        when(this.localizationScriptService.render(any(List.class), any(Collection.class)))
            .thenReturn("User updated the page");
        when(this.localizationScriptService.render("notifications.events.update.description"))
            .thenReturn(DETAILS_DESCRIPTION);
        when(this.localizationScriptService.render("notifications.email.linkDetails")).thenReturn(SEE_DETAILS);
        when(this.localizationScriptService.render("web.history.changes.summary.documentProperties"))
            .thenReturn("Document properties");
        when(this.localizationScriptService.render("web.history.changes.document.content")).thenReturn("Content");
        when(this.iconManagerScriptService.renderHTML("file-text")).thenReturn("Icon file text");
        when(this.diffDisplayerScriptService.unified(any(String.class), any(String.class), isNull()))
            .then(invocationOnMock -> {
                String next = invocationOnMock.getArgument(1);
                UnifiedDiffBlock<String, Character> result = new UnifiedDiffBlock<>();
                result.add(0, new UnifiedDiffElement<>(0, UnifiedDiffElement.Type.ADDED, next));
                return List.of(result);
            });

        this.scriptContext.setAttribute("event", compositeEvent, ScriptContext.GLOBAL_SCOPE);
        this.scriptContext.setAttribute("emailUser", EMAIL_USER, ScriptContext.GLOBAL_SCOPE);

        Document document = Jsoup.parse(this.templateManager.render(MAIL_NOTIF_TEMPLATE));
        // The rendering depends on the diff type preference of the user receiving the email: check it's the one read.
        verify(this.notificationPreferenceScriptService, atLeastOnce()).getDiffType(EMAIL_USER);
        return document;
    }

    private Event createUpdateEvent(String documentVersion, Date date)
    {
        Event event = new DefaultEvent();
        event.setApplication("xwiki");
        event.setType("update");
        event.setDate(date);
        event.setUser(USER_REFERENCE);
        event.setDocument(TEST_DOCUMENT_REFERENCE);
        event.setDocumentVersion(documentVersion);
        return event;
    }

    @Test
    void htmlEscaping() throws Exception
    {
        XWikiDocument testDocument = new XWikiDocument(TEST_DOCUMENT_REFERENCE);
        testDocument.setTitle("Hello & Co");
        testDocument.setSyntax(Syntax.XWIKI_2_1);
        this.oldcore.getSpyXWiki().saveDocument(testDocument, this.context);
        XWikiDocument clone = testDocument.clone();
        testDocument.setContent("Content");
        this.oldcore.getSpyXWiki().saveDocument(testDocument, this.context);
        testDocument.setOriginalDocument(clone);

        Event testEvent = new DefaultEvent();
        testEvent.setApplication("test&app");
        testEvent.setType("test&type");
        // Mock date formatting to avoid issues with timezones.
        Date testDate = new Date(12);
        when(this.dateScriptService.displayTimeAgo(testDate)).thenReturn("A few minutes ago");
        testEvent.setDate(testDate);
        testEvent.setUser(USER_REFERENCE);
        // Mock the user's name.
        when(this.oldcore.getSpyXWiki().getPlainUserName(USER_REFERENCE, this.context)).thenReturn("First & Name");
        testEvent.setDocument(TEST_DOCUMENT_REFERENCE);
        testEvent.setDocumentVersion(testDocument.getVersion());

        String eventType = "test&type";
        RecordableEventDescriptor recordableEventDescriptor = mock(RecordableEventDescriptor.class);
        when(this.eventStreamScriptService.getDescriptorForEventType(eventType, true))
            .thenReturn(recordableEventDescriptor);
        when(recordableEventDescriptor.getApplicationName()).thenReturn("eventType.translationKey");
        when(this.localizationScriptService.render("eventType.translationKey")).thenReturn("Event Test&Type");

        when(this.localizationScriptService.render(eq(List.of(
            "test&type.description.by.1user",
            "notifications.events.test&type.description.by.1user",
            "test&type.description",
            "notifications.events.test&type.description"
        )), any(Collection.class))).then(invocationOnMock -> {
            List<String> parameters = invocationOnMock.getArgument(1);
            assertEquals(1, parameters.size());

            return "User information: "+ parameters.get(0);
        });
        when(this.localizationScriptService.render("web.history.changes.summary.documentProperties"))
            .thenReturn("Document properties");
        when(this.localizationScriptService.render("web.history.changes.document.content"))
            .thenReturn("Content");

        when(this.iconManagerScriptService.renderHTML("file-text")).thenReturn("Icon file text");

        String expectedDiffLink = "<a href='http://null:0/xwiki/bin/view/Test/?viewer=changes&#38;rev1=1.1&#38;"
            + "rev2=2.1'>2.1</a>";
        when(this.localizationScriptService.render("notifications.rss.seeChanges", List.of(expectedDiffLink)))
            .thenReturn(String.format("See changes: [%s]", expectedDiffLink));

        when(this.diffDisplayerScriptService.unified(any(String.class), any(String.class), isNull()))
            .then(invocationOnMock -> {
            String previous = invocationOnMock.getArgument(0);
            assertEquals("", previous);

            String next = invocationOnMock.getArgument(1);
            assertEquals("Content", next);
            UnifiedDiffBlock<String, Character> result = new UnifiedDiffBlock<>();
            result.add(0, new UnifiedDiffElement<>(0, UnifiedDiffElement.Type.ADDED, "Content"));
            return List.of(result);
        });

        this.scriptContext.setAttribute("event", new CompositeEvent(testEvent), ScriptContext.GLOBAL_SCOPE);

        String result = this.templateManager.render(MAIL_NOTIF_TEMPLATE);
        String expectedResult = "<table style=\"width: 100%\">\n"
            + "    <tr>\n"
            + "                        "
            + "<td style=\"width: 25%; vertical-align: top;\">\n"
            + "              <strong>Event Test&#38;Type</strong>\n"
            + "\n"
            + "      </td>\n"
            + "                        <td style=\"vertical-align: top;\">\n"
            + "                  <div>\n"
            // The hierarchy should go inside this div but it's not an easy one to mock.
            + "    <div style=\"background-color: #f5f5f5; color: #707070; padding: 4px 8px; border-radius: 7px; "
            + "font-size: 8px;\">\n"
            + "      \n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "                                                                                                    "
            + "                                                                                                    "
            + "                                                xwiki / Hello &#38; Co / Hello &#38; Co\n"
            + "      </div>\n"
            + "                  <a style=\"color: #2f6faf; text-decoration: none;\" "
            + "href=\"/xwiki/bin/view/Test/\">Hello &amp; Co</a>\n"
            + "  </div>\n"
            + "                        User information:                       "
            + "<img src=\"cid:User.jpg\" alt=\"U\" width=\"16\" height=\"16\" style=\"vertical-align: middle;\"/>\n"
            + "     <a style=\"color: #2f6faf; text-decoration: none;\" "
            + "href=\"/xwiki/bin/view/XWiki/User\">First & Name</a>\n"
            + "      \n"
            + "      <div>\n"
            + "    <small style=\"color: #767676; font-size: 0.8em;\">\n"
            + "      A few minutes ago\n"
            + "    </small>\n"
            + "  </div>\n"
            // No details as there's a single event
            + "                              \n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "                                                            \n"
            + "                                                                                            "
            + "<div style=\"border-top: 1px dashed #e8e8e8; font-size: 0.9em;\">\n"
            + "                                <dl class=\"diff-group\">\n"
            + "            <dt id=\"diff-329847360\"   data-reference=\"DOCUMENT:\"\n"
            + ">\n"
            + "          <span class=\"diff-icon diff-icon-change\" title=\"change\">\n"
            + "    Icon file text\n"
            + "  </span>\n"
            + "      Document properties\n"
            + "    </dt>\n"
            + "    <dd style=\"margin-left: 0\">\n"
            + "      <dl>\n"
            + "                                    <dt style='border: 1px solid #e8e8e8; "
            + "border-left: 5px solid #e8e8e8; color: #656565; padding: .5em .2em;' data-property-name=\"content\">\n"
            + "    Content\n"
            + "      </dt>\n"
            + "            <dd style=\"margin-left: 0\">  <div style='border: 1px solid #e8e8e8; "
            + "font-family: Monospace; overflow: auto;'>\n"
            + "    <table>\n"
            + "          <tr >\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "                <td class=\"diff-line \" style='background-color: #eee; "
            + "color: #656565; font-family: Monospace; padding: .4em .5em;'>@@ -1,0 +1,1 @@</td>\n"
            + "      </tr>\n"
            + "              <tr >\n"
            + "                    <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'></td>\n"
            + "          <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>1</td>\n"
            + "          <td style=\"background-color: #ccffcc;\">+Content</td>\n"
            + "        </tr>\n"
            + "                    </table>\n"
            + "  </div>\n"
            + "</dd>\n"
            + "          </dl>\n"
            + "    </dd>\n"
            + "  </dl>\n"
            + "            </div>\n"
            + "        \n"
            + "      </td>\n"
            + "    </tr>\n"
            + "  </table>";

        assertEquals(expectedResult, result.trim());
    }

    @Test
    void htmlEscapingMissingPrevious() throws Exception
    {
        XWikiDocument testDocument = new XWikiDocument(TEST_DOCUMENT_REFERENCE);
        testDocument.setTitle("Hello & Co");
        testDocument.setSyntax(Syntax.XWIKI_2_1);
        testDocument.setContent("Content");
        this.oldcore.getSpyXWiki().saveDocument(testDocument, this.context);

        Event testEvent = new DefaultEvent();
        testEvent.setApplication("test&app");
        testEvent.setType("test&type");
        // Mock date formatting to avoid issues with timezones.
        Date testDate = new Date(12);
        when(this.dateScriptService.displayTimeAgo(testDate)).thenReturn("A few minutes ago");
        testEvent.setDate(testDate);
        testEvent.setUser(USER_REFERENCE);
        // Mock the user's name.
        when(this.oldcore.getSpyXWiki().getPlainUserName(USER_REFERENCE, this.context)).thenReturn("First & Name");
        testEvent.setDocument(TEST_DOCUMENT_REFERENCE);
        testEvent.setDocumentVersion(testDocument.getVersion());

        String eventType = "test&type";
        RecordableEventDescriptor recordableEventDescriptor = mock(RecordableEventDescriptor.class);
        when(this.eventStreamScriptService.getDescriptorForEventType(eventType, true))
            .thenReturn(recordableEventDescriptor);
        when(recordableEventDescriptor.getApplicationName()).thenReturn("eventType.translationKey");
        when(this.localizationScriptService.render("eventType.translationKey")).thenReturn("Event Test&Type");

        when(this.localizationScriptService.render(eq(List.of(
            "test&type.description.by.1user",
            "notifications.events.test&type.description.by.1user",
            "test&type.description",
            "notifications.events.test&type.description"
        )), any(Collection.class))).then(invocationOnMock -> {
            List<String> parameters = invocationOnMock.getArgument(1);
            assertEquals(1, parameters.size());

            return "User information: "+ parameters.get(0);
        });
        when(this.localizationScriptService.render("web.history.changes.summary.documentProperties"))
            .thenReturn("Document properties");
        when(this.localizationScriptService.render("web.history.changes.document.content"))
            .thenReturn("Content");
        when(this.localizationScriptService.render("core.viewers.diff.metadata.title"))
            .thenReturn("Title");

        when(this.iconManagerScriptService.renderHTML("file-text")).thenReturn("Icon file text");

        String expectedDiffLink = "<a href='http://null:0/xwiki/bin/view/Test/?viewer=changes&#38;rev1=1.1&#38;"
            + "rev2=2.1'>2.1</a>";
        when(this.localizationScriptService.render("notifications.rss.seeChanges", List.of(expectedDiffLink)))
            .thenReturn(String.format("See changes: [%s]", expectedDiffLink));

        when(this.diffDisplayerScriptService.unified(any(String.class), any(String.class), isNull()))
            .then(invocationOnMock -> {
                String previous = invocationOnMock.getArgument(0);
                assertEquals("", previous);

                String next = invocationOnMock.getArgument(1);
                assertEquals("Hello & Co", next);
                UnifiedDiffBlock<String, Character> result = new UnifiedDiffBlock<>();
                result.add(0, new UnifiedDiffElement<>(0, UnifiedDiffElement.Type.ADDED, "Hello & Co"));
                return List.of(result);
            }).then(
                invocationOnMock -> {
                    String previous = invocationOnMock.getArgument(0);
                    assertEquals("", previous);

                    String next = invocationOnMock.getArgument(1);
                    assertEquals("Content", next);
                    UnifiedDiffBlock<String, Character> result = new UnifiedDiffBlock<>();
                    result.add(0, new UnifiedDiffElement<>(0, UnifiedDiffElement.Type.ADDED, "Content"));
                    return List.of(result);
                }
            );

        this.scriptContext.setAttribute("event", new CompositeEvent(testEvent), ScriptContext.GLOBAL_SCOPE);

        String result = this.templateManager.render(MAIL_NOTIF_TEMPLATE);
        String expectedResult = "<table style=\"width: 100%\">\n"
            + "    <tr>\n"
            + "                        <td style=\"width: 25%; vertical-align: top;\">\n"
            + "              <strong>Event Test&#38;Type</strong>\n"
            + "\n"
            + "      </td>\n"
            + "                        <td style=\"vertical-align: top;\">\n"
            + "                  <div>\n"
            + "    <div style=\"background-color: #f5f5f5; color: #707070; padding: 4px 8px; border-radius: 7px; "
            + "font-size: 8px;\">\n"
            + "      \n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "                                                                                                    "
            + "                                                                                                    "
            + "                                                xwiki / Hello &#38; Co / Hello &#38; Co\n"
            + "      </div>\n"
            + "                  <a style=\"color: #2f6faf; text-decoration: none;\" "
            + "href=\"/xwiki/bin/view/Test/\">Hello &amp; Co</a>\n"
            + "  </div>\n"
            + "                        User information:                       "
            + "<img src=\"cid:User.jpg\" alt=\"U\" width=\"16\" height=\"16\" style=\"vertical-align: middle;\"/>\n"
            + "     <a style=\"color: #2f6faf; text-decoration: none;\" "
            + "href=\"/xwiki/bin/view/XWiki/User\">First & Name</a>\n"
            + "      \n"
            + "      <div>\n"
            + "    <small style=\"color: #767676; font-size: 0.8em;\">\n"
            + "      A few minutes ago\n"
            + "    </small>\n"
            + "  </div>\n"
            + "                              \n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "\n"
            + "                                                              \n"
            + "                                                                                          "
            + "<div style=\"border-top: 1px dashed #e8e8e8; font-size: 0.9em;\">\n"
            + "                                <dl class=\"diff-group\">\n"
            + "                <dt id=\"diff-329847360\"   data-reference=\"DOCUMENT:\"\n"
            + ">\n"
            + "          <span class=\"diff-icon diff-icon-change\" title=\"change\">\n"
            + "    Icon file text\n"
            + "  </span>\n"
            + "      Document properties\n"
            + "    </dt>\n"
            + "    <dd style=\"margin-left: 0\">\n"
            + "      <dl>\n"
            + "                                <dt style='border: 1px solid #e8e8e8; border-left: 5px solid #e8e8e8; "
            + "color: #656565; padding: .5em .2em;' data-property-name=\"title\">\n"
            + "    Title\n"
            + "      </dt>\n"
            + "            <dd style=\"margin-left: 0\">  <div style='border: 1px solid #e8e8e8; "
            + "font-family: Monospace; overflow: auto;'>\n"
            + "    <table>\n"
            + "          <tr >\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "                <td class=\"diff-line \" style='background-color: #eee; "
            + "color: #656565; font-family: Monospace; padding: .4em .5em;'>@@ -1,0 +1,1 @@</td>\n"
            + "      </tr>\n"
            + "              <tr >\n"
            + "                    <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'></td>\n"
            + "          <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>1</td>\n"
            + "          <td style=\"background-color: #ccffcc;\">+Hello &#38; Co</td>\n"
            + "        </tr>\n"
            + "                    </table>\n"
            + "  </div>\n"
            + "</dd>\n"
            + "                                      <dt style='border: 1px solid #e8e8e8; "
            + "border-left: 5px solid #e8e8e8; color: #656565; padding: .5em .2em;' data-property-name=\"content\">\n"
            + "    Content\n"
            + "      </dt>\n"
            + "            <dd style=\"margin-left: 0\">  <div style='border: 1px solid #e8e8e8; "
            + "font-family: Monospace; overflow: auto;'>\n"
            + "    <table>\n"
            + "          <tr >\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "        <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>...</td>\n"
            + "                <td class=\"diff-line \" style='background-color: #eee; "
            + "color: #656565; font-family: Monospace; padding: .4em .5em;'>@@ -1,0 +1,1 @@</td>\n"
            + "      </tr>\n"
            + "              <tr >\n"
            + "                    <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'></td>\n"
            + "          <td style='border-right: 1px solid #e8e8e8; color: #656565; "
            + "font-family: Monospace; text-align: right; vertical-align: top;'>1</td>\n"
            + "          <td style=\"background-color: #ccffcc;\">+Content</td>\n"
            + "        </tr>\n"
            + "                    </table>\n"
            + "  </div>\n"
            + "</dd>\n"
            + "          </dl>\n"
            + "    </dd>\n"
            + "  </dl>\n"
            + "            </div>\n"
            + "        \n"
            + "      </td>\n"
            + "    </tr>\n"
            + "  </table>";

        assertEquals(expectedResult, result.trim());
    }
}
