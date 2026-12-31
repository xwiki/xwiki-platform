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

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Inject;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.diff.DiffManager;
import org.xwiki.diff.display.internal.CharSplitter;
import org.xwiki.diff.display.internal.DefaultInlineDiffDisplayer;
import org.xwiki.diff.display.internal.DefaultUnifiedDiffDisplayer;
import org.xwiki.diff.display.internal.LineSplitter;
import org.xwiki.diff.internal.DefaultDiffManager;
import org.xwiki.diff.script.DiffDisplayerScriptService;
import org.xwiki.diff.script.DiffScriptService;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.store.merge.MergeConflict;
import org.xwiki.store.merge.MergeDocumentResult.DocumentPart;
import org.xwiki.store.merge.MergeLocation;
import org.xwiki.template.internal.macro.TemplateMacro;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.test.page.accessibility.WCAG;
import org.xwiki.velocity.VelocityManager;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.xwiki.rendering.syntax.Syntax.XWIKI_2_1;

/**
 * Page test for the {@code diff_macros.vm} template.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@ComponentList({
    CharSplitter.class,
    DefaultDiffManager.class,
    DefaultInlineDiffDisplayer.class,
    DefaultUnifiedDiffDisplayer.class,
    DiffDisplayerScriptService.class,
    DiffScriptService.class,
    LineSplitter.class,
    TemplateMacro.class
})
@WCAG
class DiffMacrosPageTest extends PageTest
{
    @Inject
    private VelocityManager velocityManager;

    @ParameterizedTest
    @ValueSource(strings = {
        // Computes the diff between two texts.
        "#unifiedDiff($request.previous $request.next $NULL)",
        // Displays a diff that is already computed.
        "#displayUnifiedDiff($services.diff.display.unified($request.previous, $request.next))"
    })
    void lineNumbersAfterAddedAndDeletedLines(String macroCall) throws Exception
    {
        this.request.put("previous", "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n11\n12\n13\n14\n15\n16");
        // Two lines added after "2" and "13" deleted, too far from each other to be in the same block.
        this.request.put("next", "1\n2\nA\nB\n3\n4\n5\n6\n7\n8\n9\n10\n11\n12\n14\n15\n16");

        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Test", "Page"), this.context);
        document.setSyntax(XWIKI_2_1);
        document.setContent("""
            {{template name="diff_macros.vm" output="false"/}}

            {{velocity}}
            {{html clean="false"}}
            %s
            {{/html}}
            {{/velocity}}""".formatted(macroCall));

        Document result = renderHTMLPage(document);

        List<String> rows = result.select(".diff-container tr").stream()
            .map(row -> row.select("td").eachText().stream()
                // The unmodified lines start with a non-breaking space.
                .map(text -> text.replace('\u00a0', ' ').trim()).collect(Collectors.joining("|")))
            .toList();
        assertEquals(List.of(
            "...|...|@@ -1,5 +1,7 @@",
            "1|1|1",
            "2|2|2",
            "3|+A",
            "4|+B",
            "3|5|3",
            "4|6|4",
            "5|7|5",
            "...|...|@@ -10,7 +12,6 @@",
            "10|12|10",
            "11|13|11",
            "12|14|12",
            "13|-13",
            "14|15|14",
            "15|16|15",
            "16|17|16"), rows);
    }

    private Document renderMacro(String macroCall) throws Exception
    {
        XWikiDocument document = this.xwiki.getDocument(new DocumentReference("xwiki", "Test", "Page"), this.context);
        document.setSyntax(XWIKI_2_1);
        document.setContent("""
            {{template name="diff_macros.vm" output="false"/}}

            {{velocity}}
            {{html clean="false"}}
            %s
            {{/html}}
            {{/velocity}}""".formatted(macroCall));
        return renderHTMLPage(document);
    }

    @Test
    void versionConflicts() throws Exception
    {
        EntityReference object = new EntityReference("Test.<b>Class[0]", EntityType.OBJECT);
        MergeConflict<?> title = new MergeConflict<>(new MergeLocation(DocumentPart.TITLE), MergeConflict.Type.VALUE);
        MergeConflict<?> removed =
            new MergeConflict<>(new MergeLocation(DocumentPart.XOBJECTS, object), MergeConflict.Type.ENTITY);
        MergeConflict<?> property = new MergeConflict<>(new MergeLocation(DocumentPart.XOBJECTS,
            new EntityReference("name", EntityType.OBJECT_PROPERTY, object)), MergeConflict.Type.VALUE);
        this.velocityManager.getVelocityContext().put("testConflicts", List.of(title, removed, property));

        Document result = renderMacro("#displayVersionConflicts($testConflicts)");

        assertEquals(List.of("core.editors.save.previewDiff.conflict.title", "Test.<b>Class[0]",
            "Test.<b>Class[0]: name"), result.select(".diff-version-conflict label").eachText());
        assertEquals(List.of(title.getId(), removed.getId(), property.getId()),
            result.select("input[name=conflict_id]").eachAttr("value"));
        assertEquals(List.of("current", "previous", "next"),
            result.select("#conflict_decision_select_" + title.getId() + " option").eachAttr("value"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void lineConflictInObjectProperty(boolean sensitive) throws Exception
    {
        String previous = "one\nsecret next\nthree";
        String next = "one\nsecret current\nthree";
        DiffManager diffManager = this.componentManager.getInstance(DiffManager.class);
        MergeConflict<String> conflict = new MergeConflict<>(
            new MergeLocation(DocumentPart.XOBJECTS, new EntityReference("area", EntityType.OBJECT_PROPERTY)),
            MergeConflict.Type.LINES, diffManager.merge(List.of("one", "two", "three"), previous.lines().toList(),
                next.lines().toList(), null).getConflicts().get(0));
        this.velocityManager.getVelocityContext().put("testDiff", Map.of("className", "Test.Class", "number", 0,
            "propName", "area", "prevValue", previous, "newValue", next, "sensitive", sensitive));
        this.velocityManager.getVelocityContext().put("testConflicts",
            Map.of("Test.Class[0].area", List.of(conflict.getDetail().get())));

        Document result = renderMacro("<dl>#displayXPropertyDiff($testDiff 'Area' $NULL $testConflicts)</dl>");

        assertEquals(List.of(conflict.getId()), result.select("input[name=conflict_id]").eachAttr("value"));
        // The user can choose a version of a sensitive value, but without seeing it.
        assertEquals(!sensitive, result.text().contains("secret"));
        assertEquals(sensitive ? 3 : 4, result.select("select.diff-choices option").size());
    }
}
