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
package org.xwiki.sharepage;

import javax.inject.Named;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.csrf.script.CSRFTokenScriptService;
import org.xwiki.icon.IconManagerScriptService;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.script.service.ScriptService;
import org.xwiki.template.TemplateManager;
import org.xwiki.template.script.TemplateScriptService;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.accessibility.WCAG;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Page test for the {@code shareinline} template.
 *
 * @version $Id$
 */
@ComponentList({
    TemplateScriptService.class
})
@WCAG
class ShareInlineTemplateTest extends PageTest
{
    private static final String VALID_TOKEN = "VALID";

    @MockComponent(classToMock = IconManagerScriptService.class)
    @Named("icon")
    private ScriptService iconManagerScriptService;

    @MockComponent(classToMock = CSRFTokenScriptService.class)
    @Named("csrf")
    private ScriptService csrfTokenScriptService;

    @BeforeEach
    void setup()
    {
        when(((IconManagerScriptService)this.iconManagerScriptService).renderHTML(any(String.class)))
            .then(invocationOnMock -> invocationOnMock.getArgument(0) + "Icon");
        when(((CSRFTokenScriptService) this.csrfTokenScriptService).isTokenValid(VALID_TOKEN)).thenReturn(true);
    }

    /**
     * Verify that when no "from" address is specified, one is constructed automatically, based on the server name.
     */
    @Test
    void shareByEmailWhenNoFromAddress() throws Exception
    {
        // Log in (since the template checks that a user is logged in)
        this.oldcore.getXWikiContext().setUserReference(new DocumentReference("xwiki", "XWiki", "SomeUser"));

        // Simulate that we're using the shareinline template to send the emails
        this.request.put("send", "1");

        // Simulate the server name
        this.request.setServerName("localhost");

        // Simulate a target recipient to send the share page to, specified using an email address
        this.request.put("target", "john@doe.com");

        // Simulate valid CSRF token
        this.stubRequest.put("form_token", VALID_TOKEN);

        // Register a fake MailSenderPlugin in which we assert the "from" parameter for the mail sending call.
        this.oldcore.getSpyXWiki().getPluginManager().addPlugin("mailsender", TestableMailSenderPlugin.class.getName(),
            this.oldcore.getXWikiContext());
        TestableMailSenderPlugin plugin =
            (TestableMailSenderPlugin) this.oldcore.getSpyXWiki().getPluginManager().getPlugin("mailsender");

        // This is the test, triggered by the call to templateManager.render()
        plugin.setExpectations("=?UTF-8?Q?SomeUser?= <noreply@localhost>");

        TemplateManager templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);
        String result = templateManager.render("shareinline.vm");

        assertTrue(result.trim().contains("""
                <div class="box infomessage ">
                    <span class="icon-block">infoIcon</span>
                    <span class="sr-only">info</span>
                    <div>
                            core.viewers.share.send.success [john]
                    </div>
                  </div>"""),
            String.format("Actual result is: %s", result));
    }

    @Test
    void displayEmailErrorWithSpecialChars() throws Exception
    {
        // Log in (since the template checks that a user is logged in)
        this.oldcore.getXWikiContext().setUserReference(new DocumentReference("xwiki", "XWiki", "SomeUser"));

        // Simulate that we're using the shareinline template to send the emails
        this.request.put("send", "1");
        // Simulate an unknown target recipient to send the share page to, to produce an error message.
        // The '@' is required in order to make it considered as a mail.
        this.request.put("target", "<strong>hello</strong>@");

        // Simulate valid CSRF token
        this.stubRequest.put("form_token", VALID_TOKEN);

        this.request.put("message", "Test message");

        TemplateManager templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);

        Document document = Jsoup.parse(templateManager.render("shareinline.vm"));

        assertEquals("exclamationIcon error core.viewers.share.send.error "
                + "[<strong>hello</strong>, core.viewers.share.error.serverError]",
            document.selectFirst(".errormessage").text());
    }

    @Test
    void invalidCSRF() throws Exception
    {
        // Log in (since the template checks that a user is logged in)
        this.oldcore.getXWikiContext().setUserReference(new DocumentReference("xwiki", "XWiki", "SomeUser"));

        // Simulate that we're using the shareinline template to send the emails
        this.stubRequest.put("send", "1");

        this.stubRequest.put("message", "Test message");

        TemplateManager templateManager = this.oldcore.getMocker().getInstance(TemplateManager.class);

        String result = templateManager.render("shareinline.vm");

        assertTrue(result.trim().contains("""
                <div class="box errormessage ">
                    <span class="icon-block">exclamationIcon</span>
                    <span class="sr-only">error</span>
                    <div>
                            core.viewers.share.error.invalidCSRF
                    </div>
                  </div>"""),
            String.format("Actual result is: %s", result));
    }
}
