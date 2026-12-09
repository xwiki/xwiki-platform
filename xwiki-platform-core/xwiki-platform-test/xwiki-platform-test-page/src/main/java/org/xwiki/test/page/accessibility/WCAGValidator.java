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

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the WCAG validation through the axe-core Node.js bridge, and turns its outcome into test failures.
 * Violations fail the validation with an aggregated readable report, which also lists the incomplete checks;
 * incomplete checks alone never fail, and are only logged at debug level.
 * <p>
 * When the bridge cannot run (e.g. no Node.js executable found, see {@link AxeBridgeEnvironment}), the validation
 * fails. Setting the {@code xwiki.testPage.wcag.skip} system property to {@code true} skips all the validations
 * instead.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
public final class WCAGValidator
{
    private static final Logger LOGGER = LoggerFactory.getLogger(WCAGValidator.class);

    private static final String SKIP_PROPERTY = "xwiki.testPage.wcag.skip";

    private static final String SEPARATOR = "__________";

    private WCAGValidator()
    {
        // Utility class: never instantiated.
    }

    /**
     * Validates one rendered page with the passed customization.
     *
     * @param pageHTML the rendered page to validate
     * @param customizer the configuration of the validation
     */
    public static void validate(String pageHTML, WCAGCustomizer customizer)
    {
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put(pageHTML, customizer.getPageLabel() != null ? customizer.getPageLabel() : "page");
        validate(pages, null, customizer);
    }

    /**
     * Validates several rendered pages, all with the default configuration.
     *
     * @param pages the pages to validate, as rendered HTML mapped to the label identifying each page in the
     *     report
     * @param testMethodName the name of the test method the validation happens in, or {@code null} when
     *     unknown
     */
    static void validate(Map<String, String> pages, String testMethodName)
    {
        validate(pages, testMethodName, new WCAGCustomizer());
    }

    private static void validate(Map<String, String> pages, String testMethodName, WCAGCustomizer customizer)
    {
        if (Boolean.getBoolean(SKIP_PROPERTY)) {
            return;
        }

        AxeBridge bridge;
        try {
            bridge = AxeBridge.getInstance();
        } catch (IOException e) {
            throw new IllegalStateException(String.format("The axe-core Node.js bridge of the WCAG validation "
                + "cannot run: [%s]. Set -D%s=true to skip the WCAG validations.", e.getMessage(), SKIP_PROPERTY),
                e);
        }

        Map<String, AxePageResult> results = new LinkedHashMap<>();
        for (String page : pages.keySet()) {
            try {
                results.put(page, bridge.analyze(page, pages.get(page), customizer.getTags(),
                    customizer.getDisabledRules()));
            } catch (IOException e) {
                throw new IllegalStateException("Failed to run the axe-core Node.js bridge", e);
            }
        }

        StringBuilder incomplete = new StringBuilder();
        results.values().forEach(result -> incomplete.append(result.incomplete()));
        if (results.values().stream().anyMatch(result -> result.violationCount() > 0)) {
            throw new AssertionError(buildFailureReport(results, testMethodName, incomplete.toString()));
        }
        if (!incomplete.isEmpty()) {
            LOGGER.debug("Incomplete WCAG checks (reported for information, they never fail the validation):\n{}",
                incomplete);
        }
    }

    private static String buildFailureReport(Map<String, AxePageResult> results, String testMethodName,
        String incomplete)
    {
        StringBuilder report = new StringBuilder();
        if (testMethodName != null) {
            report.append(String.format("WCAG validation of the pages rendered during the test method [%s] "
                + "failed.%n", testMethodName));
        }
        for (AxePageResult result : results.values()) {
            if (result.violationCount() > 0) {
                report.append(SEPARATOR).append(System.lineSeparator()).append(result.violations());
            }
        }
        if (!incomplete.isEmpty()) {
            report.append(SEPARATOR).append(System.lineSeparator())
                .append("Incomplete checks (for information, they never fail the validation):")
                .append(System.lineSeparator()).append(incomplete);
        }
        return report.toString().trim();
    }
}
