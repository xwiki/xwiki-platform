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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@code assertWCAG}, the explicit WCAG validation of a rendered page.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
@HTML50ComponentList
@XWikiSyntax21ComponentList
class AssertWCAGPageTest extends PageTest
{
    private static final DocumentReference GOOD_PAGE = new DocumentReference("xwiki", "WCAG", "GoodPage");

    private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

    private static final DocumentReference INCOMPLETE_PAGE =
        new DocumentReference("xwiki", "WCAG", "IncompletePage");

    private static final String SKIP_PROPERTY = "xwiki.testPage.wcag.skip";

    /**
     * Nothing of the validation must reach the console at info level or above, which would fail any page test.
     */
    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO,
        WCAGValidator.class.getName());

    private String skip;

    @BeforeEach
    void setUp()
    {
        // These tests validate for real, even when the build skips the WCAG validation.
        this.skip = System.clearProperty(SKIP_PROPERTY);
    }

    @AfterEach
    void tearDown()
    {
        if (this.skip == null) {
            System.clearProperty(SKIP_PROPERTY);
        } else {
            System.setProperty(SKIP_PROPERTY, this.skip);
        }
    }

    @Test
    void validatePageWithoutViolation()
    {
        assertDoesNotThrow(() -> assertWCAG(renderPage(GOOD_PAGE)));
    }

    @Test
    void validatePageWithViolations() throws Exception
    {
        String pageHTML = renderPage(BAD_PAGE);
        AssertionError error = assertThrows(AssertionError.class, () -> assertWCAG(pageHTML));

        // The report lists the violated rules, with their help and the failing element.
        assertTrue(error.getMessage().contains("Rule ID: image-alt"), error.getMessage());
        assertTrue(error.getMessage().contains("Rule ID: button-name"), error.getMessage());
        assertTrue(error.getMessage().contains("Rule ID: link-name"), error.getMessage());
        assertTrue(error.getMessage().contains("Check for page [page]."), error.getMessage());
        assertTrue(error.getMessage().contains("https://dequeuniversity.com/rules/axe/"), error.getMessage());
        assertTrue(error.getMessage().contains("<button type=\"button\"></button>"), error.getMessage());
    }

    @Test
    void failWhenAxeFails() throws Exception
    {
        // axe-core rejects unknown rules: the validation must fail rather than report no violation.
        String pageHTML = renderPage(BAD_PAGE);
        WCAGCustomizer customizer = new WCAGCustomizer().withDisabledRules("no-such-rule");
        IllegalStateException error =
            assertThrows(IllegalStateException.class, () -> assertWCAG(pageHTML, customizer));

        assertTrue(error.getCause().getMessage().contains("no-such-rule"), error.getCause().getMessage());
    }

    @Test
    void validatePageWithCustomLabel() throws Exception
    {
        String pageHTML = renderPage(BAD_PAGE);
        WCAGCustomizer customizer = new WCAGCustomizer().withPageLabel("my page");
        AssertionError error = assertThrows(AssertionError.class, () -> assertWCAG(pageHTML, customizer));

        assertTrue(error.getMessage().contains("Check for page [my page]."), error.getMessage());
    }

    @Test
    void validatePageWithDisabledRules()
    {
        assertDoesNotThrow(() -> assertWCAG(renderPage(BAD_PAGE), new WCAGCustomizer()
            .withDisabledRules("image-alt", "button-name", "link-name")));
    }

    @Test
    void validatePageWithTagsOverride()
    {
        // All the violations of the page are WCAG 2.0 level A rules: validating level AA rules only passes.
        assertDoesNotThrow(() -> assertWCAG(renderPage(BAD_PAGE), new WCAGCustomizer().withTags("wcag2aa")));
    }

    @Test
    void validatePageWithIncompleteChecks()
    {
        // Incomplete checks never fail the validation, and stay out of the console.
        assertDoesNotThrow(() -> assertWCAG(renderPage(INCOMPLETE_PAGE)));
        assertEquals(0, this.logCapture.size());
    }

    @Test
    void reportIncompleteChecksWithViolations() throws Exception
    {
        String pageHTML = renderPage(BAD_PAGE) + renderPage(INCOMPLETE_PAGE);
        AssertionError error = assertThrows(AssertionError.class, () -> assertWCAG(pageHTML));

        assertTrue(error.getMessage().contains("Rule ID: image-alt"), error.getMessage());
        assertTrue(error.getMessage().contains("Incomplete checks (for information, they never fail the "
            + "validation):"), error.getMessage());
        assertTrue(error.getMessage().contains("[th-has-data-cells]"), error.getMessage());
    }

    @Test
    void skipValidation() throws Exception
    {
        String pageHTML = renderPage(BAD_PAGE);
        System.setProperty(SKIP_PROPERTY, "true");

        assertDoesNotThrow(() -> assertWCAG(pageHTML));
    }
}
