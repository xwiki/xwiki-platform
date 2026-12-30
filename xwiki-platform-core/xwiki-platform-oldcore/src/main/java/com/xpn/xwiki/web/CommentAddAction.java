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
package com.xpn.xwiki.web;

import java.util.Arrays;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.script.ScriptContext;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.xwiki.captcha.Captcha;
import org.xwiki.captcha.CaptchaConfiguration;
import org.xwiki.component.annotation.Component;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.stability.SuppressForbidden;
import org.xwiki.store.TemporaryAttachmentSessionsManager;
import org.xwiki.user.CurrentUserReference;
import org.xwiki.user.UserReferenceResolver;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.BaseProperty;
import com.xpn.xwiki.objects.StringProperty;
import com.xpn.xwiki.objects.classes.BaseClass;
import com.xpn.xwiki.user.api.XWikiRightService;

/**
 * Action used to post a comment on a page, adds a comment object to the document and saves it, requires comment right
 * but not edit right.
 *
 * @version $Id$
 */
@Component
@Named("commentadd")
@Singleton
public class CommentAddAction extends XWikiAction
{
    /**
     * The name of the XWikiComments property identifying the author.
     */
    private static final String AUTHOR_PROPERTY_NAME = "author";

    /**
     * The name of the space where user profiles are kept.
     */
    private static final String USER_SPACE_PREFIX = "XWiki.";

    /**
     * The name of the request parameter specifying the template to render instead of the default one.
     */
    private static final String XPAGE_PARAMETER = "xpage";

    @Inject
    private Logger logger;

    @Inject
    private UserReferenceResolver<CurrentUserReference> currentUserReferenceUserReferenceResolver;

    @Inject
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    @Inject
    private ContextualAuthorizationManager authorization;

    @Override
    protected Class<? extends XWikiForm> getFormClass()
    {
        return ObjectAddForm.class;
    }

    @Override
    public boolean action(XWikiContext context) throws XWikiException
    {
        // CSRF prevention
        if (!csrfTokenCheck(context)) {
            return false;
        }

        XWiki xwiki = context.getWiki();
        XWikiResponse response = context.getResponse();
        XWikiDocument doc = context.getDoc();
        ObjectAddForm oform = (ObjectAddForm) context.getForm();

        // Make sure this class exists
        BaseClass baseclass = xwiki.getCommentsClass(context);
        if (doc.isNew()) {
            return true;
        } else if (XWikiRightService.isGuest(context.getUserReference()) && !checkCaptcha(context)) {
            getCurrentScriptContext().setAttribute("captchaAnswerWrong", Boolean.TRUE, ScriptContext.ENGINE_SCOPE);
        } else {
            // className = XWiki.XWikiComments
            String className = baseclass.getName();
            // Create a new comment object and mark the document as dirty.
            BaseObject object = doc.newObject(className, context);
            // TODO The map should be pre-filled with empty strings for all class properties, just like in
            // ObjectAddAction, so that properties missing from the request are still added to the database.
            baseclass.fromMap(oform.getObject(className), object);
            // Comment author checks
            if (XWikiRightService.isGuest(context.getUserReference())) {
                // Guests should not be allowed to enter names that look like real XWiki user names.
                String author = ((BaseProperty) object.get(AUTHOR_PROPERTY_NAME)).getValue() + "";
                author = StringUtils.remove(author, ':');
                while (author.startsWith(USER_SPACE_PREFIX)) {
                    author = Strings.CS.removeStart(author, USER_SPACE_PREFIX);
                }
                // We need to make sure the author will fit in a String property, this is mostly a protection against
                // spammers who try to put large texts in this field
                int limit = xwiki.getStore().getLimitSize(context, StringProperty.class, "value");
                author = author.substring(0, Math.min(author.length(), limit));
                object.set(AUTHOR_PROPERTY_NAME, author, context);
            } else {
                // A registered user must always post with his name.
                object.set(AUTHOR_PROPERTY_NAME, context.getUser(), context);
            }
            // We only update the original author of the document to avoid changing the effective one.
            doc.getAuthors().setOriginalMetadataAuthor(
                this.currentUserReferenceUserReferenceResolver.resolve(CurrentUserReference.INSTANCE));

            String comment = localizePlainOrKey("core.comment.addComment");

            // Users with edit right on the commented page can upload files while adding / editing the comment (e.g.
            // upload an image to be inserted in the comment).
            handleTemporaryUploadedFiles(doc, context.getRequest());

            // Save the new comment.
            if (!saveComment(doc, comment, context)) {
                return false;
            }
        }
        // If xpage is specified then allow the specified template to be parsed.
        if (context.getRequest().get(XPAGE_PARAMETER) != null) {
            return true;
        }
        // forward to edit
        String redirect = Utils.getRedirect("edit", context);
        sendRedirect(response, redirect);
        return false;
    }

    /**
     * Saves the document holding the comment. When the save fails and the request specifies an {@code xpage}, logs the
     * error and writes it in the response: that template would otherwise be rendered instead of the exception one, and
     * display the comment as if it had been saved.
     *
     * @param doc the document holding the comment
     * @param versionComment the comment of the new version of the document
     * @param context the XWiki context
     * @return {@code true} if the document is saved, {@code false} if the error has been written in the response
     * @throws XWikiException if the save fails and the request doesn't specify any {@code xpage}
     */
    boolean saveComment(XWikiDocument doc, String versionComment, XWikiContext context) throws XWikiException
    {
        try {
            context.getWiki().saveDocument(doc, versionComment, true, true, context);
            return true;
        } catch (Exception e) {
            if (context.getRequest().get(XPAGE_PARAMETER) == null) {
                throw e;
            }
            this.logger.warn("Failed to save the comment on page [{}]", doc.getDocumentReference(), e);
            writeAjaxErrorResponse(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                localizePlainOrKey("core.editors.saveandcontinue.exceptionWhileSaving", e.getMessage()), context);
            return false;
        }
    }

    @Override
    public String render(XWikiContext context) throws XWikiException
    {
        if (context.getDoc().isNew()) {
            context.put("message", "nocommentwithnewdoc");
            return "exception";
        }
        return "";
    }

    /**
     * Checks the request and validates the CAPTCHA answer, if needed, against the CAPTCHA module. This makes xwiki-core
     * dependent on xwiki-captcha and should be removed as soon as possible.
     *
     * @param context The XWikiContext for getting the request and whether guest comment requires a CAPTCHA
     * @return true if the CAPTCHA answer is correct or if CAPTCHA is not required
     * @since 2.3M1
     */
    private boolean checkCaptcha(XWikiContext context)
    {
        if (context.getWiki().getSpacePreferenceAsInt("guest_comment_requires_captcha", 0, context) == 1) {
            CaptchaConfiguration captchaConfiguration =
                Utils.getComponent(org.xwiki.captcha.CaptchaConfiguration.class);
            String defaultCaptchaName = captchaConfiguration.getDefaultName();
            try {
                Captcha captcha = Utils.getComponent(org.xwiki.captcha.Captcha.class, defaultCaptchaName);

                return captcha.isValid();
            } catch (Exception e) {
                this.logger.error("Failed to verify CAPTCHA of type [{}]. Assuming wrong answer.",
                    defaultCaptchaName, e);
                return false;
            }
        } else {
            return true;
        }
    }

    @Deprecated(since = "17.0.0RC1")
    // Deprecated backward compatible method that exposes javax.servlet types.
    @SuppressForbidden
    protected void handleTemporaryUploadedFiles(XWikiDocument document, XWikiRequest request) throws XWikiException
    {
        String[] uploadedFiles = request.getParameterValues("uploadedFiles");
        if (uploadedFiles != null && this.authorization.hasAccess(Right.EDIT, document.getDocumentReference())) {
            this.temporaryAttachmentSessionsManager.attachTemporaryAttachmentsInDocument(document,
                Arrays.asList(uploadedFiles));
        }
    }
}
