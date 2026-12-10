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

import { applyXWikiParameters } from "../../blocknote/parameters";
import { describe, expect, test } from "vitest";

describe("applyXWikiParameters", () => {
  test("sets the parameters that the HTML sanitizer allows as they are", () => {
    const span = document.createElement("span");

    applyXWikiParameters(span, {
      class: "box",
      style: "color: red",
      title: "Title",
      "data-foo": "bar",
    });

    expect(span.getAttribute("class")).toBe("box");
    expect(span.getAttribute("style")).toBe("color: red");
    expect(span.getAttribute("title")).toBe("Title");
    expect(span.getAttribute("data-foo")).toBe("bar");
  });

  test("sets the parameters that the HTML sanitizer rejects with a prefix", () => {
    const link = document.createElement("a");

    applyXWikiParameters(
      link,
      JSON.stringify({
        onmouseover: "alert(1)",
        href: "javascript:alert(2)",
        class: "link",
      }),
    );

    expect(link.hasAttribute("onmouseover")).toBe(false);
    expect(link.hasAttribute("href")).toBe(false);
    expect(
      link.getAttribute("data-xwiki-translated-attribute-onmouseover"),
    ).toBe("alert(1)");
    expect(link.getAttribute("data-xwiki-translated-attribute-href")).toBe(
      "javascript:alert(2)",
    );
    expect(link.getAttribute("class")).toBe("link");
  });

  test("drops the parameters that the HTML sanitizer rejects even with a prefix", () => {
    const span = document.createElement("span");

    applyXWikiParameters(span, { "xlink:href": "javascript:alert(1)" });

    expect(span.attributes).toHaveLength(0);
  });

  test("ignores invalid attribute names, null values and invalid parameters", () => {
    const span = document.createElement("span");

    applyXWikiParameters(span, { "1st": "a", "a b": "b", title: null });
    applyXWikiParameters(span, "not JSON");
    applyXWikiParameters(span, 42);

    expect(span.attributes).toHaveLength(0);
  });
});
