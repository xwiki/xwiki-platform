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
package org.xwiki.dashboard;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.properties.ConverterManager;
import org.xwiki.properties.internal.converter.ArrayListConverter;
import org.xwiki.properties.internal.converter.ListConverter;
import org.xwiki.rendering.RenderingScriptServiceComponentList;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.MacroBlock;
import org.xwiki.rendering.block.match.ClassBlockMatcher;
import org.xwiki.rendering.internal.configuration.DefaultRenderingConfigurationComponentList;
import org.xwiki.rendering.parser.Parser;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.tag.script.TagScriptService;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.velocity.VelocityManager;

import com.xpn.xwiki.api.Document;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.model.reference.SpaceReferenceConverter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Test of {@code Dashboard.SpaceDashboardTemplate}.
 *
 * @version $Id$
 */
@ComponentList({
    ListConverter.class,
    ArrayListConverter.class,
    SpaceReferenceConverter.class,
    TagScriptService.class
})
@RenderingScriptServiceComponentList
@DefaultRenderingConfigurationComponentList
@XWikiSyntax21ComponentList
class SpaceDashboardTemplatePageTest extends PageTest
{
    private static final String VELOCITY_START = "{{velocity}}";

    private static final String VELOCITY_END = "{{/velocity}}";

    private String tagCloudGadgetCode;

    @BeforeEach
    void setUp() throws Exception
    {
        XWikiDocument template = loadPage(new DocumentReference("xwiki", "Dashboard", "SpaceDashboardTemplate"));
        String content = template.getXObjects(new LocalDocumentReference("XWiki", "GadgetClass")).stream()
            .map(gadget -> gadget.getStringValue("content")).filter(code -> code.contains("{{tagcloud"))
            .findFirst().orElseThrow();
        this.tagCloudGadgetCode =
            content.substring(content.indexOf(VELOCITY_START) + VELOCITY_START.length(), content.indexOf(VELOCITY_END));
    }

    @Test
    void tagCloudGadgetWithLocationNeedingQuotes() throws Exception
    {
        SpaceReference location = new SpaceReference("xwiki", "O'Brien, \"Space\" \\o/");

        MacroBlock tagCloud = getTagCloudMacro(new DocumentReference("WebHome", location));

        List<SpaceReference> locations = this.componentManager.<ConverterManager>getInstance(ConverterManager.class)
            .convert(new DefaultParameterizedType(null, List.class, SpaceReference.class),
                tagCloud.getParameter("locations"));
        assertEquals(List.of(location), locations);
    }

    @Test
    void tagCloudGadgetOnMainLocation() throws Exception
    {
        MacroBlock tagCloud = getTagCloudMacro(new DocumentReference("xwiki", "Main", "WebHome"));

        assertEquals("", tagCloud.getParameter("locations"));
    }

    private MacroBlock getTagCloudMacro(DocumentReference dashboardReference) throws Exception
    {
        XWikiDocument dashboard = this.xwiki.getDocument(dashboardReference, this.context);
        this.context.setDoc(dashboard);
        VelocityManager velocityManager = this.componentManager.getInstance(VelocityManager.class);
        velocityManager.getVelocityContext().put("doc", new Document(dashboard, this.context));
        StringWriter output = new StringWriter();
        velocityManager.evaluate(output, "tagCloudGadget", new StringReader(this.tagCloudGadgetCode));

        List<MacroBlock> macros = this.componentManager.<Parser>getInstance(Parser.class, Syntax.XWIKI_2_1.toIdString())
            .parse(new StringReader(output.toString())).getBlocks(new ClassBlockMatcher(MacroBlock.class),
                Block.Axes.DESCENDANT);
        assertFalse(macros.isEmpty());
        return macros.get(0);
    }
}
