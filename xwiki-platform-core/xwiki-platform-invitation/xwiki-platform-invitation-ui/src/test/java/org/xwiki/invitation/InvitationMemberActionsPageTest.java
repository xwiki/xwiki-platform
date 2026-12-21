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

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.csrf.script.CSRFTokenScriptService;
import org.xwiki.localization.macro.internal.TranslationMacro;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.properties.internal.converter.ListConverter;
import org.xwiki.properties.internal.converter.ObjectArrayConverter;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultExtendedRenderingConfiguration;
import org.xwiki.rendering.internal.configuration.RenderingConfigClassDocumentConfigurationSource;
import org.xwiki.rendering.internal.macro.message.InfoMessageMacro;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.TestNoScriptMacro;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.web.XWikiServletRequestStub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Test of {@code Invitation.InvitationMemberActions}.
 *
 * @version $Id$
 * @since 15.0RC1
 * @since 14.4.8
 * @since 14.10.4
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@ComponentList({
    TranslationMacro.class,
    ObjectArrayConverter.class,
    ListConverter.class,
    InfoMessageMacro.class,
    TestNoScriptMacro.class,
    CSRFTokenScriptService.class,
    // Start - Required in addition of RenderingScriptServiceComponentList
    DefaultExtendedRenderingConfiguration.class,
    RenderingConfigClassDocumentConfigurationSource.class,
    // End - Required in additional of RenderingScriptServiceComponentList
})
@WCAG
class InvitationMemberActionsPageTest extends PageTest
{
    private static final DocumentReference INVITATION_COMMON_DOCUMENT_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationCommon");

    private static final DocumentReference INVITATION_MEMBER_ACTIONS_DOCUMENT_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationMemberActions");

    private static final DocumentReference INVITATION_CLASS_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "WebHome");

    private static final DocumentReference INVITATION_CONFIG_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationConfig");

    private static final DocumentReference INVITATION_MAIL_CLASS_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationMailClass");

    private static final DocumentReference INVITATION_MEMBERS_COMMON_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationMembersCommon");

    private static final DocumentReference INVITATION_MESSAGES_REFERENCE =
        new DocumentReference("xwiki", "Invitation", "InvitationMessages");

    @MockComponent
    private CSRFToken csrfToken;

    @BeforeEach
    void setUp() throws Exception
    {
        loadPage(INVITATION_COMMON_DOCUMENT_REFERENCE);
    }

    @Test
    void escapeInfoMessageInternalDocumentParameter() throws Exception
    {
        XWikiDocument invitationGuestActionsDocument = loadPage(INVITATION_MEMBER_ACTIONS_DOCUMENT_REFERENCE);

        // Set a non-guest user as otherwise the rendering stops early.
        this.context.setUserReference(new DocumentReference("xwiki", "XWiki", "U1"));

        // Set up the current doc in the context so that $doc is bound in scripts
        this.context.setDoc(
            this.xwiki.getDocument(new DocumentReference("xwiki", "]] {{noscript/}}", "Page"), this.context));

        Document document = Jsoup.parse(invitationGuestActionsDocument.getRenderedContent(this.context));
        Element infomessage = document.selectFirst(".infomessage");
        assertEquals("xe.invitation.internalDocument []] {{noscript/}}.WebHome]", infomessage.text());
    }

    @Test
    void escapeNotSpamSuccessMessageMemo() throws Exception
    {
        AuthorizationManager authorizationManager = this.componentManager.getInstance(AuthorizationManager.class);
        when(authorizationManager.hasAccess(any(), any(), any())).thenReturn(true);
        when(this.csrfToken.isTokenValid(any())).thenReturn(true);

        loadPage(INVITATION_CLASS_REFERENCE);
        loadPage(INVITATION_CONFIG_REFERENCE);
        loadPage(INVITATION_MAIL_CLASS_REFERENCE);
        loadPage(INVITATION_MEMBERS_COMMON_REFERENCE);
        XWikiDocument memberActionsDocument = loadPage(INVITATION_MEMBER_ACTIONS_DOCUMENT_REFERENCE);

        XWikiDocument messagesDocument = this.xwiki.getDocument(INVITATION_MESSAGES_REFERENCE, this.context);
        BaseObject message = messagesDocument.newXObject(INVITATION_MAIL_CLASS_REFERENCE, this.context);
        message.setStringValue("messageID", "message1");
        message.setStringValue("messageGroupID", "group1");
        message.setStringValue("status", "reported");
        message.setLargeStringValue("history", "");
        this.xwiki.saveDocument(messagesDocument, this.context);

        this.context.setUserReference(new DocumentReference("xwiki", "XWiki", "U1"));
        this.context.setDoc(memberActionsDocument);

        this.request.put("doAction_notSpam", "");
        this.request.put("confirm", "y");
        this.request.put("messageID", "message1");
        this.request.put("memo", "]] {{noscript/}}");
        this.request.put("form_token", "token");
        XWikiServletRequestStub postRequest = spy(this.request);
        doReturn("POST").when(postRequest).getMethod();
        this.context.setRequest(postRequest);

        Document document = Jsoup.parse(memberActionsDocument.getRenderedContent(this.context));
        Element infoMessage = document.selectFirst("#invitation-action-message .infomessage");
        assertEquals("xe.invitation.doUserActionOnMultipleMessages.notSpam.successMessage []] {{noscript/}}]",
            infoMessage.text());
    }
}
