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

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.xwiki.test.page.PageTest;

/**
 * Enables the automatic WCAG validation of the pages rendered during a page test.
 * <p>
 * When a test class (or one of its methods) carries this annotation, every page rendered through
 * {@link PageTest#renderPage} or {@link PageTest#renderHTMLPage}, and every template rendered or executed through
 * the template manager, during the test is collected, and validated at the end of the test with the same engine
 * as {@link PageTest#assertWCAG}: an {@link AssertionError} listing all the violations of all the rendered pages
 * is thrown when any of them is violated. A template rendered by a page or by another template is validated as
 * part of the outermost output only. Every output is validated as HTML: a test method rendering anything else
 * (e.g. JSON) opts out with {@code @WCAG(enabled = false)}; {@link PageTest#renderJSONPage} is never validated.
 * <p>
 * A class annotation applies to the subclasses too, but not to the {@code @Nested} classes, which need their own.
 * <p>
 * See {@link WCAGCustomizer} for the rules taken into account, and {@link PageTest#assertWCAG} for the way to
 * skip the validation when no Node.js executable is available.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
@Documented
@Inherited
@Target({ ElementType.TYPE, ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
public @interface WCAG
{
    /**
     * @return {@code false} to disable the validation, {@code true} otherwise (default). On a method, takes
     *     precedence over the value set on the enclosing class.
     */
    boolean enabled() default true;

    /**
     * @return the ids of the axe-core rules to disable on top of the default ones (see {@link WCAGCustomizer}), for
     *     outputs a rule does not apply to (e.g. escaping fixtures putting markup in identifiers). On a method,
     *     replaces the value set on the enclosing class. Prefer fixing the output or the fixtures over disabling a
     *     rule.
     */
    String[] disabledRules() default {};
}
