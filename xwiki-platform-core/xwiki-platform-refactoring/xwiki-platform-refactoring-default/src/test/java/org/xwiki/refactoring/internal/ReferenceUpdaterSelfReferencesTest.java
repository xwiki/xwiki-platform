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
package org.xwiki.refactoring.internal;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.xwiki.job.JobContext;
import org.xwiki.model.internal.reference.DefaultReferenceAttachmentReferenceResolver;
import org.xwiki.model.internal.reference.DefaultStringAttachmentReferenceResolver;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.internal.parser.LinkParser;
import org.xwiki.rendering.internal.resolver.AttachmentResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.internal.resolver.DefaultResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.internal.resolver.DocumentResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.internal.resolver.RelativeAttachmentResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.internal.resolver.RelativeDocumentResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.internal.resolver.RelativeResourceReferenceEntityReferenceResolver;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wiki.WikiModel;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.model.reference.CurrentDocumentReferenceProvider;
import com.xpn.xwiki.internal.model.reference.CurrentPageReferenceProvider;
import com.xpn.xwiki.internal.model.reference.CurrentSpaceReferenceProvider;
import com.xpn.xwiki.internal.model.reference.CurrentWikiReferenceProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests that absolute self-references (images, attachments, and links) inside a terminal page moved without a redirect
 * are updated to the new location while relative self-references remain relative.
 *
 * @version $Id$
 */
@ComponentList({
    DefaultReferenceUpdater.class,
    DefaultReferenceRenamer.class,
    ResourceReferenceRenamer.class,
    DefaultMacroRefactoring.class,
    DefaultResourceReferenceEntityReferenceResolver.class,
    DocumentResourceReferenceEntityReferenceResolver.class,
    AttachmentResourceReferenceEntityReferenceResolver.class,
    RelativeResourceReferenceEntityReferenceResolver.class,
    RelativeDocumentResourceReferenceEntityReferenceResolver.class,
    RelativeAttachmentResourceReferenceEntityReferenceResolver.class,
    LinkParser.class,
    CurrentDocumentReferenceProvider.class,
    CurrentSpaceReferenceProvider.class,
    CurrentPageReferenceProvider.class,
    CurrentWikiReferenceProvider.class,
    DefaultReferenceAttachmentReferenceResolver.class,
    DefaultStringAttachmentReferenceResolver.class
})
@XWikiSyntax21ComponentList
@DefaultRenderingConfigurationComponentList
@WCAG
class ReferenceUpdaterSelfReferencesTest extends PageTest
{
    @MockComponent
    private JobContext jobContext;

    @MockComponent
    private WikiModel wikiModel;

    @Test
    void updateAbsoluteSelfReferencesOnMovedTerminalPageWithoutRedirect() throws Exception
    {
        DocumentReference oldReference = new DocumentReference("xwiki", "Sandbox", "P1");
        DocumentReference newReference = new DocumentReference("xwiki", List.of("Other", "P1"), "WebHome");

        // Simulate a rename without auto-redirect: only the new document exists, oldReference does not.
        XWikiDocument movedDocument = new XWikiDocument(newReference);
        movedDocument.setSyntax(Syntax.XWIKI_2_1);
        movedDocument.setContent(
            "[[image:Sandbox.P1@image.png]]\n"
                + "[[Attach>>attach:Sandbox.P1@file.txt]]\n"
                + "[[Link>>doc:Sandbox.P1]]\n"
                + "[[Untyped>>Sandbox.P1]]\n"
                + "[[image:image.png]]");
        this.xwiki.saveDocument(movedDocument, this.context);
        this.context.setDoc(new XWikiDocument(new DocumentReference("xwiki", "Main", "WebHome")));

        ReferenceUpdater updater = this.componentManager.getInstance(ReferenceUpdater.class);
        updater.update(newReference, oldReference, newReference);

        assertEquals(
            "[[image:Other.P1.WebHome@image.png]]\n"
                + "[[Attach>>attach:Other.P1.WebHome@file.txt]]\n"
                + "[[Link>>Other.P1.WebHome]]\n"
                + "[[Untyped>>Other.P1.WebHome]]\n"
                + "[[image:image.png]]",
            this.xwiki.getDocument(newReference, this.context).getContent());
    }

    @Test
    void updateAbsoluteSelfReferencesOnMovedTerminalPageToTerminalPageWithoutRedirect() throws Exception
    {
        DocumentReference oldReference = new DocumentReference("xwiki", "Sandbox", "P1");
        DocumentReference newReference = new DocumentReference("xwiki", "Other", "P2");

        XWikiDocument movedDocument = new XWikiDocument(newReference);
        movedDocument.setSyntax(Syntax.XWIKI_2_1);
        movedDocument.setContent(
            "[[image:Sandbox.P1@image.png]]\n"
                + "[[Attach>>attach:Sandbox.P1@file.txt]]\n"
                + "[[Link>>doc:Sandbox.P1]]\n"
                + "[[Untyped>>Sandbox.P1]]\n"
                + "[[image:image.png]]");
        this.xwiki.saveDocument(movedDocument, this.context);
        this.context.setDoc(new XWikiDocument(new DocumentReference("xwiki", "Main", "WebHome")));

        ReferenceUpdater updater = this.componentManager.getInstance(ReferenceUpdater.class);
        updater.update(newReference, oldReference, newReference);

        assertEquals(
            "[[image:Other.P2@image.png]]\n"
                + "[[Attach>>attach:Other.P2@file.txt]]\n"
                + "[[Link>>Other.P2]]\n"
                + "[[Untyped>>Other.P2]]\n"
                + "[[image:image.png]]",
            this.xwiki.getDocument(newReference, this.context).getContent());
    }
}
