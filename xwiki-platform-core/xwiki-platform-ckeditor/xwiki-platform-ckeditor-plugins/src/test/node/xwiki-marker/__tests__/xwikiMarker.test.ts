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

import { beforeAll, describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const MODULE_PATH = resolve(import.meta.dirname, "../../../../..");

// The markers are moved by the CKEditor HTML parser, so we need the real one. This file is extracted by the Maven build
// from the CKEditor WebJar.
const CKEDITOR_SOURCE = readFileSync(
  resolve(MODULE_PATH, "target/ckeditor/ckeditor.js"),
  "utf-8",
);

const PLUGIN_SOURCE = readFileSync(
  resolve(MODULE_PATH, "src/main/webjar/xwiki-marker/plugin.js"),
  "utf-8",
);

type Node = {
  value?: string;
  attributes: Record<string, string>;
  replaceWith(node: Node): void;
  remove(): void;
  add(node: Node): void;
};

type Fragment = Node & { writeHtml(writer: unknown): void };

type ToHtmlListener = (event: { data: { dataValue: Fragment } }) => void;

type CKEditor = {
  htmlParser: {
    element: new (name: string, attributes: Record<string, string>) => Node;
    basicWriter: new () => { getHtml(): string };
    fragment: {
      fromHtml(html: string, parent: string, fixForBody: string): Fragment;
    };
  };
  plugins: {
    get(name: string): {
      addMarkerHandler(editor: unknown, type: string, handler: unknown): void;
    };
  };
};

let ckeditor: CKEditor;

/**
 * Parses the given HTML like CKEditor does when the content is loaded, and applies a marker handler that replaces the
 * markers with a `macro` element that wraps the marked content.
 *
 * @param html - the HTML to load in the editor
 * @returns the HTML obtained after the markers are handled
 */
function toHtml(html: string): string {
  const listeners: ToHtmlListener[] = [];
  const editor = {
    on: (eventName: string, listener: ToHtmlListener) => {
      if (eventName === "toHtml") {
        listeners.push(listener);
      }
    },
  };
  ckeditor.plugins.get("xwiki-marker").addMarkerHandler(editor, "macro", {
    toHtml: (startComment: Node, content: Node[]) => {
      const wrapper = new ckeditor.htmlParser.element("macro", {});
      startComment.replaceWith(wrapper);
      content.forEach((node) => {
        node.remove();
        wrapper.add(node);
      });
    },
  });

  const dataValue = ckeditor.htmlParser.fragment.fromHtml(html, "body", "p");
  listeners.forEach((listener) => listener({ data: { dataValue } }));
  const writer = new ckeditor.htmlParser.basicWriter();
  dataValue.writeHtml(writer);
  return writer.getHtml().replace(/^<body>|<\/body>$/g, "");
}

function macro(output: string): string {
  return `<!--startmacro:html|-|-->${output}<!--stopmacro-->`;
}

describe("xwiki-marker", () => {
  beforeAll(() => {
    // Evaluate the scripts in the global scope, where CKEditor expects to be loaded.
    (0, eval)(CKEDITOR_SOURCE);
    (0, eval)(PLUGIN_SOURCE);
    ckeditor = (globalThis as unknown as { CKEDITOR: CKEditor }).CKEDITOR;
  });

  it.each([
    {
      name: "inline output",
      html: `${macro("<span>one</span>")}<p>after</p>`,
      expected: "<macro><p><span>one</span></p></macro><p>after</p>",
    },
    {
      name: "text output",
      html: `${macro("one")}<p>after</p>`,
      expected: "<macro><p>one</p></macro><p>after</p>",
    },
    {
      name: "consecutive macros with inline output",
      html: `<p>before</p>${macro("<b>one</b>")}${macro("<i>two</i>")}<p>after</p>`,
      expected:
        "<p>before</p><macro><p><b>one</b></p></macro><macro><p><i>two</i></p></macro><p>after</p>",
    },
    {
      name: "inline output followed by an empty macro",
      html: `${macro("<b>one</b>")}${macro("")}<p>after</p>`,
      expected: "<macro><p><b>one</b></p></macro><macro></macro><p>after</p>",
    },
    {
      name: "block output followed by inline output",
      html: `${macro("<div>one</div>two")}<p>after</p>`,
      expected: "<macro><div>one</div><p>two</p></macro><p>after</p>",
    },
    {
      name: "nested macros with inline output",
      html: `${macro(macro("<b>one</b>"))}<p>after</p>`,
      expected: "<macro><macro><p><b>one</b></p></macro></macro><p>after</p>",
    },
    {
      name: "output that ends with an unclosed paragraph",
      html: `${macro('<p id="one">one')}<p>after</p>`,
      expected: '<macro><p id="one">one</p></macro><p>after</p>',
    },
  ])(
    "keeps the content that follows a macro outside: $name",
    ({ html, expected }) => {
      expect(toHtml(html)).toBe(expected);
    },
  );

  it("doesn't duplicate the attributes of a split paragraph", () => {
    expect(
      toHtml(`<!--startmacro:a--><p id="x">one<!--stopmacro-->two</p>`),
    ).toBe('<macro><p id="x">one</p></macro><p>two</p>');
  });

  it("doesn't split the paragraphs that contain inline macros", () => {
    expect(
      toHtml(
        `${macro("<div>one</div>")}<p id="x">a ${macro("<b>two</b>")} b ${macro("three")} c</p>`,
      ),
    ).toBe(
      '<macro><div>one</div></macro><p id="x">a <macro><b>two</b></macro> b <macro>three</macro> c</p>',
    );
  });

  it("doesn't close the elements opened by a nested macro and closed by another one", () => {
    expect(
      toHtml(
        `${macro(`${macro('<div class="x">')}<p>middle</p>${macro("</div>")}`)}<p>after</p>`,
      ),
    ).toBe(
      '<macro><macro><div class="x"><!--stopmacro--><p>middle</p><macro></macro></div></macro></macro><p>after</p>',
    );
  });
});
