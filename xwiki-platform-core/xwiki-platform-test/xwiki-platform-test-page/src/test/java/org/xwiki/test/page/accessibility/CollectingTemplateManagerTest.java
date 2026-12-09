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
package org.xwiki.test.page.accessibility;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.apache.commons.lang3.function.FailableSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.skin.Skin;
import org.xwiki.skin.SkinManager;
import org.xwiki.template.Template;
import org.xwiki.template.TemplateManager;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that every way of rendering or executing a template through {@link CollectingTemplateManager} hands its
 * output to the WCAG validation.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
class CollectingTemplateManagerTest extends PageTest
{
    private static final String TEMPLATE = "wcag/inner.vm";

    private final List<String> collected = new ArrayList<>();

    private CollectingTemplateManager templateManager;

    /**
     * Records the label of every output handed to the validation, since the validation deduplicates them.
     */
    private final WCAGExtension collector = new WCAGExtension()
    {
        @Override
        public <T, E extends Exception> T collect(String label, FailableSupplier<T, E> rendering,
            Function<T, String> toHTML) throws E
        {
            return super.collect(label, rendering, result -> {
                String html = toHTML.apply(result);
                if (html != null) {
                    CollectingTemplateManagerTest.this.collected.add(label);
                }
                return html;
            });
        }
    };

    @BeforeEach
    void setUp() throws Exception
    {
        this.templateManager = assertInstanceOf(CollectingTemplateManager.class,
            this.componentManager.getInstance(TemplateManager.class));
        this.collector.setEnabled(true);
        this.templateManager.setCollector(this.collector);
        setOutputSyntax(Syntax.HTML_5_0);
    }

    @Test
    void collectRenderingsByName() throws Exception
    {
        this.templateManager.render(TEMPLATE);
        this.templateManager.render(TEMPLATE, false);
        this.templateManager.renderNoException(TEMPLATE);
        this.templateManager.renderNoException(TEMPLATE, false);
        this.templateManager.render(TEMPLATE, new StringWriter());
        this.templateManager.render(TEMPLATE, false, new StringWriter());
        this.templateManager.renderNoException(TEMPLATE, new StringWriter());
        this.templateManager.renderNoException(TEMPLATE, false, new StringWriter());
        this.templateManager.execute(TEMPLATE);
        this.templateManager.execute(TEMPLATE, false);
        this.templateManager.executeNoException(TEMPLATE);
        this.templateManager.executeNoException(TEMPLATE, false);

        assertEquals(Collections.nCopies(12, label(TEMPLATE)), this.collected);
    }

    @Test
    void collectRenderingsOfTemplate() throws Exception
    {
        Template template = this.templateManager.getTemplate(TEMPLATE);

        this.templateManager.render(template, new StringWriter());
        this.templateManager.render(template, false, new StringWriter());
        this.templateManager.renderNoException(template, new StringWriter());
        this.templateManager.renderNoException(template, false, new StringWriter());
        this.templateManager.execute(template);
        this.templateManager.execute(template, false);
        this.templateManager.executeNoException(template);
        this.templateManager.executeNoException(template, false);

        assertEquals(Collections.nCopies(8, label(template.getId())), this.collected);
    }

    @Test
    void doNotCollectWithoutRenderer() throws Exception
    {
        // No block renderer is registered for this syntax: the executed template cannot be turned into HTML.
        setOutputSyntax(Syntax.DOCBOOK_4_4);

        this.templateManager.execute(TEMPLATE);

        assertEquals(List.of(), this.collected);
    }

    @Test
    void collectRenderingsFromSkin() throws Exception
    {
        Skin skin = this.componentManager.<SkinManager>getInstance(SkinManager.class).getCurrentSkin(true);

        this.templateManager.renderFromSkin(TEMPLATE, skin);
        this.templateManager.renderFromSkin(TEMPLATE, skin, false);
        this.templateManager.renderFromSkin(TEMPLATE, skin, new StringWriter());
        this.templateManager.renderFromSkin(TEMPLATE, skin, false, new StringWriter());

        assertEquals(Collections.nCopies(4, label(TEMPLATE)), this.collected);
    }

    @Test
    void doNotCollectInsideAnotherRendering() throws Exception
    {
        this.collector.collect("page", () -> this.templateManager.render(TEMPLATE), Function.identity());

        assertEquals(List.of("page"), this.collected);
    }

    @Test
    void collectAgainAfterAFailedRendering() throws Exception
    {
        assertThrows(Exception.class, () -> this.collector.collect("page", () -> {
            throw new Exception("failed rendering");
        }, Function.identity()));

        this.templateManager.render(TEMPLATE);

        assertEquals(List.of(label(TEMPLATE)), this.collected);
    }

    @Test
    void doNothingWhenDisabled() throws Exception
    {
        this.collector.setEnabled(false);

        StringWriter writer = new StringWriter();
        this.templateManager.render(TEMPLATE, writer);
        this.templateManager.execute(TEMPLATE);

        assertTrue(writer.toString().contains("<button"), writer.toString());
        assertEquals(List.of(), this.collected);
    }

    private static String label(String templateName)
    {
        return "template:" + templateName;
    }
}
