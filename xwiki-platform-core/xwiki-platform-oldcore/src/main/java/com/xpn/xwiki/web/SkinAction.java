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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;

import javax.inject.Named;
import javax.inject.Singleton;

import jakarta.inject.Inject;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;
import org.xwiki.environment.Environment;
import org.xwiki.internal.attachment.XWikiAttachmentSecurityManager;
import org.xwiki.jakartabridge.servlet.JakartaServletBridge;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.ObjectPropertyReference;
import org.xwiki.security.authorization.AuthorExecutor;
import org.xwiki.security.authorization.DocumentAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.user.UserReferenceSerializer;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.user.api.XWikiRightService;
import com.xpn.xwiki.util.Util;

/**
 * <p>
 * Action for serving skin files. It allows skins to be defined using XDocuments as skins, by letting files be placed as
 * text fields in an XWiki.XWikiSkins object, or as attachments to the document, or as a file in the filesystem. If the
 * file is not found in the current skin, then it is searched in its base skin, and eventually in the default base
 * skins,
 * </p>
 * <p>
 * This action indicates that the results should be publicly cacheable for 30 days.
 * </p>
 *
 * @version $Id$
 * @since 1.0
 */
@Component
@Named("skin")
@Singleton
public class SkinAction extends XWikiAction
{

    /**
     * Path delimiter.
     */
    private static final String DELIMITER = "/";

    /**
     * The directory where the skins are placed in the webapp.
     */
    private static final String SKINS_DIRECTORY = "skins";

    /**
     * The directory where resources are placed in the webapp.
     */
    private static final String RESOURCES_DIRECTORY = "resources";

    private static final String DOCDOESNOTEXIST = "docdoesnotexist";

    /**
     * Logging helper.
     */
    @Inject
    private Logger logger;

    @Inject
    private Environment environment;

    @Inject
    private XWikiAttachmentSecurityManager attachmentSecurityManager;

    @Inject
    private CrossOriginFontManager crossOriginFontManager;

    @Inject
    private DocumentAuthorizationManager documentAuthorizationManager;

    @Inject
    private AuthorExecutor authorExecutor;

    @Inject
    private EntityReferenceSerializer<String> entityReferenceSerializer;

    @Inject
    @Named("document")
    private UserReferenceSerializer<DocumentReference> documentUserSerializer;

    @Override
    public boolean action(XWikiContext context) throws XWikiException
    {
        // Disallow template override with xpage parameter.
        if (!DOCDOESNOTEXIST.equals(Utils.getPage(context.getRequest(), DOCDOESNOTEXIST))) {
            throw new XWikiException(XWikiException.MODULE_XWIKI, XWikiException.ERROR_XWIKI_ACCESS_DENIED,
                "Template may not be overridden with 'xpage' in [skin] action.");
        }

        return super.action(context);
    }

    @Override
    public String render(XWikiContext context) throws XWikiException
    {
        try {
            return render(context.getRequest().getPathInfo(), context);
        } catch (IOException e) {
            context.getResponse().setStatus(404);
            return DOCDOESNOTEXIST;
        }
    }

    public String render(String path, XWikiContext context) throws XWikiException, IOException
    {
        // This Action expects an incoming Entity URL of the type:
        // http://localhost:8080/xwiki/bin/skin/<path to resource on the filesystem, relative to the xwiki webapp>
        // Example 1 (fs skin file): .../bin/skin/skins/flamingo/style.css?...
        // Example 2 (fs resource file): .../bin/skin/resources/uicomponents/search/searchSuggest.css
        // Example 3 (wiki skin attachment or xproperty): .../bin/skin/XWiki/DefaultSkin/somefile.css
        //
        // TODO: The mapping to an Entity URL is hackish and needs to be fixed,
        // see https://jira.xwiki.org/browse/XWIKI-12449

        // Since we support Nested Spaces, these two examples will be mapped as the following Attachment References:
        // Example 1: skins.flamingo@style\.css
        // Example 2: resources.uicomponents.search@searchSuggest\.css
        // Example 3: XWiki.DefaultSkin@somefile\.css

        XWiki xwiki = context.getWiki();

        // Since skin paths usually contain the name of skin document, it is likely that the context document belongs to
        // the current skin.
        XWikiDocument doc = context.getDoc();

        // The base skin could be either a filesystem directory, or an xdocument.
        String baseskin = xwiki.getBaseSkin(context, true);
        XWikiDocument baseskindoc = xwiki.getDocument(baseskin, context);

        // The default base skin is always a filesystem directory.
        String defaultbaseskin = xwiki.getDefaultBaseSkin(context);

        this.logger.debug("document: [{}] ; baseskin: [{}] ; defaultbaseskin: [{}]",
            doc.getDocumentReference(), baseskin, defaultbaseskin);

        // Since we don't know exactly what does the URL point at, meaning that we don't know where the skin identifier
        // ends and where the path to the file starts, we must try to split at every '/' character.
        int idx = path.lastIndexOf(DELIMITER);
        boolean found = false;
        while (idx > 0) {
            try {
                String filename = Util.decodeURI(path.substring(idx + 1), context);
                this.logger.debug("Trying [{}]", filename);

                // Try on the current skin document.
                if (renderSkin(filename, doc, context)) {
                    found = true;
                    break;
                }

                // Try on the base skin document, if it is not the same as above.
                if (StringUtils.isNotEmpty(baseskin) && !doc.getName().equals(baseskin)
                    && renderSkin(filename, baseskindoc, context)) {
                    found = true;
                    break;
                }

                // Try on the default base skin, if it wasn't already tested above.
                // defaultbaseskin can only be on the filesystem, so don't try to use it as a
                // skin document.
                if (StringUtils.isNotEmpty(baseskin)
                    && !(doc.getName().equals(defaultbaseskin) || baseskin.equals(defaultbaseskin))
                    && renderSkinFileFromResource(defaultbaseskin, filename, context)) {
                    found = true;
                    break;
                }

                // Try in the resources directory.
                if (renderFileFromResource(getResourcePath(), filename, context)) {
                    found = true;
                    break;
                }
            } catch (XWikiException ex) {
                if (ex.getCode() == XWikiException.ERROR_XWIKI_APP_SEND_RESPONSE_EXCEPTION) {
                    // This means that the response couldn't be sent, although the file was
                    // successfully found. Signal this further, and stop trying to render.
                    throw ex;
                }
                this.logger.debug(String.valueOf(idx), ex);
            }
            idx = path.lastIndexOf(DELIMITER, idx - 1);
        }
        if (!found) {
            context.getResponse().setStatus(404);
            return DOCDOESNOTEXIST;
        }
        return null;
    }

    /**
     * Get the path for the given skin file in the given skin.
     *
     * @param filename Name of the file.
     * @param skin Name of the skin to search in.
     * @throws IOException if filename is invalid
     * @deprecated use {@link Environment#getResource(String, String)} or
     *             {@link Environment#getResourceAsStream(String, String)} instead
     */
    @Deprecated(since = "18.2.0, 17.10.5")
    public String getSkinFilePath(String filename, String skin) throws IOException
    {
        String path = URI.create(getSkinPath(skin) + filename).normalize().toString();
        // Test to prevent someone from using "../" in the filename!
        if (!path.startsWith(DELIMITER + SKINS_DIRECTORY)) {
            this.logger.warn("Illegal access, tried to use file [{}] as a skin. Possible break-in attempt!", path);
            throw new IOException("Invalid filename: '" + filename + "' for skin '" + skin + "'");
        }
        return path;
    }

    private String getSkinPath(String skin)
    {
        return DELIMITER + SKINS_DIRECTORY + DELIMITER + skin + DELIMITER;
    }

    private String getResourcePath()
    {
        return DELIMITER + RESOURCES_DIRECTORY + DELIMITER;
    }

    /**
     * Get the path for the given file in resources.
     *
     * @param filename Name of the file.
     * @throws IOException if filename is invalid
     * @deprecated use {@link Environment#getResource(String, String)} or
     *             {@link Environment#getResourceAsStream(String, String)} instead
     */
    @Deprecated(since = "18.2.0, 17.10.5")
    public String getResourceFilePath(String filename) throws IOException
    {
        String path = URI.create(getResourcePath() + filename).normalize().toString();
        // Test to prevent someone from using "../" in the filename!
        if (!path.startsWith(DELIMITER + RESOURCES_DIRECTORY)) {
            this.logger.warn("Illegal access, tried to use file [{}] as a resource. Possible break-in attempt!", path);
            throw new IOException("Invalid filename: '" + filename + "'");
        }
        return path;
    }

    /**
     * Tries to serve a skin file using {@code doc} as a skin document. The file is searched in the following places:
     * <ol>
     * <li>As the content of a property with the same name as the requested filename, from an XWikiSkins object attached
     * to the document.</li>
     * <li>As the content of an attachment with the same name as the requested filename.</li>
     * <li>As a file located on the filesystem, in the directory with the same name as the current document (in case the
     * URL was actually pointing to {@code /skins/directory/file}).</li>
     * </ol>
     *
     * @param filename The name of the skin file that should be rendered.
     * @param doc The skin {@link XWikiDocument document}.
     * @param context The current {@link XWikiContext request context}.
     * @return {@code true} if the attachment was found and the content was successfully sent.
     * @throws XWikiException If the attachment cannot be loaded.
     * @throws IOException if the filename is invalid
     */
    private boolean renderSkin(String filename, XWikiDocument doc, XWikiContext context)
        throws XWikiException, IOException
    {
        this.logger.debug("Rendering file [{}] within the [{}] document", filename, doc.getDocumentReference());
        try {
            if (doc.isNew()) {
                this.logger.debug("[{}] is not a document", doc.getDocumentReference().getName());
            } else {
                return renderFileFromObjectField(filename, doc, context)
                    || renderFileFromAttachment(filename, doc, context) || (SKINS_DIRECTORY.equals(doc.getSpace())
                        && renderSkinFileFromResource(doc.getName(), filename, context));
            }
        } catch (IOException e) {
            throw new XWikiException(XWikiException.MODULE_XWIKI_APP,
                XWikiException.ERROR_XWIKI_APP_SEND_RESPONSE_EXCEPTION, "Exception while sending response:", e);
        }

        return renderSkinFileFromResource(doc.getName(), filename, context);
    }

    /**
     * Tries to serve a skin file from the environment resources.
     *
     * @param skinName the name of the skin
     * @param path Path of the file that should be rendered.
     * @param context The current {@link XWikiContext request context}.
     * @return {@code true} if the file was found and its content was successfully sent.
     * @throws XWikiException If the response cannot be sent.
     */
    private boolean renderSkinFileFromResource(String skinName, String path, XWikiContext context) throws XWikiException
    {
        this.logger.debug("Rendering filesystem file from path [{}] in skin [{}]", path, skinName);

        // Make sure the skin exist
        if (this.environment.getResource(SKINS_DIRECTORY, skinName + "/") == null) {
            this.logger.debug("No filesystem skin with name [{}] can be found in resources", skinName);

            return false;
        }

        return renderFileFromResource(getSkinPath(skinName), path, context);
    }

    /**
     * Tries to serve a file from the envribment resources.
     *
     * @param prefixPath the prefix to search for the resource file
     * @param path the path of the file that should be rendered.
     * @param context The current {@link XWikiContext request context}.
     * @return {@code true} if the file was found and its content was successfully sent.
     * @throws XWikiException If the response cannot be sent.
     */
    private boolean renderFileFromResource(String prefixPath, String path, XWikiContext context) throws XWikiException
    {
        XWikiResponse response = context.getResponse();
        try (InputStream input = this.environment.getResourceAsStream(prefixPath, path)) {
            if (input != null) {
                byte[] data = IOUtils.toByteArray(input);
                if (data != null && data.length > 0) {
                    String filename = path.substring(path.lastIndexOf("/") + 1, path.length());

                    Date modified = null;

                    // Evaluate the file only if it's of a supported type.
                    String mimetype = context.getEngineContext().getMimeType(filename.toLowerCase());
                    if (isCssMimeType(mimetype) || isJavascriptMimeType(mimetype) || isLessCssFile(filename)) {
                        // Always force UTF-8, as this is the assumed encoding for text files.
                        String rawContent = new String(data, StandardCharsets.UTF_8);

                        // Evaluate the content with the rights of the superadmin user, since this is a filesystem file.
                        DocumentReference superadminUserReference = new DocumentReference(context.getMainXWiki(),
                            XWiki.SYSTEM_SPACE, XWikiRightService.SUPERADMIN_USER);
                        String evaluatedContent =
                            evaluateVelocity(rawContent, path, superadminUserReference, null, context);

                        byte[] newdata = evaluatedContent.getBytes(StandardCharsets.UTF_8);
                        // If the content contained velocity code, then it should not be cached
                        if (Arrays.equals(newdata, data)) {
                            modified = this.environment.getResourceLastModified(prefixPath, path);
                        } else {
                            data = newdata;
                        }

                        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    } else {
                        modified = this.environment.getResourceLastModified(prefixPath, path);
                    }

                    // Use current date by default
                    if (modified == null) {
                        modified = new Date();
                    }

                    // Write the content to the response's output stream.
                    setupHeaders(response, mimetype, modified, data.length);
                    // Files of the file system are public, and fonts must be readable from other origins (for example
                    // by a wiki of a farm on another domain).
                    if (this.crossOriginFontManager.isFont(filename)) {
                        this.crossOriginFontManager.allowCrossOriginAccess(JakartaServletBridge.toJakarta(response));
                    }
                    try {
                        response.getOutputStream().write(data);
                    } catch (IOException e) {
                        throw new XWikiException(XWikiException.MODULE_XWIKI_APP,
                            XWikiException.ERROR_XWIKI_APP_SEND_RESPONSE_EXCEPTION, "Exception while sending response", e);
                    }

                    return true;
                }
            }
        } catch (IOException ex) {
            this.logger.info("Skin file [{}] does not exist or cannot be accessed. Root cause is [{}]", path,
                ExceptionUtils.getRootCauseMessage(ex));
        }

        return false;
    }

    /**
     * Tries to serve the content of an XWikiSkins object field as a skin file.
     *
     * @param filename The name of the skin file that should be rendered.
     * @param doc The skin {@link XWikiDocument document}.
     * @param context The current {@link XWikiContext request context}.
     * @return {@code true} if the object exists, and the field is set to a non-empty value, and its content was
     *         successfully sent.
     * @throws IOException If the response cannot be sent.
     */
    public boolean renderFileFromObjectField(String filename, XWikiDocument doc, final XWikiContext context)
        throws IOException
    {
        this.logger.debug("... as object property");

        BaseObject object = doc.getObject("XWiki.XWikiSkins");
        String content = null;
        if (object != null) {
            content = object.getStringValue(filename);
        }

        if (!StringUtils.isBlank(content)) {
            XWiki xwiki = context.getWiki();

            // Evaluate the file only if it's of a supported type.
            String mimetype = xwiki.getEngineContext().getMimeType(filename.toLowerCase());
            if (isCssMimeType(mimetype) || isJavascriptMimeType(mimetype)) {
                final ObjectPropertyReference propertyReference =
                    new ObjectPropertyReference(filename, object.getReference());

                // The object properties are written by the effective metadata author of the document, so the content
                // is evaluated with the rights of that author, provided the author is allowed to write scripts.
                DocumentReference author = getEffectiveMetadataAuthor(doc);
                if (isVelocityAllowed(author, doc)) {
                    content = evaluateVelocity(content, propertyReference, author, doc.getDocumentReference(),
                        context);
                } else {
                    this.logger.warn("The Velocity code of [{}] is not evaluated because its author [{}] doesn't have "
                        + "script right on the document.", propertyReference, author);
                }
            }

            // Prepare the response.
            XWikiResponse response = context.getResponse();
            // Since object fields are read as unicode strings, the result does not depend on the wiki encoding. Force
            // the output to UTF-8.
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());

            // Write the content to the response's output stream.
            byte[] data = content.getBytes(StandardCharsets.UTF_8);
            setupHeaders(response, mimetype, doc.getDate(), data.length);
            response.getOutputStream().write(data);

            return true;
        } else {
            this.logger.debug("Object field not found or empty");
        }

        return false;
    }

    private DocumentReference getEffectiveMetadataAuthor(XWikiDocument doc)
    {
        return this.documentUserSerializer.serialize(doc.getAuthors().getEffectiveMetadataAuthor());
    }

    /**
     * Velocity code is evaluated with the rights of its author, so that author must be allowed to write scripts on the
     * document holding the code, and the document must not be restricted (i.e. its scripts must not be disabled).
     *
     * @param author the author of the Velocity code
     * @param doc the document holding the Velocity code
     * @return {@code true} if the Velocity code can be evaluated
     */
    private boolean isVelocityAllowed(DocumentReference author, XWikiDocument doc)
    {
        return !doc.isRestricted() && this.documentAuthorizationManager.hasAccess(Right.SCRIPT, EntityType.DOCUMENT,
            author, doc.getDocumentReference());
    }

    private String evaluateVelocity(String content, EntityReference reference, DocumentReference author,
        final DocumentReference sourceDocument, XWikiContext context)
    {
        String namespace = this.entityReferenceSerializer.serialize(reference);

        return evaluateVelocity(content, namespace, author, sourceDocument, context);
    }

    private String evaluateVelocity(final String content, final String namespace, final DocumentReference author,
        final DocumentReference sourceDocument, final XWikiContext context)
    {
        String result = content;

        try {
            result = this.authorExecutor.call(() -> context.getWiki().evaluateVelocity(content, namespace), author,
                sourceDocument);
        } catch (Exception e) {
            // Should not happen since there is nothing in the call() method throwing an exception.
            this.logger.error("Failed to evaluate velocity content for namespace [{}] with the rights of the user [{}]",
                namespace, author, e);
        }

        return result;
    }

    /**
     * Tries to serve the content of an attachment as a skin file.
     *
     * @param filename The name of the skin file that should be rendered.
     * @param doc The skin {@link XWikiDocument document}.
     * @param context The current {@link XWikiContext request context}.
     * @return {@code true} if the attachment was found and its content was successfully sent.
     * @throws IOException If the response cannot be sent.
     * @throws XWikiException If the attachment cannot be loaded.
     */
    public boolean renderFileFromAttachment(String filename, XWikiDocument doc, XWikiContext context)
        throws IOException, XWikiException
    {
        this.logger.debug("... as attachment");

        XWikiAttachment attachment = doc.getAttachment(filename);
        if (attachment != null) {
            XWiki xwiki = context.getWiki();
            XWikiResponse response = context.getResponse();

            // Evaluate the file only if it's of a supported type.
            String mimetype = xwiki.getEngineContext().getMimeType(filename.toLowerCase());
            if (isCssMimeType(mimetype) || isJavascriptMimeType(mimetype)) {
                byte[] data = attachment.getContent(context);
                // Always force UTF-8, as this is the assumed encoding for text files.
                String velocityCode = new String(data, StandardCharsets.UTF_8);

                // The content of the attachment is written by the author of the attachment, not by the author of
                // the document, so the content is evaluated with the rights of the attachment's author. The effective
                // metadata author of the document must also be allowed to write scripts, since that author is the one
                // who put the attachment on this document when it is copied, renamed or restored.
                // FIXME: This should be changed when XWIKI-25193 is properly implemented.
                DocumentReference attachmentAuthor = attachment.getAuthorReference();
                DocumentReference documentAuthor = getEffectiveMetadataAuthor(doc);
                String evaluatedContent;
                if (isVelocityAllowed(attachmentAuthor, doc) && isVelocityAllowed(documentAuthor, doc)) {
                    evaluatedContent = evaluateVelocity(velocityCode, attachment.getReference(), attachmentAuthor,
                        doc.getDocumentReference(), context);
                } else {
                    this.logger.warn("The Velocity code of [{}] is not evaluated because either its author [{}] or "
                        + "the author [{}] of the document doesn't have script right on the document.",
                        attachment.getReference(), attachmentAuthor, documentAuthor);
                    evaluatedContent = velocityCode;
                }

                // Prepare the response.
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());

                // Write the content to the response's output stream.
                data = evaluatedContent.getBytes(StandardCharsets.UTF_8);
                setupHeaders(response, mimetype, attachment.getDate(), data.length);
                response.getOutputStream().write(data);
            } else {
                // Otherwise, return the raw content.
                setupHeaders(response, mimetype, attachment.getDate(), attachment.getContentLongSize(context));
                if (this.attachmentSecurityManager.isCrossOriginAllowed(attachment)) {
                    this.crossOriginFontManager.allowCrossOriginAccess(JakartaServletBridge.toJakarta(response));
                }
                boolean shouldBeDownloaded = attachmentSecurityManager.shouldBeDownloaded(attachment);

                response.setHeader("Content-Disposition",
                    attachmentSecurityManager.getContentDispositionHeader(attachment.getFilename(),
                        shouldBeDownloaded));
                try (InputStream input = attachment.getContentInputStream(context)) {
                    IOUtils.copy(input, response.getOutputStream());
                }
            }

            return true;
        } else {
            this.logger.debug("Attachment not found");
        }

        return false;
    }

    /**
     * Checks if a mimetype indicates a javascript file.
     *
     * @param mimetype The mime type to check.
     * @return {@code true} if the mime type represents a javascript file.
     */
    public boolean isJavascriptMimeType(String mimetype)
    {
        boolean result =
            "text/javascript".equalsIgnoreCase(mimetype) || "application/x-javascript".equalsIgnoreCase(mimetype)
                || "application/javascript".equalsIgnoreCase(mimetype);
        result |= "application/ecmascript".equalsIgnoreCase(mimetype) || "text/ecmascript".equalsIgnoreCase(mimetype);
        return result;
    }

    /**
     * Checks if a mimetype indicates a CSS file.
     *
     * @param mimetype The mime type to check.
     * @return {@code true} if the mime type represents a css file.
     */
    public boolean isCssMimeType(String mimetype)
    {
        return "text/css".equalsIgnoreCase(mimetype);
    }

    /**
     * Checks if a file is a LESS file that should be parsed by velocity.
     *
     * @param filename name of the file to check.
     * @return {@code true} if the filename represents a LESS.vm file.
     */
    private boolean isLessCssFile(String filename)
    {
        return filename.toLowerCase().endsWith(".less.vm");
    }

    /**
     * Sets several headers to properly identify the response.
     *
     * @param response The servlet response object, where the headers should be set.
     * @param mimetype The mimetype of the file. Used in the "Content-Type" header.
     * @param lastChanged The date of the last change of the file. Used in the "Last-Modified" header.
     * @param length The length of the content (in bytes). Used in the "Content-Length" header.
     * @deprecated use {@link #setupHeaders(XWikiResponse, String, Date, long)} instead
     */
    @Deprecated(since = "11.10RC1")
    protected void setupHeaders(XWikiResponse response, String mimetype, Date lastChanged, int length)
    {
        setupHeaders(response, mimetype, lastChanged, (long) length);
    }

    /**
     * Sets several headers to properly identify the response.
     *
     * @param response The servlet response object, where the headers should be set.
     * @param mimetype The mimetype of the file. Used in the "Content-Type" header.
     * @param lastChanged The date of the last change of the file. Used in the "Last-Modified" header.
     * @param length The length of the content (in bytes). Used in the "Content-Length" header.
     * @since 11.10
     * @since 11.3.6
     * @since 10.11.10
     * @deprecated this API manipulates {@link XWikiResponse} which is deprecated.
     */
    @Deprecated(since = "17.0.0RC1")
    protected void setupHeaders(XWikiResponse response, String mimetype, Date lastChanged, long length)
    {
        if (!StringUtils.isBlank(mimetype)) {
            response.setContentType(mimetype);
        } else {
            response.setContentType("application/octet-stream");
        }
        response.setDateHeader("Last-Modified", lastChanged.getTime());
        // Cache for one month (30 days)
        response.setHeader("Cache-Control", "public");
        // Make sure browsers honor the declared content type. Skin scripts and style sheets are served with a
        // JavaScript or CSS content type (see the mime mappings declared in web.xml), which browsers require for them
        // when this header is sent.
        response.setHeader(XWikiAttachmentSecurityManager.CONTENT_TYPE_OPTIONS_HEADER,
            XWikiAttachmentSecurityManager.CONTENT_TYPE_OPTIONS_NOSNIFF);
        response.setDateHeader("Expires", (new Date()).getTime() + 30 * 24 * 3600 * 1000L);
        setContentLength(response, length);
    }
}
