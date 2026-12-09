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

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import org.apache.commons.lang3.function.FailableSupplier;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.xwiki.test.page.PageTest;

/**
 * The JUnit Jupiter extension behind the {@link WCAG} annotation: collects the pages rendered during a test
 * method for which the validation is active (the method, or its class, is annotated with {@code @WCAG}), then
 * validates them all, deduplicated, at the end of the test. The pages are the ones rendered through
 * {@link PageTest}, and the templates rendered through the template manager. The extension is registered by
 * {@link PageTest} so that every page test can opt in with the annotation alone; it stays inactive without it.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
public class WCAGExtension implements BeforeEachCallback, AfterEachCallback
{
    private boolean enabled;

    private String testMethodName;

    private String[] disabledRules;

    private final Map<String, String> renderedPages = new LinkedHashMap<>();

    /**
     * The number of renderings in progress: only the output of the outermost one is collected.
     */
    private int depth;

    @Override
    public void beforeEach(ExtensionContext context)
    {
        this.enabled = false;
        this.renderedPages.clear();
        this.depth = 0;
        Method testMethod = context.getRequiredTestMethod();
        this.testMethodName = testMethod.getName();
        WCAG wcag = testMethod.getAnnotation(WCAG.class);
        if (wcag == null) {
            wcag = context.getRequiredTestClass().getAnnotation(WCAG.class);
        }
        this.enabled = wcag != null && wcag.enabled();
        this.disabledRules = wcag != null ? wcag.disabledRules() : new String[0];
    }

    @Override
    public void afterEach(ExtensionContext context)
    {
        try {
            if (this.enabled && !this.renderedPages.isEmpty()) {
                WCAGValidator.validate(this.renderedPages, this.testMethodName,
                    new WCAGCustomizer().withDisabledRules(this.disabledRules));
            }
        } finally {
            this.enabled = false;
            this.renderedPages.clear();
        }
    }

    /**
     * @return {@code true} when the pages rendered during the current test are validated
     */
    boolean isEnabled()
    {
        return this.enabled;
    }

    /**
     * Runs a rendering, and records its output for the validation at the end of the current test, unless it
     * happens inside another rendering (e.g. a template rendered by a page): the outermost output contains it
     * already. Rendering the same HTML twice only validates it once, and the first label given to a page wins.
     * Every output is validated as HTML: a test rendering anything else (e.g. JSON) opts out with
     * {@code @WCAG(enabled = false)}.
     *
     * @param label the label identifying the output in the report, usually the reference of the page or the
     *     name of the template
     * @param rendering the rendering to run
     * @param toHTML converts the result of the rendering to HTML, only called when the output is recorded
     * @param <T> the type of the result of the rendering
     * @param <E> the type of the exception thrown by the rendering
     * @return the result of the rendering
     * @throws E when the rendering fails
     */
    public <T, E extends Exception> T collect(String label, FailableSupplier<T, E> rendering,
        Function<T, String> toHTML) throws E
    {
        T result;
        this.depth++;
        try {
            result = rendering.get();
        } finally {
            this.depth--;
        }
        if (this.enabled && this.depth == 0 && result != null) {
            String html = toHTML.apply(result);
            if (html != null) {
                this.renderedPages.putIfAbsent(html, label);
            }
        }
        return result;
    }

    void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    Map<String, String> getRenderedPages()
    {
        return this.renderedPages;
    }
}
