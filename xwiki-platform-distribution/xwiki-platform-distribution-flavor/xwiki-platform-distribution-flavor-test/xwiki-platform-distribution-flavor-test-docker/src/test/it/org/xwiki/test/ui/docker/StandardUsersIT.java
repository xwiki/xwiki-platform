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

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.xwiki.http.internal.XWikiCredentials;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.test.docker.junit5.TestLocalReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.WikisSource;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verify the standard users that the functional tests log in as: their rights, their variants, their rights on a
 * subwiki, the standard users of a subwiki, and that asking for them again changes nothing. Verified on the standard
 * flavor because it allows the programming right to {@code XWiki.XWikiAdminGroup}, which {@link StandardUser#ADMIN}
 * must not get.
 *
 * @version $Id$
 */
@UITest(standardFlavor = true, properties = {
    // The rights scripts check the programming right of the standard users, which the PR checker denies to the scripts
    // of every page that it doesn't exclude.
    "xwikiPropertiesAdditionalProperties=test.prchecker.excludePattern=.*:.*StandardUsersIT\\.(rights|subwiki)\\..*"
})
class StandardUsersIT
{
    private static final String RIGHTS_SCRIPT = "{{velocity}}\n"
        + "#set ($preferences = $services.model.resolveDocument('XWiki.XWikiPreferences'))\n"
        + "#foreach ($user in ['TestUser', 'TestScriptUser', 'TestAdmin', 'TestProgrammingAdmin'])\n"
        + "#set ($userReference = $services.model.resolveDocument(\"XWiki.$user\"))\n"
        + "$user:#foreach ($right in ['script', 'admin', 'programming']) "
        + "$right=$services.security.authorization.hasAccess($right, $userReference, $preferences)#end;"
        + "#end\n"
        + "{{/velocity}}";

    // Executed on the subwiki: the users of the main wiki are referenced with their wiki, the users of the subwiki
    // without.
    private static final String SUBWIKI_RIGHTS_SCRIPT = "{{velocity}}\n"
        + "#set ($preferences = $services.model.resolveDocument('XWiki.XWikiPreferences'))\n"
        + "#foreach ($user in ['xwiki:XWiki.TestUser', 'xwiki:XWiki.TestScriptUser', 'xwiki:XWiki.TestAdmin',"
        + " 'xwiki:XWiki.TestProgrammingAdmin', 'XWiki.LocalTestUser', 'XWiki.LocalTestScriptUser',"
        + " 'XWiki.LocalTestAdmin'])\n"
        + "#set ($userReference = $services.model.resolveDocument($user))\n"
        + "$user:#foreach ($right in ['script', 'admin', 'programming']) "
        + "$right=$services.security.authorization.hasAccess($right, $userReference, $preferences)#end;"
        + "#end\n"
        + "{{/velocity}}";

    private static final String EXPECTED_SUBWIKI_RIGHTS =
        "xwiki:XWiki.TestUser: script=false admin=false programming=false;"
        + "xwiki:XWiki.TestScriptUser: script=true admin=false programming=false;"
        + "xwiki:XWiki.TestAdmin: script=true admin=true programming=false;"
        + "xwiki:XWiki.TestProgrammingAdmin: script=true admin=true programming=true;"
        + "XWiki.LocalTestUser: script=false admin=false programming=false;"
        + "XWiki.LocalTestScriptUser: script=true admin=false programming=false;"
        + "XWiki.LocalTestAdmin: script=true admin=true programming=false;";

    private static final String SUBWIKI_COUNTS_SCRIPT = "{{velocity}}"
        + "$xwiki.getDocument('wiki1:XWiki.XWikiPreferences').getObjects('XWiki.XWikiGlobalRights').size() "
        + "$xwiki.getDocument('wiki1:XWiki.XWikiAdminGroup').getObjects('XWiki.XWikiGroups').size(){{/velocity}}";

    private static final String EXPECTED_RIGHTS = "TestUser: script=false admin=false programming=false;"
        + "TestScriptUser: script=true admin=false programming=false;"
        + "TestAdmin: script=true admin=true programming=false;"
        + "TestProgrammingAdmin: script=true admin=true programming=true;";

    @Test
    @Order(1)
    void rights(TestUtils setup, TestReference testReference) throws Exception
    {
        for (StandardUser user : StandardUser.values()) {
            assertEquals(user.getUserName(), setup.createStandardUser(user).getUserName());
        }
        setup.rest().runAsPrivileged(rest -> rest.savePage(testReference, RIGHTS_SCRIPT, null));
        assertEquals(EXPECTED_RIGHTS,
            setup.executeAndGetBodyAsString(testReference, Map.of("outputSyntax", "plain")).trim());

        // Asking again for the standard users must not add any rights or group membership.
        String rightsObjects = setup.executeWikiPlain(
            "{{velocity}}$xwiki.getDocument('XWiki.XWikiPreferences').getObjects('XWiki.XWikiGlobalRights').size() "
                + "$xwiki.getDocument('XWiki.XWikiAdminGroup').getObjects('XWiki.XWikiGroups').size(){{/velocity}}",
            Syntax.XWIKI_2_1);
        for (StandardUser user : StandardUser.values()) {
            setup.createStandardUser(user);
        }
        assertEquals(rightsObjects, setup.executeWikiPlain(
            "{{velocity}}$xwiki.getDocument('XWiki.XWikiPreferences').getObjects('XWiki.XWikiGlobalRights').size() "
                + "$xwiki.getDocument('XWiki.XWikiAdminGroup').getObjects('XWiki.XWikiGroups').size(){{/velocity}}",
            Syntax.XWIKI_2_1));
    }

    @Test
    @Order(2)
    void variant(TestUtils setup) throws Exception
    {
        XWikiCredentials credentials = setup.loginAs(StandardUser.SIMPLE, "usertype", "Advanced", "editor", "Text");
        assertEquals("TestUser_editor-Text_usertype-Advanced", credentials.getUserName());
        assertEquals(credentials.getUserName(), setup.getLoggedInUserName());

        // The same settings in another order give the same user.
        assertEquals(credentials.getUserName(),
            setup.createStandardUser(StandardUser.SIMPLE, "editor", "Text", "usertype", "Advanced").getUserName());
        assertEquals("Advanced Text", setup.executeWikiPlain(
            "{{velocity}}#set ($user = $xwiki.getDocument('XWiki.TestUser_editor-Text_usertype-Advanced'))"
                + "$user.getValue('usertype') $user.getValue('editor'){{/velocity}}",
            Syntax.XWIKI_2_1).trim());
    }

    @ParameterizedTest
    @WikisSource(mainWiki = false)
    @Order(3)
    void subwiki(WikiReference wiki, TestLocalReference testLocalReference, TestUtils setup) throws Exception
    {
        String currentWiki = setup.getCurrentWiki();

        // The users of the main wiki, granted their rights on the subwiki, and the users of the subwiki.
        for (StandardUser user : StandardUser.values()) {
            assertEquals(user.getUserName(), setup.createStandardUser(user, wiki).getUserName());
        }
        List<StandardUser> localUsers = List.of(StandardUser.SIMPLE, StandardUser.SCRIPT, StandardUser.ADMIN);
        for (StandardUser user : localUsers) {
            assertEquals("Local" + user.getUserName(), setup.createLocalStandardUser(user, wiki).getUserName());
        }
        // The programming right can't be granted on a subwiki.
        assertThrows(IllegalArgumentException.class,
            () -> setup.createLocalStandardUser(StandardUser.PROGRAMMING_ADMIN, wiki));
        assertEquals(currentWiki, setup.getCurrentWiki());

        DocumentReference rightsReference = new DocumentReference(testLocalReference, wiki);
        setup.rest().runAsPrivileged(rest -> rest.savePage(rightsReference, SUBWIKI_RIGHTS_SCRIPT, null));
        assertEquals(EXPECTED_SUBWIKI_RIGHTS,
            setup.executeAndGetBodyAsString(rightsReference, Map.of("outputSyntax", "plain")).trim());

        // Asking again for the standard users must not add any rights or group membership on the subwiki.
        String counts = setup.executeWikiPlain(SUBWIKI_COUNTS_SCRIPT, Syntax.XWIKI_2_1);
        for (StandardUser user : StandardUser.values()) {
            setup.createStandardUser(user, wiki);
        }
        for (StandardUser user : localUsers) {
            setup.createLocalStandardUser(user, wiki);
        }
        assertEquals(counts, setup.executeWikiPlain(SUBWIKI_COUNTS_SCRIPT, Syntax.XWIKI_2_1));

        // Logging in as a user of the subwiki, or as a user of the main wiki, keeps the current wiki.
        XWikiCredentials localCredentials = setup.loginAsLocal(StandardUser.SCRIPT, wiki, "usertype", "Advanced");
        assertEquals("LocalTestScriptUser_usertype-Advanced", localCredentials.getUserName());
        assertEquals(localCredentials.getUserName(), setup.getLoggedInUserName());
        assertEquals(currentWiki, setup.getCurrentWiki());
        setup.loginAs(StandardUser.SCRIPT, wiki);
        assertEquals("TestScriptUser", setup.getLoggedInUserName());
        assertEquals(currentWiki, setup.getCurrentWiki());
    }
}
