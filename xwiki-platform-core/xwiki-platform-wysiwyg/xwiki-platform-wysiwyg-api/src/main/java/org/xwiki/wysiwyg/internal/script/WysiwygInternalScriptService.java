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
package org.xwiki.wysiwyg.internal.script;

import java.lang.reflect.Type;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.rendering.block.MacroBlock;
import org.xwiki.rendering.macro.MacroId;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.AuthorizationManager;

import com.xpn.xwiki.XWikiContext;

/**
 * Internal script service of the WYSIWYG editor, used by the wiki pages of the editor. It's not an API: it can change
 * or be removed at any time.
 *
 * @version $Id$
 * @since 18.10.2
 * @since 19.0.0RC1
 */
@Component
@Named("wysiwygInternal")
@Singleton
public class WysiwygInternalScriptService implements ScriptService
{
    @Inject
    private Logger logger;

    @Inject
    @Named("context")
    private Provider<ComponentManager> contextComponentManagerProvider;

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private AuthorizationManager authorizationManager;

    /**
     * Checks if the current user has the rights needed to insert the given macro in the given document, so that the
     * WYSIWYG editor can hide the macros the current user can't use. The required rights are those that the required
     * rights analyzer reports as certain for a call of the macro with its default parameter values and an empty
     * content; the ones that need a manual review are ignored. Only the rights of the current user are checked, not the
     * required rights enforced by the document, so that the user can insert the macro and then add the missing
     * required right to the document. The macro is considered usable when these rights can't be computed, for example
     * when the required rights analyzer isn't installed or when the analysis fails.
     *
     * @param macroId the identifier of the macro to check
     * @param documentReference the document where the macro is inserted
     * @return {@code false} if the current user lacks one of the rights the macro requires in the given document,
     *     {@code true} otherwise, including when the macro identifier or the document is {@code null}
     */
    public boolean canInsertMacro(MacroId macroId, DocumentReference documentReference)
    {
        // Only the API of the required rights analysis is a dependency, so the analyzer may be missing.
        Type analyzerType = new DefaultParameterizedType(null, RequiredRightAnalyzer.class, MacroBlock.class);
        ComponentManager componentManager = this.contextComponentManagerProvider.get();
        if (macroId == null || documentReference == null || !componentManager.hasComponent(analyzerType)) {
            return true;
        }

        DocumentReference user = this.xcontextProvider.get().getUserReference();
        try {
            RequiredRightAnalyzer<MacroBlock> analyzer = componentManager.getInstance(analyzerType);
            // The macro as inserted without any change in the macro dialog: default parameter values, empty content.
            return analyzer.analyze(new MacroBlock(macroId.getId(), Map.of(), "", false)).stream()
                .flatMap(result -> result.getRequiredRights().stream())
                .filter(requiredRight -> !requiredRight.isManualReviewNeeded())
                .allMatch(requiredRight -> this.authorizationManager.hasAccess(requiredRight.getRight(), user,
                    documentReference.extractReference(requiredRight.getEntityType())));
        } catch (Exception e) {
            this.logger.debug("Failed to compute the rights required by the macro [{}]. Root cause is [{}].", macroId,
                ExceptionUtils.getRootCauseMessage(e));
            return true;
        }
    }
}
