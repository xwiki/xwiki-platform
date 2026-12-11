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
package org.xwiki.internal.attachment;

import java.util.Collections;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.container.Container;
import org.xwiki.container.Request;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;
import org.xwiki.http.URIUtils;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.Right;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.api.Attachment;
import com.xpn.xwiki.api.Document;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.web.DownloadAction;

/**
 * Generic check to define if an attachment can be provided inline or if it needs to be downloaded.
 *
 * @version $Id$
 * @since 18.4.0RC1
 */
@Component(roles = XWikiAttachmentSecurityManager.class)
@Singleton
public class XWikiAttachmentSecurityManager
{
    /**
     * The name of the HTTP response header controlling whether browsers may guess the type of the served content
     * from the content itself ("MIME sniffing") instead of honoring the declared {@code Content-Type}.
     *
     * @since 18.10.0RC1
     */
    public static final String CONTENT_TYPE_OPTIONS_HEADER = "X-Content-Type-Options";

    /**
     * The value of the {@link #CONTENT_TYPE_OPTIONS_HEADER} header to send with the responses serving stored files
     * (attachments, skin files and resources), so that browsers honor their declared {@code Content-Type}, from
     * which {@link #shouldBeDownloaded(String)} also decides whether they are displayed inline. Note that it also
     * makes browsers refuse to execute a script or to apply a style sheet served with a type other than a
     * JavaScript or CSS one.
     *
     * @since 18.10.0RC1
     */
    public static final String CONTENT_TYPE_OPTIONS_NOSNIFF = "nosniff";

    @Inject
    @Named("xwikiproperties")
    private ConfigurationSource configuration;

    @Inject
    private AuthorizationManager authorizationManager;

    @Inject
    private CrossOriginFontManager crossOriginFontManager;

    @Inject
    private Container container;

    @Inject
    private Provider<XWikiContext> contextProvider;

    /**
     * Check if an attachment should be downloaded or can be displayed inline.
     * Attachments should be downloaded if:
     * <ul>
     *     <li>the request contains a force-download parameter with the value 1</li>
     *     <li>or the mimetype is part of the forceDownload property list</li>
     *     <li>or no custom whitelist exists and a custom blacklist exists and contains the mimetype and the attachment
     *     has not been added by a user with programming rights</li>
     *     <li>or the whitelist (default or custom) does not contains the mimetype and the attachment has not been added
     *     by a user with programming rights</li>
     * </ul>
     *
     * Note that in the case of the request does not contain a force-downloaded parameter with the value 1 and the
     * mimetype is not part of the forceDownload property list, but the attachment has been added by a user with
     * programming right, then the attachment is always displayed inline.
     *
     * @param attachment the attachment to check if it should be downloaded or provided inline.
     * @return {@code true} if the attachment should be downloaded, and {@code false} if it can be displayed inline.
     */
    public boolean shouldBeDownloaded(Attachment attachment)
    {
        if (attachment != null) {
            DocumentReference authorReference = attachment.getAuthorReference();
            boolean hasPR = this.authorizationManager.hasAccess(Right.PROGRAM, authorReference,
                this.contextProvider.get().getWikiReference());
            String mimeType = attachment.getMimeType();
            return shouldBeDownloaded(mimeType, hasPR);
        } else {
            return true;
        }
    }

    /**
     * Same as {@link #shouldBeDownloaded(Attachment)}: wrap the given attachment to call it.
     *
     * @param attachment the attachment to test if it should be downloaded or displayed inline.
     * @return {@code true} if the attachment should be downloaded, and {@code false} if it can be displayed inline.
     * @see #shouldBeDownloaded(Attachment)
     */
    public boolean shouldBeDownloaded(XWikiAttachment attachment)
    {
        if (attachment != null) {
            XWikiContext context = this.contextProvider.get();
            Document attachmentDoc = new Document(attachment.getDoc(), context);
            return shouldBeDownloaded(new Attachment(attachmentDoc, attachment, context));
        } else {
            return true;
        }
    }

    private boolean shouldBeDownloaded(String mimeType, boolean hasPR)
    {
        boolean result;
        Request request = this.container.getRequest();
        boolean whiteListExists = configuration.containsKey(DownloadAction.WHITELIST_PROPERTY);
        boolean blackListExists = configuration.containsKey(DownloadAction.BLACKLIST_PROPERTY);
        List<String> blackList = configuration.getProperty(DownloadAction.BLACKLIST_PROPERTY, Collections.emptyList());
        List<String> whiteList =
            configuration.getProperty(DownloadAction.WHITELIST_PROPERTY, DownloadAction.MIMETYPE_WHITELIST);
        List<String> forceDownloadList =
            configuration.getProperty(DownloadAction.FORCE_DOWNLOAD_PROPERTY, Collections.emptyList());

        if ("1".equals(request.getParameter("force-download")) || forceDownloadList.contains(mimeType)) {
            result = true;
        } else if (hasPR) {
            result = false;
        } else if (blackListExists && !whiteListExists) {
            result = blackList.contains(mimeType);
        } else {
            result = !whiteList.contains(mimeType);
        }
        return result;
    }

    /**
     * Check if a resource with a given mimetype should be downloaded or can be displayed inline.
     * Attachments should be downloaded if:
     * <ul>
     *     <li>the request contains a force-download parameter with the value 1</li>
     *     <li>or the mimetype is part of the forceDownload property list</li>
     *     <li>or no custom whitelist exists and a custom blacklist exists and contains the mimetype</li>
     *     <li>or the whitelist (default or custom) does not contains the mimetype</li>
     * </ul>
     *
     * @param mimeType the mimetype of the resource to check if it should be downloaded or provided inline.
     * @return {@code true} if the resource should be downloaded, and {@code false} if it can be displayed inline.
     */
    public boolean shouldBeDownloaded(String mimeType)
    {
        return shouldBeDownloaded(mimeType, false);
    }

    /**
     * Indicates whether pages of any origin may read the attachment, which browsers require to use a font referenced
     * from a style sheet of another origin (for example a skin stored in the main wiki of a farm, used by a wiki on
     * another domain). Browsers request such fonts without credentials, so only fonts that guests can view need it.
     *
     * @param attachment the attachment that is sent
     * @return {@code true} if the attachment is a font (according to its file name) and guests are allowed to view it
     * @since 19.0.0RC1
     * @since 18.10.1
     * @since 18.4.10
     * @since 17.10.16
     * @since 16.10.20
     */
    public boolean isCrossOriginAllowed(XWikiAttachment attachment)
    {
        // A null user reference stands for guests.
        return attachment != null && this.crossOriginFontManager.isFont(attachment.getFilename())
            && this.authorizationManager.hasAccess(Right.VIEW, null, attachment.getReference());
    }

    /**
     * Provide the value to use for a {@code Content-Disposition} header based on the filename and whether the
     * resource should be downloaded or not.
     * @param filename the name of the resource to serve
     * @param shouldBeDownloaded whether the resource should be downloaded or served inline
     * @return the value to be used in a {@code Content-Disposition} response header
     * @since 18.4.0
     */
    public String getContentDispositionHeader(String filename, boolean shouldBeDownloaded)
    {
        // The inline attribute of Content-Disposition tells the browser that they should display
        // the downloaded file in the page (see http://www.ietf.org/rfc/rfc1806.txt for more
        // details). We do this so that JPG, GIF, PNG, etc are displayed without prompting a Save
        // dialog box. However, all mime types that cannot be displayed by the browser do prompt a
        // Save dialog box (exe, zip, xar, etc).
        String dispType = (shouldBeDownloaded) ? "attachment" : "inline";
        return String.format("%s; filename*=utf-8''%s", dispType, URIUtils.encodePathSegment(filename));
    }
}
