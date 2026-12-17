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
import java.io.Writer;
import java.util.concurrent.Callable;
import java.util.function.Function;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.apache.commons.io.output.TeeWriter;
import org.apache.commons.lang3.function.FailableConsumer;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.rendering.renderer.BlockRenderer;
import org.xwiki.rendering.renderer.printer.DefaultWikiPrinter;
import org.xwiki.rendering.renderer.printer.WikiPrinter;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.transformation.RenderingContext;
import org.xwiki.skin.Skin;
import org.xwiki.template.Template;
import org.xwiki.template.TemplateManager;

import com.xpn.xwiki.internal.template.DefaultTemplateManager;

/**
 * The template manager of the page tests: renders templates like the default one, and hands the output of each
 * top-level rendering to the WCAG validation of the current test (see {@link WCAG}). Templates rendered while
 * another template or a page is rendering (e.g. included by it) are only validated as part of the outermost output.
 * Executed templates, which produce a block tree, are rendered in the output syntax of the test to be validated.
 * Nothing is copied nor rendered for the validation when it is not active.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
@Component(roles = TemplateManager.class)
@Singleton
public class CollectingTemplateManager extends DefaultTemplateManager
{
    @Inject
    private ComponentManager componentManager;

    @Inject
    private RenderingContext renderingContext;

    private WCAGExtension collector;

    /**
     * @param collector receives the output of each top-level template rendering, {@code null} to stop collecting
     */
    public void setCollector(WCAGExtension collector)
    {
        this.collector = collector;
    }

    private <T> T collect(String templateName, Callable<T> call, Function<T, String> toHTML) throws Exception
    {
        if (this.collector == null) {
            return call.call();
        }
        return this.collector.collect("template:" + templateName, call::call, toHTML);
    }

    private String collectString(String templateName, Callable<String> call) throws Exception
    {
        return collect(templateName, call, Function.identity());
    }

    private <T extends Block> T collectBlock(String templateName, Callable<T> call) throws Exception
    {
        return collect(templateName, call, this::render);
    }

    private void collectWriter(String templateName, Writer writer, FailableConsumer<Writer, Exception> call)
        throws Exception
    {
        if (this.collector == null || !this.collector.isEnabled()) {
            call.accept(writer);
            return;
        }
        StringWriter copy = new StringWriter();
        collect(templateName, () -> {
            call.accept(new TeeWriter(writer, copy));
            return copy;
        }, StringWriter::toString);
    }

    /**
     * Same as {@link #collectString}, for the methods declaring no exception.
     */
    private String collectStringNoException(String templateName, Callable<String> call)
    {
        return unchecked(() -> collectString(templateName, call));
    }

    private <T extends Block> T collectBlockNoException(String templateName, Callable<T> call)
    {
        return unchecked(() -> collectBlock(templateName, call));
    }

    private void collectWriterNoException(String templateName, Writer writer, FailableConsumer<Writer, Exception> call)
    {
        unchecked(() -> {
            collectWriter(templateName, writer, call);
            return null;
        });
    }

    private static <T> T unchecked(Callable<T> call)
    {
        try {
            return call.call();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            // Never happens: the wrapped methods declare no checked exception.
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return the block rendered in the output syntax of the test, or {@code null} when no renderer is
     *     registered for it
     */
    private String render(Block block)
    {
        Syntax syntax = this.renderingContext.getTargetSyntax();
        if (syntax == null) {
            syntax = Syntax.XHTML_1_0;
        }
        if (!this.componentManager.hasComponent(BlockRenderer.class, syntax.toIdString())) {
            return null;
        }
        try {
            BlockRenderer renderer = this.componentManager.getInstance(BlockRenderer.class, syntax.toIdString());
            WikiPrinter printer = new DefaultWikiPrinter();
            renderer.render(block, printer);
            return printer.toString();
        } catch (ComponentLookupException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String renderNoException(String templateName)
    {
        return collectStringNoException(templateName, () -> super.renderNoException(templateName));
    }

    @Override
    public String renderNoException(String templateName, boolean inline)
    {
        return collectStringNoException(templateName, () -> super.renderNoException(templateName, inline));
    }

    @Override
    public String render(String templateName) throws Exception
    {
        return collectString(templateName, () -> super.render(templateName));
    }

    @Override
    public String render(String templateName, boolean inline) throws Exception
    {
        return collectString(templateName, () -> super.render(templateName, inline));
    }

    @Override
    public String renderFromSkin(String templateName, Skin skin) throws Exception
    {
        return collectString(templateName, () -> super.renderFromSkin(templateName, skin));
    }

    @Override
    public String renderFromSkin(String templateName, Skin skin, boolean inline) throws Exception
    {
        return collectString(templateName, () -> super.renderFromSkin(templateName, skin, inline));
    }

    @Override
    public void renderNoException(Template template, Writer writer)
    {
        collectWriterNoException(template.getId(), writer, w -> super.renderNoException(template, w));
    }

    @Override
    public void renderNoException(Template template, boolean inline, Writer writer)
    {
        collectWriterNoException(template.getId(), writer, w -> super.renderNoException(template, inline, w));
    }

    @Override
    public void renderNoException(String templateName, Writer writer)
    {
        collectWriterNoException(templateName, writer, w -> super.renderNoException(templateName, w));
    }

    @Override
    public void renderNoException(String templateName, boolean inline, Writer writer)
    {
        collectWriterNoException(templateName, writer, w -> super.renderNoException(templateName, inline, w));
    }

    @Override
    public void render(Template template, Writer writer) throws Exception
    {
        collectWriter(template.getId(), writer, w -> super.render(template, w));
    }

    @Override
    public void render(Template template, boolean inline, Writer writer) throws Exception
    {
        collectWriter(template.getId(), writer, w -> super.render(template, inline, w));
    }

    @Override
    public void render(String templateName, Writer writer) throws Exception
    {
        collectWriter(templateName, writer, w -> super.render(templateName, w));
    }

    @Override
    public void render(String templateName, boolean inline, Writer writer) throws Exception
    {
        collectWriter(templateName, writer, w -> super.render(templateName, inline, w));
    }

    @Override
    public void renderFromSkin(String templateName, Skin skin, Writer writer) throws Exception
    {
        collectWriter(templateName, writer, w -> super.renderFromSkin(templateName, skin, w));
    }

    @Override
    public void renderFromSkin(String templateName, Skin skin, boolean inline, Writer writer) throws Exception
    {
        collectWriter(templateName, writer, w -> super.renderFromSkin(templateName, skin, inline, w));
    }

    @Override
    public XDOM executeNoException(Template template)
    {
        return collectBlockNoException(template.getId(), () -> super.executeNoException(template));
    }

    @Override
    public Block executeNoException(Template template, boolean inline)
    {
        return collectBlockNoException(template.getId(), () -> super.executeNoException(template, inline));
    }

    @Override
    public XDOM executeNoException(String templateName)
    {
        return collectBlockNoException(templateName, () -> super.executeNoException(templateName));
    }

    @Override
    public Block executeNoException(String templateName, boolean inline)
    {
        return collectBlockNoException(templateName, () -> super.executeNoException(templateName, inline));
    }

    @Override
    public XDOM execute(Template template) throws Exception
    {
        return collectBlock(template.getId(), () -> super.execute(template));
    }

    @Override
    public Block execute(Template template, boolean inline) throws Exception
    {
        return collectBlock(template.getId(), () -> super.execute(template, inline));
    }

    @Override
    public XDOM execute(String templateName) throws Exception
    {
        return collectBlock(templateName, () -> super.execute(templateName));
    }

    @Override
    public Block execute(String templateName, boolean inline) throws Exception
    {
        return collectBlock(templateName, () -> super.execute(templateName, inline));
    }
}
