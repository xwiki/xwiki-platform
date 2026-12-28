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

import CHECK_LIST_SOURCE from "@webapp/resources/uicomponents/checkList/checkList.js?raw";
import { mockRequireJS } from "@xwiki/platform-test-requirejs";
import jquery from "jquery";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import type { RequireJSMock } from "@xwiki/platform-test-requirejs";

const TRANSLATIONS_MODULE = "xwiki-l10n!xwiki-check-list-translations";

const TRANSLATIONS: Record<string, string> = {
  checked: "Checked",
  unchecked: "Not checked",
};

// Two consecutive check lists, the way the XWiki syntax saves a check list whose first item is checked and whose second
// item isn't, followed by a bulleted list.
const CHECK_LISTS_HTML = `
  <ul data-xwiki-list-type="check" data-xwiki-checklist-checked="true"><li>Buy milk</li></ul>
  <ul data-xwiki-list-type="check" data-xwiki-checklist-checked="false">
    <li>Buy bread<ul><li>Whole wheat</li></ul></li>
  </ul>
  <ul><li>Note</li></ul>
`;

let requirejs: RequireJSMock;

/**
 * Load the check list script on a page holding the given content, and wait for it to process the page.
 *
 * @param html - the page content
 */
async function loadPage(html: string): Promise<void> {
  document.body.innerHTML = html;
  // Evaluate the script in the global scope, where the RequireJS mock is installed.
  (0, eval)(CHECK_LIST_SOURCE);
  // The script processes the page when the DOM is ready, and jQuery calls the ready handlers in the order they were
  // registered.
  await new Promise((resolve) => jquery(resolve));
}

describe("Check list", () => {
  beforeEach(() => {
    requirejs = mockRequireJS({
      jquery,
      [TRANSLATIONS_MODULE]: { get: (key: string) => TRANSLATIONS[key] },
    });
  });

  afterEach(() => {
    jquery(document).off("xwiki:dom:updated");
    requirejs.restore();
    document.body.innerHTML = "";
  });

  it("announces the state of the check list items", async () => {
    await loadPage(CHECK_LISTS_HTML);

    const items = document.querySelectorAll("li");
    expect(items[0].firstElementChild!.outerHTML).toBe(
      '<span class="xwiki-check-list-item-state" role="img" aria-label="Checked"></span>',
    );
    expect(items[1].firstElementChild!.getAttribute("aria-label")).toBe(
      "Not checked",
    );
    // Nested lists and bulleted lists are not check lists.
    expect(items[2].querySelector("[role='img']")).toBeNull();
    expect(items[3].querySelector("[role='img']")).toBeNull();
  });

  it("leaves the text content unchanged", async () => {
    document.body.innerHTML = CHECK_LISTS_HTML;
    const textContent = document.body.textContent;

    await loadPage(CHECK_LISTS_HTML);

    expect(document.body.textContent).toBe(textContent);
  });

  it("ignores the check lists from editable content", async () => {
    await loadPage(`<div contenteditable="true">${CHECK_LISTS_HTML}</div>`);

    expect(document.querySelector("[role='img']")).toBeNull();
  });

  it("announces the state of the check list items added later, only once", async () => {
    await loadPage("<div id='content'></div>");
    const content = document.getElementById("content")!;
    content.innerHTML = CHECK_LISTS_HTML;

    jquery(document).trigger("xwiki:dom:updated", { elements: [content] });
    jquery(document).trigger("xwiki:dom:updated", {
      elements: [document.body],
    });

    expect(
      Array.from(document.querySelectorAll("[role='img']"), (state) =>
        state.getAttribute("aria-label"),
      ),
    ).toEqual(["Checked", "Not checked"]);
  });

  it("doesn't load the translations when there are no check lists", async () => {
    requirejs.restore();
    requirejs = mockRequireJS({ jquery });

    // Loading the translations would fail because they are not registered.
    await loadPage("<ul><li>Note</li></ul>");
    jquery(document).trigger("xwiki:dom:updated", {
      elements: [document.body],
    });

    expect(document.querySelector("[role='img']")).toBeNull();
  });
});
