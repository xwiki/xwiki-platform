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

import java.util.List;

import org.apache.commons.httpclient.UsernamePasswordCredentials;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.panels.test.po.PanelViewPage;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.wikimacro.internal.WikiMacroClassDocumentInitializer;
import org.xwiki.rest.model.jaxb.Objects;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.StandardUser;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.uiextension.internal.UIExtensionClassDocumentInitializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.xwiki.test.ui.TestUtils.RestTestUtils.object;
import static org.xwiki.test.ui.TestUtils.RestTestUtils.property;

/**
 * Validate the Tips panel.
 *
 * @version $Id$
 */
@UITest(properties = {
    "xwikiDbHbmCommonExtraMappings=notification-filter-preferences.hbm.xml"
},
    extraJARs = {
        // It's currently not possible to install a JAR contributing a Hibernate mapping file as an Extension. Thus,
        // we need to provide the JAR inside WEB-INF/lib. See https://jira.xwiki.org/browse/XWIKI-19932
        "org.xwiki.platform:xwiki-platform-notifications-filters-default"
    }
)
class TipsPanelIT
{
    private final static String TIPS_UIXP = "org.xwiki.platform.help.tipsPanel";

    private final static String TIPS_UIXP_DISABLED = TIPS_UIXP + ".disabled";

    /**
     * Velocity that outputs {@code EXECUTED} only when it's executed, that is when the tip's author has the script
     * right.
     */
    private static final String EXECUTED_CONTENT = "{{velocity}}#set ($x = 'EXEC')${x}UTED{{/velocity}}";

    @BeforeEach
    void setUp(TestUtils testUtils)
    {
        testUtils.loginAsSuperAdmin();
    }

    @AfterEach
    void tearDown(TestUtils testUtils) throws Exception
    {
        // Put back all tips, even when the test failed. The tips are saved by the script rendered in the browser, so
        // with the rights of the user logged in there, who must be able to edit them: the scenarios end logged in as
        // a simple user.
        testUtils.loginAsSuperAdmin();
        switchUIXs(TIPS_UIXP_DISABLED, TIPS_UIXP, testUtils);
    }

    @Test
    @Order(1)
    void verifyTipsParameterIsRestricted(TestUtils testUtils, TestReference testReference) throws Exception
    {
        // Unregister all tips
        switchUIXs(TIPS_UIXP, TIPS_UIXP_DISABLED, testUtils);

        // Register a macro to check if the context is restricted
        registerIsrestrictedMacro(testUtils);

        // An admin adds a parameter based tip for the whole wiki.
        saveTip(testUtils, testReference, testUtils.getOrCreateStandardUser(StandardUser.ADMIN), "wiki", "parameters",
            "tip=execution is restricted: {{isrestricted/}}");

        // Execute the tip panel as a simple user, since it's displayed to all users, and verify the result is
        // restricted (the velocity macro is forbidden)
        assertEquals("execution is restricted: true", getTip(testUtils, StandardUser.SIMPLE));
    }

    @Test
    @Order(2)
    void verifyTipsContentIsExecutedWithTheRightAuthor(TestUtils testUtils, TestReference testReference)
        throws Exception
    {
        // Unregister all tips
        switchUIXs(TIPS_UIXP, TIPS_UIXP_DISABLED, testUtils);

        // Register a macro to check if the context is restricted
        registerIsrestrictedMacro(testUtils);

        // An admin adds a content based tip for the whole wiki: it's executed with the rights of the admin, who has
        // the script right, and not with the rights of the simple user viewing it, who doesn't.
        saveTip(testUtils, testReference, testUtils.getOrCreateStandardUser(StandardUser.ADMIN), "wiki", "content",
            "execution is restricted: {{isrestricted/}}, " + EXECUTED_CONTENT);
        assertEquals("execution is restricted: false, EXECUTED", getTip(testUtils, StandardUser.SIMPLE));
    }

    @Test
    @Order(3)
    void verifyTipOfSimpleUserIsExecutedWithTheirRights(TestUtils testUtils, TestReference testReference)
        throws Exception
    {
        // Unregister all tips
        switchUIXs(TIPS_UIXP, TIPS_UIXP_DISABLED, testUtils);

        // A simple user, who doesn't have the script right, adds a tip for themselves: it's displayed to them, but
        // executed with their rights and not with the rights of the Tips panel's author, who has the script right.
        saveTip(testUtils, testReference, testUtils.getOrCreateStandardUser(StandardUser.SIMPLE), "user", "content",
            "Tip of a simple user: " + EXECUTED_CONTENT);
        String tip = getTip(testUtils, StandardUser.SIMPLE);
        assertTrue(tip.startsWith("Tip of a simple user: "), () -> String.format("Unexpected tip [%s]", tip));
        assertFalse(tip.contains("EXECUTED"), () -> String.format("The tip was executed: [%s]", tip));
    }

    private void saveTip(TestUtils testUtils, TestReference testReference, UsernamePasswordCredentials author,
        String scope, String propertyName, String propertyValue) throws Exception
    {
        Page tipPage = testUtils.rest().page(testReference);
        tipPage.setObjects(new Objects());
        org.xwiki.rest.model.jaxb.Object tipObject = object(UIExtensionClassDocumentInitializer.CLASS_REFERENCE_STRING);
        tipObject.getProperties().add(property("name", testUtils.serializeReference(testReference)));
        tipObject.getProperties().add(property("extensionPointId", TIPS_UIXP));
        tipObject.getProperties().add(property("scope", scope));
        tipObject.getProperties().add(property(propertyName, propertyValue));
        tipPage.getObjects().getObjectSummaries().add(tipObject);
        testUtils.rest().runAs(author, rest -> rest.save(tipPage));
    }

    private String getTip(TestUtils testUtils, StandardUser viewer)
    {
        testUtils.loginAs(viewer);
        testUtils.gotoPage(new DocumentReference("xwiki", List.of("Help", "TipsPanel"), "WebHome"));

        return new PanelViewPage().getPanelContent().getText();
    }

    private void switchUIXs(String oldid, String newid, TestUtils testUtils) throws Exception
    {
        testUtils.executeWiki(String.format(
        // @formatter:off
            "{{velocity}}\n"
            + "#foreach($uix in $services.uix.getExtensions('%s'))\n"
            + "  #set ($uixDocument = $xwiki.getDocument($uix.documentReference))\n"
            + "  $uixDocument.set('extensionPointId', '%s')\n"
            + "  $uixDocument.save()\n"
            + "#end\n"
            + "{{/velocity}}", oldid, newid)
            // @formatter:on
            , Syntax.XWIKI_2_1);
    }

    private void registerIsrestrictedMacro(TestUtils testUtils) throws Exception
    {
        LocalDocumentReference macroReference = new LocalDocumentReference("Test", "IsrestrictedMacro");
        Page macroPage = testUtils.rest().page(macroReference);
        macroPage.setObjects(new Objects());
        org.xwiki.rest.model.jaxb.Object tipObject = object(WikiMacroClassDocumentInitializer.WIKI_MACRO_CLASS);
        tipObject.getProperties().add(property("id", "isrestricted"));
        tipObject.getProperties().add(property("supportsInlineMode", 1));
        tipObject.getProperties()
            .add(property("code", "{{velocity}}$wikimacro.context.transformationContext.isRestricted(){{/velocity}}"));
        macroPage.getObjects().getObjectSummaries().add(tipObject);
        testUtils.rest().save(macroPage);
    }
}
