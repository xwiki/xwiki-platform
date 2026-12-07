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
package org.xwiki.rendering.internal.macro.script;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.rendering.block.RawBlock;
import org.xwiki.rendering.internal.transformation.macro.RawBlockFilterUtils;
import org.xwiki.rendering.macro.MacroExecutionException;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.syntax.SyntaxType;
import org.xwiki.rendering.transformation.MacroTransformationContext;
import org.xwiki.rendering.transformation.macro.RawBlockFilter;
import org.xwiki.rendering.transformation.macro.RawBlockFilterParameters;

/**
 * Converts the output of a script macro to a raw block when the {@code rawSyntax} parameter is set, in the same way as
 * the raw macro, instead of parsing it as wiki syntax.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
@Component(roles = ScriptMacroRawOutputFactory.class)
@Singleton
public class ScriptMacroRawOutputFactory
{
    @Inject
    private RawBlockFilterUtils rawBlockFilterUtils;

    /**
     * Check that the given raw syntax is supported.
     *
     * @param rawSyntax the raw syntax to check, {@code null} if no raw output is requested
     * @throws MacroExecutionException if the raw syntax isn't supported
     */
    public void checkRawSyntax(Syntax rawSyntax) throws MacroExecutionException
    {
        // Only HTML is supported for now as supporting more syntaxes later is possible, but not the other way around.
        if (rawSyntax != null && !SyntaxType.HTML_FAMILY_TYPES.contains(rawSyntax.getType())) {
            throw new MacroExecutionException(String.format(
                "The raw syntax [%s] isn't supported, only syntaxes of the HTML family are.", rawSyntax.toIdString()));
        }
    }

    /**
     * Create a raw block with the script output and apply all raw block filters, without cleaning.
     *
     * @param content the script output
     * @param rawSyntax the syntax of the script output
     * @param context the context of the macro transformation
     * @return the raw block
     * @throws MacroExecutionException if the raw syntax isn't supported or the filters can't be loaded
     */
    public RawBlock createRawBlock(String content, Syntax rawSyntax, MacroTransformationContext context)
        throws MacroExecutionException
    {
        checkRawSyntax(rawSyntax);

        RawBlock rawBlock = new RawBlock(content, rawSyntax);

        // Run the filters like the raw macro since they're an extension point that might expect to see all raw
        // content. The default filter parameters disable cleaning.
        try {
            RawBlockFilterParameters filterParameters = new RawBlockFilterParameters(context);
            for (RawBlockFilter filter : this.rawBlockFilterUtils.getRawBlockFilters()) {
                rawBlock = filter.filter(rawBlock, filterParameters);
            }
        } catch (ComponentLookupException e) {
            throw new MacroExecutionException("Couldn't initialize the raw content filtering.", e);
        }

        return rawBlock;
    }
}
