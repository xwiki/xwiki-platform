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
package org.xwiki.rendering.internal.macro.toc;

import java.net.URI;
import java.util.List;

import jakarta.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.configuration.ExtendedRenderingConfiguration;
import org.xwiki.rendering.macro.Macro;
import org.xwiki.rendering.macro.descriptor.ParameterDescriptor;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.security.authorization.Right;
import org.xwiki.skinx.SkinExtension;
import org.xwiki.test.annotation.AllComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.web.XWikiURLFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Integration tests for {@link XWikiTocMacro}, rendering real documents stored in the wiki.
 *
 * @version $Id$
 */
@OldcoreTest
@AllComponents
class XWikiTocMacroTest
{
    private static final String WIKI = "xwiki";

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    @Named("ssrx")
    private SkinExtension ssrx;

    @MockComponent
    private ExtendedRenderingConfiguration extendedRenderingConfiguration;

    private XWikiContext xcontext;

    @BeforeEach
    void setUp()
    {
        this.xcontext = this.oldcore.getXWikiContext();

        // Generate simple view URLs for the links to documents.
        XWikiURLFactory urlFactory = mock();
        when(urlFactory.createURL(any(), any(), any(), any(), any(), any(), any())).then(invocation -> {
            String anchor = invocation.getArgument(4);
            return URI.create(String.format("http://localhost/xwiki/bin/%s/%s/%s%s", invocation.getArgument(2),
                invocation.getArgument(0), invocation.getArgument(1), anchor == null ? "" : "#" + anchor)).toURL();
        });
        when(urlFactory.getURL(any(), any())).then(invocation -> invocation.getArgument(0).toString());
        this.xcontext.setURLFactory(urlFactory);
    }

    /**
     * Verifies that a page holding a TOC macro whose reference is another page lists the headings of that other page,
     * each linking to the other page with the heading anchor.
     * <ol>
     * <li>Create another page with two nested headings, viewable by a simple user.</li>
     * <li>Create a new page.</li>
     * <li>Check that the {@code reference} parameter of the TOC macro is displayed with a page picker.</li>
     * <li>Insert a TOC macro referencing the other page, below a local heading, and save the page.</li>
     * <li>Render the page as the simple user.</li>
     * </ol>
     * The TOC lists the two headings of the other page (and not the local heading), each linking to the other page
     * with the heading anchor.
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/CKEditor/Generate%20TOC%20for%20another%20page">Manual
     *     test: Generate TOC for another page</a>
     */
    @Test
    void renderTocOfAnotherPage() throws Exception
    {
        DocumentReference otherReference = new DocumentReference(WIKI, "Other", "Page");
        DocumentReference pageReference = new DocumentReference(WIKI, "Space", "Page");

        XWikiDocument otherDocument = new XWikiDocument(otherReference);
        otherDocument.setSyntax(Syntax.XWIKI_2_1);
        otherDocument.setContent("= Heading one =\n\ncontent\n\n== Heading two ==\n\nmore content");
        this.oldcore.getSpyXWiki().saveDocument(otherDocument, this.xcontext);

        // Rendered for a simple user who can view both pages.
        DocumentReference userReference = new DocumentReference(WIKI, "XWiki", "SimpleUser");
        this.xcontext.setUserReference(userReference);
        for (DocumentReference reference : List.of(otherReference, pageReference)) {
            when(this.oldcore.getMockAuthorizationManager().hasAccess(Right.VIEW, userReference, reference))
                .thenReturn(true);
            when(this.oldcore.getMockContextualAuthorizationManager().hasAccess(Right.VIEW, reference))
                .thenReturn(true);
        }

        XWikiDocument document = new XWikiDocument(pageReference);
        document.setSyntax(Syntax.XWIKI_2_1);

        // The editor shows a page picker for the reference parameter because of its display type.
        ParameterDescriptor referenceParameter = this.oldcore.getMocker().<Macro<?>>getInstance(Macro.class, "toc")
            .getDescriptor().getParameterDescriptorMap().get("reference");
        assertEquals(DocumentReference.class, referenceParameter.getDisplayType());

        document.setContent("= Local heading =\n\n{{toc reference=\"Other.Page\"/}}");
        this.oldcore.getSpyXWiki().saveDocument(document, this.xcontext);

        XWikiDocument savedDocument = this.oldcore.getSpyXWiki().getDocument(document, this.xcontext);
        this.xcontext.setDoc(savedDocument);
        assertEquals("<h1 id=\"HLocalheading\" class=\"wikigeneratedid\"><span>Local heading</span></h1>"
            + "<ul class=\"wikitoc\"><li><span class=\"wikilink\">"
            + "<a href=\"http://localhost/xwiki/bin/view/Other/Page#HHeadingone\">Heading one</a></span>"
            + "<ul><li><span class=\"wikilink\">"
            + "<a href=\"http://localhost/xwiki/bin/view/Other/Page#HHeadingtwo\">Heading two</a></span>"
            + "</li></ul></li></ul>", savedDocument.getRenderedContent(Syntax.XHTML_1_0, this.xcontext));
    }
}
