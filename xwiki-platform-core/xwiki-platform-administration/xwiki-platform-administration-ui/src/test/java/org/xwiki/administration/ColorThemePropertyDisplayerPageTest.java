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
package org.xwiki.administration;

import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.script.ModelScriptService;
import org.xwiki.query.Query;
import org.xwiki.query.script.QueryManagerScriptService;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.security.script.SecurityScriptServiceComponentList;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;
import org.xwiki.wiki.script.WikiManagerScriptServiceComponentList;

import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Page test of {@code XWiki.ColorThemePropertyDisplayer}.
 *
 * @version $Id$
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
@SecurityScriptServiceComponentList
@WikiManagerScriptServiceComponentList
@ComponentList({
    ModelScriptService.class
})
class ColorThemePropertyDisplayerPageTest extends PageTest
{
    private static final DocumentReference DISPLAYER =
        new DocumentReference("xwiki", "XWiki", "ColorThemePropertyDisplayer");

    private Query flamingoQuery;

    @BeforeEach
    void setUp() throws Exception
    {
        QueryManagerScriptService queryService = this.componentManager.registerMockComponent(ScriptService.class,
            "query", QueryManagerScriptService.class, false);
        this.flamingoQuery = mockQuery();
        Query colibriQuery = mockQuery();
        when(queryService.xwql(contains("FlamingoThemesCode.ThemeClass"))).thenReturn(this.flamingoQuery);
        when(queryService.xwql(contains("ColorThemes.ColorThemeClass"))).thenReturn(colibriQuery);
        AuthorizationManager authorizationManager = this.componentManager.getInstance(AuthorizationManager.class);
        when(authorizationManager.hasAccess(eq(Right.VIEW), any(), any())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "a\"><img class=\"special\" src=\"x\"/>",
        "b{{/html}}{{html}}<img class=\"special\" src=\"x\"/>{{/html}}"
    })
    void displayThemeWithSpecialCharactersInTheName(String name) throws Exception
    {
        assertTheme(name, "", name);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "a</option></select><img class=\"special\" src=\"x\"/>",
        "b{{/html}}{{html}}<img class=\"special\" src=\"x\"/>{{/html}}"
    })
    void displayThemeWithSpecialCharactersInTheTitle(String title) throws Exception
    {
        assertTheme("Theme", title, title);
    }

    private void assertTheme(String name, String title, String expectedText) throws Exception
    {
        XWikiDocument theme = this.xwiki.getDocument(new DocumentReference("xwiki", "Space", name), this.context);
        theme.setTitle(title);
        this.xwiki.saveDocument(theme, this.context);
        when(this.flamingoQuery.execute()).thenReturn(List.of("Space." + name));

        Document document = renderHTMLPage(DISPLAYER);

        assertTrue(document.select(".special").isEmpty(), document.body().html());
        Element option = document.selectFirst(".XWikiColorThemeDisplayer optgroup option");
        assertEquals("Space." + name, option.attr("value"));
        assertEquals(expectedText, option.text());
    }

    private Query mockQuery() throws Exception
    {
        Query query = mock(Query.class);
        when(query.setWiki(anyString())).thenReturn(query);
        when(query.execute()).thenReturn(List.of());
        return query;
    }
}
