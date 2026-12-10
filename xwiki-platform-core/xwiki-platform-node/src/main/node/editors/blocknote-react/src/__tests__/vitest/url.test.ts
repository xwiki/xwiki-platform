/**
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
// @vitest-environment jsdom

import { isSafeURL } from "../../misc/url";
import { describe, expect, test } from "vitest";

describe("isSafeURL", () => {
  test.each([
    "https://xwiki.org/?id=42",
    "http://xwiki.org",
    "mailto:user@xwiki.org",
    "/xwiki/bin/view/Main/",
    "Page#section",
  ])("accepts %s", (url) => {
    expect(isSafeURL(url)).toBe(true);
  });

  test.each([
    "javascript:alert(1)",
    "JavaScript:alert(1)",
    "javascript://x%0Aalert(1)",
    " javascript:alert(1)",
    "vbscript:msgbox(1)",
  ])("rejects %s", (url) => {
    expect(isSafeURL(url)).toBe(false);
  });
});
