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
package org.xwiki.invitation;

import java.util.List;

import javax.script.ScriptContext;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.internal.macro.message.InfoMessageMacro;
import org.xwiki.script.ScriptContextManager;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.TestNoScriptMacro;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.user.UserReferenceComponentList;

import com.xpn.xwiki.api.Object;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static javax.script.ScriptContext.GLOBAL_SCOPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.xwiki.rendering.syntax.Syntax.PLAIN_1_0;
import static org.xwiki.rendering.syntax.Syntax.XWIKI_2_0;
import static org.xwiki.rendering.syntax.Syntax.XWIKI_2_1;

/**
 * Test of {@code Invitation.InvitationCommon}.
 *
 * @version $Id$
 * @since 15.0RC1
 * @since 14.10.1
 * @since 14.4.8
 * @since 13.10.11
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@UserReferenceComponentList
@ComponentList({
    InfoMessageMacro.class,
    TestNoScriptMacro.class
})
@WCAG
class InvitationCommonPageTest extends PageTest
{
    public static final DocumentReference INVITATION_COMMON_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationCommon");

    private static final DocumentReference INVITATION_CLASS_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "WebHome");

    private static final DocumentReference INVITATION_CONFIG_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationConfig");

    private ScriptContext scriptContext;

    @BeforeEach
    void setUp() throws Exception
    {
        AuthorizationManager authorizationManager = this.componentManager.getInstance(AuthorizationManager.class);
        // Allow everything by default.
        when(authorizationManager.hasAccess(any(), any(), any())).thenReturn(true);
        this.scriptContext = this.oldcore.getMocker().<ScriptContextManager>getInstance(ScriptContextManager.class)
            .getCurrentScriptContext();
    }

    @Test
    void testEq0() throws Exception
    {
        this.context.setDoc(this.xwiki.getDocument(
            new DocumentReference("xwiki", "]]  {{noscript/}}", "InvitationCommon"), this.context));

        Document document = Jsoup.parse(loadPage(INVITATION_COMMON_REFERENCE).getRenderedContent(this.context));
        assertEquals("xe.invitation.internalDocument []] {{noscript/}}.WebHome]",
            document.selectFirst(".infomessage").text());
    }

    @Test
    void loadInvitationConfigCreatesMissingConfiguration() throws Exception
    {
        loadPage(INVITATION_COMMON_REFERENCE);
        loadPage(INVITATION_CLASS_REFERENCE);

        Document document = renderHTMLPage(createLoadInvitationConfigPage());

        assertEquals("no-reply@localhost.localdomain", document.selectFirst("p").text());
        XWikiDocument configDoc = this.xwiki.getDocument(INVITATION_CONFIG_REFERENCE, this.context);
        assertFalse(configDoc.isNew());
        assertEquals("no-reply@localhost.localdomain",
            configDoc.getXObject(INVITATION_CLASS_REFERENCE).getStringValue("from_address"));
    }

    @Test
    void loadInvitationConfigReadsExistingConfiguration() throws Exception
    {
        loadPage(INVITATION_COMMON_REFERENCE);
        loadPage(INVITATION_CLASS_REFERENCE);

        XWikiDocument configDoc = this.xwiki.getDocument(INVITATION_CONFIG_REFERENCE, this.context);
        configDoc.newXObject(INVITATION_CLASS_REFERENCE, this.context)
            .setStringValue("from_address", "invitations@example.org");
        this.xwiki.saveDocument(configDoc, this.context);

        Document document = renderHTMLPage(createLoadInvitationConfigPage());

        assertEquals("invitations@example.org", document.selectFirst("p").text());
    }

    private XWikiDocument createLoadInvitationConfigPage() throws Exception
    {
        // The macro loads the configuration from the space of the current document ($doc).
        XWikiDocument page =
            this.xwiki.getDocument(new DocumentReference("xwiki", "Invitation", "Page"), this.context);
        page.setSyntax(XWIKI_2_1);
        page.setContent("""
            {{include reference="Invitation.InvitationCommon"/}}

            {{velocity}}
            #set($config = {})
            #loadInvitationConfig($config)
            $config.get('from_address')
            {{/velocity}}""");
        this.context.setDoc(page);
        return page;
    }

    @Test
    void displayMessageVelocityMacro() throws Exception
    {
        loadPage(INVITATION_COMMON_REFERENCE);
        DocumentReference invitationMailClassDocumentReference =
            new DocumentReference("xwiki", "Invitation", "InvitationMailClass");
        loadPage(invitationMailClassDocumentReference);

        XWikiDocument page = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Page"), this.context);
        BaseObject invitationMailXObject = page.newXObject(invitationMailClassDocumentReference, this.context);
        invitationMailXObject.set("messageBody", "<strong>message body</strong>", this.context);
        page.setSyntax(XWIKI_2_1);
        page.setContent("{{include reference=\"Invitation.InvitationCommon\"/}}\n"
            + "\n"
            + "{{velocity}}\n"
            + "$mail.class\n"
            + "#displayMessage($mail)\n"
            + "{{/velocity}}");

        this.scriptContext.setAttribute("mail", new Object(invitationMailXObject, this.context), GLOBAL_SCOPE);

        Document document = renderHTMLPage(page);
        assertEquals("<strong>message body</strong>", document.selectFirst("#preview-messagebody-field").html());
    }

    /**
     * Check if the value of subjectLine correctly escape its parameters.
     */
    @Test
    void subjectLineTemplate() throws Exception
    {
        com.xpn.xwiki.api.Document invitationCommonDocument =
            new com.xpn.xwiki.api.Document(loadPage(INVITATION_COMMON_REFERENCE), this.context);
        String value = String.valueOf(
            invitationCommonDocument.getObject("xwiki:Invitation.WebHome").getProperty("subjectLineTemplate")
                .getValue());
        this.oldcore.getScriptContext().setAttribute("subjectLine", "{{noscript/}}", GLOBAL_SCOPE);
        com.xpn.xwiki.api.Document testDocument = new com.xpn.xwiki.api.Document(
            this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Test"), this.context), this.context);
        String renderedContent = testDocument.getRenderedContent(value, XWIKI_2_0.toIdString(), PLAIN_1_0.toIdString());
        assertEquals("xe.invitation.emailContent.subjectLine [XWikiGuest, null, {{noscript/}}]", renderedContent);
    }

    /**
     * Check that the line breaks of the user message are kept, and that the message is still escaped.
     */
    @Test
    void messageBodyTemplate() throws Exception
    {
        com.xpn.xwiki.api.Document invitationCommonDocument =
            new com.xpn.xwiki.api.Document(loadPage(INVITATION_COMMON_REFERENCE), this.context);
        String value = String.valueOf(
            invitationCommonDocument.getObject("xwiki:Invitation.WebHome").getProperty("messageBodyTemplate")
                .getValue());
        this.oldcore.getScriptContext().setAttribute("messageBody", "first line\nsecond <b>line</b>\r\nthird line",
            GLOBAL_SCOPE);
        com.xpn.xwiki.api.Document testDocument = new com.xpn.xwiki.api.Document(
            this.xwiki.getDocument(new DocumentReference("xwiki", "Space", "Test"), this.context), this.context);
        Document document = Jsoup.parse(testDocument.getRenderedContent(value, XWIKI_2_0.toIdString()));
        Element message = document.selectFirst("p[style*=font-size]");
        assertEquals(List.of("first line", "second <b>line</b>", "third line"),
            message.textNodes().stream().map(TextNode::text).map(String::trim).toList());
        assertEquals(2, message.select("br").size());
    }
}
