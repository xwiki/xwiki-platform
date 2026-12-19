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
package org.xwiki.help.test.ui.docker;

import java.util.Map;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.help.test.po.MacrosListPage;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validate the page listing all the macros of the wiki ({@code XWiki.XWikiSyntaxMacrosList}).
 *
 * @version $Id$
 */
@UITest
class MacrosListIT
{
    /**
     * Verify that the page listing all the macros of the wiki lists the bundled macros, both for an administrator and
     * for a simple user.
     * <ol>
     * <li>Log in as an administrator.</li>
     * <li>Open {@code XWiki.XWikiSyntaxMacrosList} and check that the bundled Java and wiki macros are listed, with
     * their name, link and visibility.</li>
     * <li>Log in as a simple user.</li>
     * <li>Open {@code XWiki.XWikiSyntaxMacrosList} again and run the same checks.</li>
     * </ol>
     * The simple user sees the same macros as the administrator.
     *
     * @see <a href="https://test.xwiki.org/xwiki/bin/view/Macros/Show%20list%20of%20all%20macros%20in%20the%20wiki">
     *      Manual test: Show list of all macros in the wiki</a>
     */
    @Test
    @Order(1)
    void listAllMacros(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        setup.createAdminUser();

        Map<String, String> adminMacroNames = assertMacrosListed(MacrosListPage.gotoPage());

        setup.createUserAndLogin("MacrosListUser", "pass");

        Map<String, String> userMacroNames = assertMacrosListed(MacrosListPage.gotoPage());

        // A simple user sees all the macros an administrator sees.
        assertEquals(adminMacroNames, userMacroNames);
    }

    private Map<String, String> assertMacrosListed(MacrosListPage macrosListPage)
    {
        // Expected result: the list with all the macros from the wiki appears.
        assertFalse(macrosListPage.hasRenderingError());

        Map<String, String> macroNames = macrosListPage.getMacroNames();
        // Java macros bundled with the Help application.
        assertEquals("Info Message", macroNames.get("info"));
        assertEquals("Table of contents", macroNames.get("toc"));
        assertEquals("Include", macroNames.get("include"));
        assertEquals("Velocity", macroNames.get("velocity"));
        // Wiki macro bundled with the Help application (Help.Code.ExampleMacro).
        assertEquals("Example", macroNames.get("example"));

        // A wiki macro is linked to the page defining it and has its own visibility, a Java macro is global.
        String exampleMacroLink = macrosListPage.getMacroIdLink("example");
        assertTrue(exampleMacroLink != null && exampleMacroLink.endsWith("/Help/Code/ExampleMacro"), exampleMacroLink);
        assertNull(macrosListPage.getMacroIdLink("velocity"));
        Map<String, String> macroVisibilities = macrosListPage.getMacroVisibilities();
        assertEquals("Current Wiki", macroVisibilities.get("example"));
        assertEquals("Global", macroVisibilities.get("velocity"));

        return macroNames;
    }
}
