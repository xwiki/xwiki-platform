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
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.core.LauncherConfig;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.template.TemplateManager;
import org.xwiki.test.page.HTML50ComponentList;
import org.xwiki.test.page.PageTest;
import org.xwiki.test.page.XWikiSyntax21ComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/**
 * Tests of the automatic WCAG validation behind the {@link WCAG} annotation. The validation happens at test
 * teardown, so these tests run their fixtures through a real JUnit run: the annotation, the collection during
 * {@code renderPage} or through the template manager, and the aggregated failure report are all exercised end to
 * end.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
class WCAGAutomaticPageTest
{
    private static final String SKIP_PROPERTY = "xwiki.testPage.wcag.skip";

    /**
     * Renders a good page, then the same bad page twice: the collected pages must be deduplicated and the
     * validation must fail at the end of the test with all the violations of the bad page only.
     */
    @WCAG
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class AnnotatedClassPageTest extends PageTest
    {
        private static final DocumentReference GOOD_PAGE = new DocumentReference("xwiki", "WCAG", "GoodPage");

        private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

        @Test
        void renderPages() throws Exception
        {
            // The fixtures must really render what the WCAG validation is expected to catch.
            assertTrue(renderPage(GOOD_PAGE).contains("The XWiki logo"));
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
            renderPage(BAD_PAGE);
        }
    }

    /**
     * Inherits the class level {@code @WCAG} and the test method of its superclass.
     */
    static class InheritedAnnotationPageTest extends AnnotatedClassPageTest
    {
    }

    /**
     * A class level {@code @WCAG} the method opts out of.
     */
    @WCAG
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class OptedOutMethodPageTest extends PageTest
    {
        private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

        @Test
        @WCAG(enabled = false)
        void renderBadPage() throws Exception
        {
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
        }
    }

    /**
     * A method level {@code @WCAG} without any class level annotation.
     */
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class AnnotatedMethodPageTest extends PageTest
    {
        private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

        @Test
        @WCAG
        void renderBadPage() throws Exception
        {
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
        }

        @Test
        @WCAG
        void renderBadDocument() throws Exception
        {
            assertNotNull(renderHTMLPage(loadPage(BAD_PAGE)).selectFirst("button"));
        }
    }

    /**
     * A JSON page rendering a template with a violation, in a class level {@code @WCAG}.
     */
    @WCAG
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class JSONPageTest extends PageTest
    {
        @Test
        void renderJSONPage() throws Exception
        {
            setOutputSyntax(Syntax.PLAIN_1_0);
            assertTrue(renderJSONPage(new DocumentReference("xwiki", "WCAG", "JSONPage")).path("ok").asBoolean());
        }
    }

    /**
     * Disables the rules the bad page violates, on the method.
     */
    @WCAG
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class DisabledRulesPageTest extends PageTest
    {
        private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

        @Test
        @WCAG(disabledRules = { "button-name", "image-alt", "link-name" })
        void renderBadPageWithoutItsRules() throws Exception
        {
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
        }

        @Test
        @WCAG(disabledRules = { "button-name", "image-alt" })
        void renderBadPageWithOneOfItsRules() throws Exception
        {
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
        }
    }

    /**
     * No annotation at all: the rendered pages must not even be collected.
     */
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class NotAnnotatedPageTest extends PageTest
    {
        private static final DocumentReference BAD_PAGE = new DocumentReference("xwiki", "WCAG", "BadPage");

        @Test
        void renderBadPage() throws Exception
        {
            assertTrue(renderPage(BAD_PAGE).contains("<button"));
        }
    }

    /**
     * Renders templates through the template manager, the way template tests do.
     */
    @WCAG
    @HTML50ComponentList
    @XWikiSyntax21ComponentList
    static class TemplatesPageTest extends PageTest
    {
        private TemplateManager getTemplateManager() throws Exception
        {
            return this.componentManager.getInstance(TemplateManager.class);
        }

        @Test
        void renderTemplateIncludingAnother() throws Exception
        {
            assertTrue(getTemplateManager().render("wcag/outer.vm").contains("<button"));
        }

        @Test
        void renderTemplateToWriter() throws Exception
        {
            StringWriter writer = new StringWriter();
            getTemplateManager().render("wcag/inner.vm", writer);
            assertTrue(writer.toString().contains("<button"));
        }

        @Test
        void executeTemplate() throws Exception
        {
            setOutputSyntax(Syntax.HTML_5_0);
            assertNotNull(getTemplateManager().execute("wcag/inner.vm"));
        }

        @Test
        @WCAG(enabled = false)
        void renderTemplateOptedOut() throws Exception
        {
            assertTrue(getTemplateManager().render("wcag/inner.vm").contains("<button"));
        }
    }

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
        if (this.skip != null) {
            System.setProperty(SKIP_PROPERTY, this.skip);
        }
    }

    @Test
    void validateTemplatesRenderedThroughTheTemplateManager()
    {
        TestExecutionSummary summary = executeJUnit(TemplatesPageTest.class);

        Map<String, String> failures = new HashMap<>();
        summary.getFailures().forEach(failure -> failures.put(failure.getTestIdentifier().getDisplayName(),
            failure.getException().getMessage()));
        assertEquals(Set.of("renderTemplateIncludingAnother()", "renderTemplateToWriter()", "executeTemplate()"),
            failures.keySet());
        assertEquals(1, summary.getTestsSucceededCount());

        // The included template is only validated as part of the template including it.
        String nestedFailure = failures.get("renderTemplateIncludingAnother()");
        assertTrue(nestedFailure.contains("Check for page [template:wcag/outer.vm]."), nestedFailure);
        assertTrue(nestedFailure.contains("Rule ID: button-name"), nestedFailure);
        assertFalse(nestedFailure.contains("wcag/inner.vm"), nestedFailure);

        String writerFailure = failures.get("renderTemplateToWriter()");
        assertTrue(writerFailure.contains("Check for page [template:wcag/inner.vm]."), writerFailure);

        String executeFailure = failures.get("executeTemplate()");
        assertTrue(executeFailure.contains("Check for page [template:wcag/inner.vm]."), executeFailure);
        assertTrue(executeFailure.contains("Rule ID: button-name"), executeFailure);
    }

    @Test
    void validatePagesRenderedByAnnotatedClass()
    {
        TestExecutionSummary summary = executeJUnit(AnnotatedClassPageTest.class);

        assertEquals(1, summary.getTestsFailedCount());
        String failureMessage = summary.getFailures().getFirst().getException().getMessage();
        assertTrue(failureMessage.contains(
            "WCAG validation of the pages rendered during the test method [renderPages] failed."),
            failureMessage);
        assertTrue(failureMessage.contains("Check for page [xwiki:WCAG.BadPage]."), failureMessage);
        assertTrue(failureMessage.contains("Found [3] failing rule(s)."), failureMessage);
        assertTrue(failureMessage.contains("Rule ID: image-alt"), failureMessage);
        // The good page has no violation, and the bad page rendered twice is validated once.
        assertFalse(failureMessage.contains("xwiki:WCAG.GoodPage"), failureMessage);
        assertEquals(1, StringUtils.countMatches(failureMessage, "Check for page [xwiki:WCAG.BadPage]."),
            failureMessage);
    }

    @Test
    void validatePagesRenderedBySubclassOfAnnotatedClass()
    {
        TestExecutionSummary summary = executeJUnit(InheritedAnnotationPageTest.class);

        assertEquals(1, summary.getTestsFailedCount());
        String failureMessage = summary.getFailures().getFirst().getException().getMessage();
        assertTrue(failureMessage.contains("Check for page [xwiki:WCAG.BadPage]."), failureMessage);
    }

    @Test
    void optOutMethodOverridesAnnotatedClass()
    {
        TestExecutionSummary summary = executeJUnit(OptedOutMethodPageTest.class);

        assertEquals(1, summary.getTestsSucceededCount());
        assertEquals(0, summary.getTestsFailedCount());
    }

    @Test
    void validatePagesRenderedByAnnotatedMethod()
    {
        TestExecutionSummary summary = executeJUnit(AnnotatedMethodPageTest.class);

        assertEquals(2, summary.getTestsFailedCount());
        summary.getFailures().forEach(failure -> assertTrue(failure.getException().getMessage()
            .contains("Rule ID: button-name"), failure.getException().getMessage()));
    }

    @Test
    void doNotValidateJSONPages()
    {
        TestExecutionSummary summary = executeJUnit(JSONPageTest.class);

        // Neither the JSON output nor the template it renders is validated.
        assertEquals(0, summary.getTestsFailedCount(), () -> summary.getFailures().getFirst().getException()
            .getMessage());
        assertEquals(1, summary.getTestsSucceededCount());
    }

    @Test
    void disableRulesOnMethod()
    {
        TestExecutionSummary summary = executeJUnit(DisabledRulesPageTest.class);

        assertEquals(1, summary.getTestsSucceededCount());
        assertEquals(1, summary.getTestsFailedCount());
        String failureMessage = summary.getFailures().getFirst().getException().getMessage();
        assertTrue(failureMessage.contains("Rule ID: link-name"), failureMessage);
        assertFalse(failureMessage.contains("Rule ID: button-name"), failureMessage);
    }

    @Test
    void doNotValidatePagesWithoutAnnotation()
    {
        TestExecutionSummary summary = executeJUnit(NotAnnotatedPageTest.class);

        assertEquals(1, summary.getTestsSucceededCount());
        assertEquals(0, summary.getTestsFailedCount());
    }

    private TestExecutionSummary executeJUnit(Class<?> testClass)
    {
        LauncherDiscoveryRequestBuilder request = LauncherDiscoveryRequestBuilder.request()
            .selectors(selectClass(testClass));
        // Do not autoload TestExecutionListener since that would load "FailingTestDebuggingTestExecutionListener",
        // which prints failures in the console and would fail these tests verifying what is printed.
        LauncherConfig config = LauncherConfig.builder().enableTestExecutionListenerAutoRegistration(false).build();
        Launcher launcher = LauncherFactory.create(config);
        SummaryGeneratingListener summaryListener = new SummaryGeneratingListener();
        launcher.execute(request.build(), summaryListener);

        return summaryListener.getSummary();
    }
}
