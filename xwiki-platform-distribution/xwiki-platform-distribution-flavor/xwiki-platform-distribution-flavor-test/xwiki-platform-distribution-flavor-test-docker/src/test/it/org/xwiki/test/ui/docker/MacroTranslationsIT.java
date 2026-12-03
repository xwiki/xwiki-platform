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
package org.xwiki.test.ui.docker;

import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verify that every macro available in the standard flavor, Java and wiki macros alike, has the English translation
 * keys that the macro editor uses to display its name, description, content and parameters. Without such a key the
 * text has nothing to be translated from on l10n.xwiki.org, so the macro editor shows the hard-coded English text of
 * the macro descriptor whatever the language of the user, which English speaking reviewers never notice.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
// standardFlavor = true because the keys of a macro are often provided by another extension than the macro itself
// (e.g. the keys of the XWiki Rendering macros are in the ApplicationResources of oldcore) and because wiki macros only
// exist once their pages are installed, so only the standard flavor gives the set of macros the users get.
// The test page needs programming rights for its Groovy script, which the PR checker of the tests only grants to the
// pages it is told to exclude (the page space depends on whether the test runs on its own or nested in AllIT).
@UITest(standardFlavor = true, properties = {
    "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*:(Nested)?MacroTranslationsIT\\..*"
})
class MacroTranslationsIT
{
    /**
     * Lists the missing English translation keys, as {@code <macro id>: <translation key>} lines. It builds the keys
     * the same way as {@code org.xwiki.wysiwyg.internal.macro.MacroDescriptorUIFactory} (macro name, description,
     * content description, parameter names and descriptions, parameter group and feature names) and as the
     * {@code html_displayer/enum/edit.vm} template, which displays the values of enum parameters: keep them in sync.
     * The translation is looked up for the English locale without falling back to the translation key or to the
     * descriptor text, which would hide a missing key.
     */
    private static final String SCRIPT = """
        {{groovy wiki="false"}}
        import org.apache.commons.lang3.StringUtils
        import org.xwiki.localization.LocalizationManager
        import org.xwiki.rendering.macro.MacroManager
        import org.xwiki.rendering.syntax.Syntax

        def macroManager = services.component.getInstance(MacroManager.class)
        def localization = services.component.getInstance(LocalizationManager.class)
        def missing = new TreeSet()
        macroManager.getMacroIds(Syntax.XWIKI_2_1).each { macroId ->
          def descriptor = macroManager.getMacro(macroId).descriptor
          def prefix = 'rendering.macro.' + descriptor.id
          def keys = [prefix + '.name', prefix + '.description']
          if (descriptor.contentDescriptor != null) {
            keys << prefix + '.content.description'
          }
          descriptor.parameterDescriptorMap.values().each { parameter ->
            def parameterPrefix = prefix + '.parameter.' + parameter.id
            keys << parameterPrefix + '.name'
            keys << parameterPrefix + '.description'
            def type = parameter.displayType
            if (type instanceof Class && type.isEnum()) {
              type.enumConstants.each { keys << type.name + '.' + it.name() }
            }
            def group = parameter.groupDescriptor
            def hasGroup = group?.group != null && !group.group.isEmpty()
            if (hasGroup) {
              keys << prefix + '.group.' + StringUtils.join(group.group, ',') + '.name'
            }
            if (StringUtils.isNotEmpty(group?.feature)) {
              keys << prefix + '.group.' + group.feature + '.name'
            }
          }
          keys.each { key ->
            if (localization.getTranslation(key, Locale.ENGLISH) == null) {
              missing << descriptor.id.toString() + ': ' + key
            }
          }
        }
        missing.each { println it }
        {{/groovy}}
        """;

    @Test
    @Order(1)
    void macrosHaveEnglishTranslationKeys(TestUtils setup, TestReference testReference) throws Exception
    {
        // Saved as superadmin so that the Groovy script has programming rights.
        setup.rest().savePageAs(TestUtils.SUPER_ADMIN_CREDENTIALS, testReference, SCRIPT,
            Syntax.XWIKI_2_1.toIdString(), "Macro translations", null, false);

        // The REST base URL is the one reachable from the test JVM, whatever the servlet engine.
        String baseURL = StringUtils.removeEnd(setup.rest().getBaseURL(), "rest");
        List<String> missingKeys = setup.getString(baseURL, "bin/get/" + setup.getURLFragment(testReference),
            Map.of("outputSyntax", "plain")).lines().map(String::trim).filter(line -> !line.isEmpty()).toList();

        assertTrue(missingKeys.isEmpty(), () -> String.format(
            "The following [%d] English translation keys used by the macro editor are missing:%n%s",
            missingKeys.size(), String.join(String.format("%n"), missingKeys)));
    }
}
