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
import {
  extractInPlaceEditables,
  getEditableParameters,
  getMacroCallWithEditables,
  restoreInPlaceEditables,
} from "../../features/macros/macroEditables";
import { describe, expect, test } from "vitest";
import type { MacroCall } from "../../misc/macroInvocation";

function paragraph(text: string) {
  return { type: "paragraph", content: [{ type: "text", text, styles: {} }] };
}

function marker(name?: string) {
  return name === undefined
    ? { type: "xwikiEditable" }
    : { type: "xwikiEditable", name };
}

function group(...children: unknown[]) {
  return { type: "xwikiGroup", children };
}

/** A macro call with a title, a footer and a content that are block fragments, and a plain text parameter. */
function call(): MacroCall {
  return {
    name: "panel",
    parameters: {
      Title: [paragraph("Title")],
      footer: [paragraph("Footer")],
      cssClass: "note",
    },
    content: [paragraph("Content")],
  };
}

describe("getEditableParameters", () => {
  test("edits in place the markers that are alone in their child of the common ancestor", () => {
    // The markers are in separate children of the box: each can be drawn by its editable area.
    const output = [
      group(
        group({ type: "image" }, marker("title")),
        group(marker()),
        group(marker("footer")),
      ),
    ];

    expect(getEditableParameters(call(), output)).toEqual([
      "Title",
      "",
      "footer",
    ]);
  });

  test("keeps in the macro call the markers that share their child of the common ancestor", () => {
    // The title and the content are in the same header, which would have to be drawn twice.
    const output = [
      group(group(marker("title"), group(marker())), group(marker("footer"))),
    ];

    expect(getEditableParameters(call(), output)).toEqual(["footer"]);
  });

  test("edits in place a single marker, wherever it is", () => {
    const output = [group(group(group(marker())))];

    expect(getEditableParameters(call(), output)).toEqual([""]);
  });

  test("keeps in the macro call the inline markers, the markers of a value that isn't a block fragment, and the values with several markers", () => {
    const output = [
      group(
        { type: "paragraph", content: [marker("title")] },
        group(marker("cssClass")),
        group(marker()),
        group(marker("footer")),
        group(marker("footer")),
      ),
    ];

    expect(getEditableParameters(call(), output)).toEqual([""]);
  });

  test("ignores the markers of the nested macros", () => {
    const output = [
      group(
        {
          type: "xwikiMacroBlock",
          props: { call: {}, output: [marker()] },
        },
        group(marker()),
      ),
    ];

    expect(getEditableParameters(call(), output)).toEqual([""]);
  });

  test("doesn't edit anything in place without markers", () => {
    expect(getEditableParameters(call(), [paragraph("Generated")])).toEqual([]);
    expect(getEditableParameters(call(), undefined)).toEqual([]);
  });
});

describe("extractInPlaceEditables and restoreInPlaceEditables", () => {
  test("move the values edited in place to the editable areas, and back", () => {
    const output = [group(group(marker("title")), group(marker()))];
    const macroNode: Record<string, unknown> = {
      type: "xwikiMacroBlock",
      props: { call: call() },
    };

    extractInPlaceEditables(macroNode, output);

    expect(macroNode).toEqual({
      type: "xwikiMacroBlock",
      props: {
        call: {
          name: "panel",
          parameters: {
            Title: null,
            footer: [paragraph("Footer")],
            cssClass: "note",
          },
          content: null,
        },
      },
      children: [
        {
          type: "xwikiMacroEditable",
          props: { name: "Title" },
          children: [paragraph("Title")],
        },
        {
          type: "xwikiMacroEditable",
          props: { name: "" },
          children: [paragraph("Content")],
        },
      ],
    });

    restoreInPlaceEditables(macroNode);

    expect(macroNode).toEqual({
      type: "xwikiMacroBlock",
      props: { call: call() },
      children: [],
    });
    expect(
      Object.keys((macroNode.props as { call: MacroCall }).call.parameters),
    ).toEqual(["Title", "footer", "cssClass"]);
  });

  test("give an empty paragraph to an editable area for an empty value, saved as an empty value", () => {
    const macroNode: Record<string, unknown> = {
      type: "xwikiMacroBlock",
      props: { call: { name: "info", parameters: {}, content: [] } },
    };

    extractInPlaceEditables(macroNode, [marker()]);

    expect(macroNode.children).toEqual([
      {
        type: "xwikiMacroEditable",
        props: { name: "" },
        children: [{ type: "paragraph" }],
      },
    ]);

    restoreInPlaceEditables(macroNode);

    expect(macroNode.props).toEqual({
      call: { name: "info", parameters: {}, content: [] },
    });
  });

  test("leave the inline macros and the macros without object call untouched", () => {
    const inlineMacro = {
      type: "xwikiInlineMacro",
      props: { call: call() },
    };
    const loadedMacro = {
      type: "xwikiMacroBlock",
      props: { call: JSON.stringify(call()) },
      children: [],
    };

    [inlineMacro, loadedMacro].forEach((node) => {
      const copy = structuredClone(node);
      extractInPlaceEditables(copy, [marker()]);
      restoreInPlaceEditables(copy);
      expect(copy).toEqual(node);
    });
  });
});

describe("getMacroCallWithEditables", () => {
  test("returns the macro call of a macro block with the values of its editable areas", () => {
    const block = {
      props: {
        call: JSON.stringify({
          name: "box",
          parameters: { Title: null, removed: null },
          content: null,
        }),
      },
      children: [
        {
          id: "a1",
          type: "xwikiMacroEditable",
          props: { name: "Title" },
          children: [paragraph("Title")],
        },
        {
          id: "a2",
          type: "xwikiMacroEditable",
          props: { name: "" },
          children: [paragraph("Content")],
        },
      ],
    };

    const macroCall = getMacroCallWithEditables(block);

    expect(macroCall).toEqual({
      name: "box",
      parameters: { Title: [paragraph("Title")], removed: [] },
      content: [paragraph("Content")],
    });
    // The values are copies of the blocks of the editable areas.
    expect(macroCall.content).not.toBe(block.children[1].children);
  });
});
