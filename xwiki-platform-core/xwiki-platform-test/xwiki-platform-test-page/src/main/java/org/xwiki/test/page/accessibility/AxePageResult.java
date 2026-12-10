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

/**
 * The outcome of the axe-core validation of one page, as reported by the Node.js bridge.
 *
 * @param violationCount the number of rules violated by the page; those fail the validation
 * @param violations the readable report of the violations, empty when there is none
 * @param incomplete the readable report of the rules that jsdom could not resolve, empty when there is none;
 *     those never fail the validation
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.10
 * @since 17.10.16
 */
record AxePageResult(int violationCount, String violations, String incomplete)
{
}
