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
package org.xwiki.attachment;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.container.Container;
import org.xwiki.icon.IconManagerScriptServiceComponentList;
import org.xwiki.model.internal.reference.converter.EntityReferenceConverter;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.script.ModelScriptService;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wikimacro.internal.WikiMacroFactoryComponentClass;
import org.xwiki.store.TemporaryAttachmentSessionsManager;
import org.xwiki.store.script.TemporaryAttachmentsScriptService;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.IconSetup;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.TestNoScriptMacro;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.model.reference.DocumentReferenceConverter;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.classes.BaseClass;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.xwiki.test.page.WikiMacroSetup.loadWikiMacro;

/**
 * Test of {@code XWiki.AttachmentSelector}.
 *
 * @version $Id$
 * @since 14.5
 * @since 14.4.2
 * @since 13.10.7
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@IconManagerScriptServiceComponentList
@WikiMacroFactoryComponentClass
@ComponentList({
    ModelScriptService.class,
    TestNoScriptMacro.class,
    TemporaryAttachmentsScriptService.class,
    DocumentReferenceConverter.class,
    EntityReferenceConverter.class,
    ModelScriptService.class,
})
@WCAG
class AttachmentSelectorPageTest extends PageTest
{
    private static final DocumentReference ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE =
        new DocumentReference("xwiki", "XWiki", "AttachmentSelector");

    private static final String PAYLOAD = "]] {{noscript/}}";

    private static final String ENCODED_PAYLOAD = "%5D%5D%20%7B%7Bnoscript%2F%7D%7D";

    /**
     * Mocked because we don't want to deal with actual sessions for this test.
     */
    @MockComponent
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    /**
     * Required by {@link TemporaryAttachmentsScriptService}.
     */
    @MockComponent
    private Container container;

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachments(any(DocumentReference.class)))
            .thenReturn(List.of());

        // Initializes then environment for the icon extension.
        IconSetup.setUp(this, "/icons.properties");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{{noscript}}println(\"Hello from noscript!\"){{/noscript}}.png",
        "]] {{noscript}}println(\"Hello from noscript!\"){{/noscript}}.png"
    })
    void renderDisplayImageFalse(String fileName) throws Exception
    {
        commonFixup(fileName);

        this.request.put("docname", "xwiki:Space.Test");
        this.request.put("classname", "xwiki:Space.Test");
        this.request.put("property", "avatar");
        this.request.put("object", "0");
        this.request.put("filter", "png");
        this.request.put("displayImage", "false");
        this.request.put("xpage", "plain");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        assertNotNull(document);
        Element galleryAttachmentTitle = document.select(".current .gallery_attachmenttitle").get(0);
        assertEquals(fileName, galleryAttachmentTitle.attr("title"));
        assertEquals(fileName, galleryAttachmentTitle.text());
        assertEquals(fileName, document.select(".gallery_attachmentframe .filename").text());
        assertEquals(String.format("attach:xwiki:Space.Test@%s", fileName),
            document.select(".gallery_attachmentframe a").attr("href"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{{noscript}}println(\"Hello from noscript!\"){{/noscript}}.png",
        "]] {{noscript}}println(\"Hello from noscript!\"){{/noscript}}.png"
    })
    void renderDisplayImageTrue(String fileName) throws Exception
    {
        commonFixup(fileName);

        this.request.put("docname", "xwiki:Space.Test");
        this.request.put("classname", "xwiki:Space.Test");
        this.request.put("property", "avatar");
        this.request.put("object", "0");
        this.request.put("filter", "png");
        this.request.put("displayImage", "true");
        this.request.put("xpage", "plain");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);
        assertNotNull(document);
        Element galleryAttachmentTitle = document.select(".current .gallery_attachmenttitle").get(0);
        assertEquals(fileName, galleryAttachmentTitle.attr("title"));
        assertEquals(fileName, galleryAttachmentTitle.text());
        assertEquals(String.format("attach:xwiki:Space.Test@%s", fileName),
            document.select(".gallery_attachmentframe a").attr("href"));

        Elements img = document.select(".gallery_attachmentframe img");
        assertEquals(String.format("xwiki:Space.Test@%s", fileName), img.attr("src"));
        assertEquals(String.format("xwiki:Space.Test@%s", fileName), img.attr("alt"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    void attachmentSelectorMacroWidth(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "width=\"%s\" "
            + "displayImage=\"true\"/}}", widthValue));

        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("width"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    void attachmentSelectorMacroHeight(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "height=\"%s\" "
            + "displayImage=\"true\"/}}", widthValue));
        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("height"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    void attachmentSelectorMacroAlternateText(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "alternateText=\"%s\" "
            + "displayImage=\"true\"/}}", widthValue));
        xwikiDocument.setSyntax(Syntax.XWIKI_2_1);
        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("alt"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    // FIXME: the image link of the attachment has no accessible name when the macro has no alternateText
    // parameter: the image has an empty alt text.
    @WCAG(enabled = false)
    void attachmentSelectorMacroWidthWithLink(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "width=\"%s\" "
            + "link=\"true\" "
            + "displayImage=\"true\"/}}", widthValue));

        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("width"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    // FIXME: the image link of the attachment has no accessible name when the macro has no alternateText
    // parameter: the image has an empty alt text.
    @WCAG(enabled = false)
    void attachmentSelectorMacroHeightWithLink(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "height=\"%s\" "
            + "link=\"true\" "
            + "displayImage=\"true\"/}}", widthValue));
        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("height"));
    }

    @ParameterizedTest
    @MethodSource("attachmentSelectorMacroSource")
    void attachmentSelectorMacroAlternateTextWithLink(String widthValue, String expectedWidth) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent(String.format("{{attachmentSelector "
            + "classname=\"Space.Test\" "
            + "property=\"avatar\" "
            + "savemode=\"direct\" "
            + "alternateText=\"%s\" "
            + "link=\"true\" "
            + "displayImage=\"true\"/}}", widthValue));
        xwikiDocument.setSyntax(Syntax.XWIKI_2_1);
        Document document = renderHTMLPage(xwikiDocument);
        assertEquals(expectedWidth, document.select(".displayed img").attr("alt"));
    }

    @Test
    void withTemporaryAttachment() throws Exception
    {
        String fileName = "test.png";

        XWikiDocument xWikiDocument = commonFixup(fileName);

        XWikiAttachment xWikiAttachment = mock(XWikiAttachment.class);
        when(xWikiAttachment.getFilename()).thenReturn(fileName);
        AttachmentReference attachmentReference =
            new AttachmentReference(fileName, xWikiDocument.getDocumentReference());
        when(xWikiAttachment.getReference()).thenReturn(attachmentReference);
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachments(xWikiDocument.getDocumentReference()))
            .thenReturn(List.of(xWikiAttachment));
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachment(attachmentReference))
            .thenReturn(Optional.of(xWikiAttachment));

        this.request.put("docname", "xwiki:Space.Test");
        this.request.put("classname", "xwiki:Space.Test");
        this.request.put("property", "avatar");
        this.request.put("object", "0");
        this.request.put("filter", "png");
        this.request.put("displayImage", "true");
        this.request.put("xpage", "plain");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);
        Element element = document.selectFirst(".gallery_attachmentbox.current");
        assertTrue(element.classNames().contains("temporary_attachment"),
            String.format("temporary_attachment class not found in %s", element.classNames()));
        assertNotNull(element.selectFirst(".fake-attach"), "An icon with class fake-attach is expected to "
            + "be found");
    }

    @Test
    void cancelButton() throws Exception
    {
        commonFixup("test.png");

        this.request.put("docname", "xwiki:Space.]] {{noscript/}}");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);
        Element cancelButton = document.getElementById("attachment-picker-close");
        assertEquals("button", cancelButton.tagName());
        assertEquals("button", cancelButton.attr("type"));
        assertEquals("modal", cancelButton.attr("data-dismiss"));
    }

    @Test
    void modalMarkup() throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent("""
            {{attachmentSelector classname="Space.Test" property="avatar" savemode="direct"/}}
            """);

        Document document = renderHTMLPage(xwikiDocument);
        Element modal = document.selectFirst(".attachment-selector-modal");
        assertNotNull(modal);
        assertEquals("dialog", modal.attr("role"));
        Element title = document.getElementById(modal.attr("aria-labelledby"));
        assertNotNull(title);
        assertTrue(title.hasClass("modal-title"));
        assertEquals("attachment.attachmentSelector.gallery.close", modal.selectFirst("button.close").attr("aria-label"));
        assertEquals("#" + modal.id(), document.selectFirst(".attachment-picker-start").attr("data-target"));
    }

    @Test
    void cssClassEscapingWithDisplayImageTrue() throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent("""
            {{attachmentSelector \
                classname="Space.Test" \
                property="avatar" \
                savemode="direct" \
                displayImage="true" \
                cssClass="test ]] {{noscript/}}"/}}
            """);

        Document document = renderHTMLPage(xwikiDocument);
        var div = document.select(".attachment-picker > .displayed.x-attachment");

        assertEquals("displayed x-attachment test ]] {{noscript/}}", div.attr("class"));
    }

    @Test
    void cssClassEscapingWithDisplayImageFalse() throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        XWikiDocument xwikiDocument = commonFixup("test.png");

        xwikiDocument.setContent("""
            {{attachmentSelector
                classname="Space.Test"
                property="avatar"
                savemode="direct"
                displayImage="false"
                cssClass="test ]] {{noscript/}}"
                link="true"
            /}}
            """);

        Document document = renderHTMLPage(xwikiDocument);
        var div = document.select(".attachment-picker > p > .displayed.x-attachment");

        assertEquals("displayed x-attachment test ]] {{noscript/}}", div.attr("class"));
    }

    @ParameterizedTest
    @CsvSource({
        "false, __blank",
        "true, lightbox"
    })
    // FIXME: the image link of the attachment has no accessible name when the macro has no alternateText
    // parameter: the image has an empty alt text.
    @WCAG(enabled = false)
    void attachmentSelectorMacroLink(String displayImage, String expectedRel) throws Exception
    {
        loadWikiMacro(this, this.componentManager, ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        String fileName = PAYLOAD + ".png";
        XWikiDocument xwikiDocument = commonFixup(fileName);

        xwikiDocument.setContent(String.format("""
            {{attachmentSelector
                classname="Space.Test"
                property="avatar"
                savemode="direct"
                displayImage="%s"
                link="true"
            /}}
            """, displayImage));

        Document document = renderHTMLPage(xwikiDocument);
        Elements links = document.select(".attachment-picker .displayed.x-attachment a");

        assertEquals(1, links.size());
        assertEquals(String.format("attach:Space.Test@%s", fileName), links.attr("href"));
        assertEquals(expectedRel, links.attr("rel"));
    }

    @ParameterizedTest
    @MethodSource("emptyValueSelectUrlSource")
    void emptyValueSelectUrlEscaping(String parameterName, String expectedHref) throws Exception
    {
        commonFixup("test.png");

        this.request.put("docname", "xwiki:Space.Test");
        this.request.put("object", "0");
        this.request.put("xpage", "plain");
        // The payload goes through one of the two request parameters that make up the "select" URL of the empty value
        // box.
        this.request.put("classname", "classname".equals(parameterName) ? PAYLOAD : "xwiki:Space.Test");
        this.request.put("property", "property".equals(parameterName) ? PAYLOAD : "avatar");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        Element select = document.selectFirst(".gallery_emptyChoice .gallery_actions a.select");
        assertNotNull(select, "The select action of the empty value box is expected to be found");
        // The payload stays URL-encoded in the query string instead of closing the wiki link.
        assertEquals(expectedHref, select.attr("href"));
    }

    @Test
    void attachmentBoxActionUrlEncoding() throws Exception
    {
        // The delete action is only displayed to a user who can edit the document holding the attachment.
        when(this.oldcore.getMockRightService()
            .hasAccessLevel(any(String.class), any(String.class), any(String.class), any(XWikiContext.class)))
            .thenReturn(true);
        // The attachment name is the value reaching the action URLs of the attachment box.
        commonFixup(PAYLOAD + ".png");

        this.request.put("docname", "xwiki:Space.Test");
        this.request.put("classname", "xwiki:Space.Test");
        this.request.put("property", "avatar");
        this.request.put("object", "0");
        this.request.put("xpage", "plain");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        Element box = document.selectFirst(".gallery_attachmentbox.current");
        assertNotNull(box, "The attachment box of the current value is expected to be found");
        // The attachment name stays URL-encoded, in the query string of the select action...
        assertEquals(String.format("path:/xwiki/bin/edit/Space/Test?xwiki%%3ASpace.Test_0_avatar=%s.png&form_token=",
            ENCODED_PAYLOAD), box.selectFirst(".gallery_actions a.select").attr("href"));
        // ... and in the path of the delete action.
        assertEquals(String.format("path:/xwiki/bin/delattachment/Space/Test/%s.png"
                + "?xredirect=%%2Fxwiki%%2Fbin%%2Fview%%2FXWiki%%2FAttachmentSelector&form_token=", ENCODED_PAYLOAD),
            box.selectFirst(".gallery_actions a.delete").attr("href"));
    }

    @Test
    void emptyValueSelectUrlDocumentNameEncoding() throws Exception
    {
        commonFixup("test.png");

        // The payload goes through the document name, which makes up the path of the "select" URL.
        this.request.put("docname", String.format("xwiki:Space.%s", PAYLOAD));
        this.request.put("classname", "xwiki:Space.Test");
        this.request.put("property", "avatar");
        this.request.put("object", "0");
        this.request.put("xpage", "plain");

        Document document = renderHTMLPage(ATTACHMENT_SELECTOR_DOCUMENT_REFERENCE);

        Element select = document.selectFirst(".gallery_emptyChoice .gallery_actions a.select");
        assertNotNull(select, "The select action of the empty value box is expected to be found");
        assertEquals(String.format("path:/xwiki/bin/edit/Space/%s?xwiki%%3ASpace.Test_0_avatar=&form_token=",
            ENCODED_PAYLOAD), select.attr("href"));
    }

    private XWikiDocument commonFixup(String fileName) throws XWikiException, IOException
    {
        // Initialize a document containing an XClass definition and an XObject of this XClass.
        // The interesting property is the avatar string field, which references the name of an attachment contained in
        // the document itself too.
        DocumentReference documentReference = new DocumentReference("xwiki", "Space", "Test");
        XWikiDocument xwikiDocument = this.xwiki.getDocument(documentReference, this.context);
        BaseClass xClass = xwikiDocument.getXClass();
        xClass.addTextField("avatar", "Avatar", 10);
        BaseObject baseObject = xwikiDocument.newXObject(xwikiDocument.getDocumentReference(), this.context);
        baseObject.setStringValue("avatar", fileName);
        // Simulates the file rename action.
        xwikiDocument.setAttachment("tmp.png", IOUtils.toInputStream("", Charset.defaultCharset()), this.context);
        xwikiDocument.getAttachment("tmp.png").setFilename(fileName);
        xwikiDocument.setSyntax(Syntax.XWIKI_2_1);

        this.xwiki.saveDocument(xwikiDocument, this.context);

        this.context.setDoc(xwikiDocument);

        return xwikiDocument;
    }

    public static Stream<Arguments> emptyValueSelectUrlSource()
    {
        return Stream.of(
            arguments("property",
                String.format("path:/xwiki/bin/edit/Space/Test?xwiki%%3ASpace.Test_0_%s=&form_token=",
                    ENCODED_PAYLOAD)),
            arguments("classname",
                String.format("path:/xwiki/bin/edit/Space/Test?%s_0_avatar=&form_token=", ENCODED_PAYLOAD))
        );
    }

    public static Stream<Arguments> attachmentSelectorMacroSource()
    {
        return Stream.of(
            arguments("{{noscript /~}~}", "{{noscript /}}"),
            arguments("]] {{noscript /~}~}", "]] {{noscript /}}"),
            arguments("]] {{noscript /~}~} [[", "]] {{noscript /}} [[")
        );
    }
}
