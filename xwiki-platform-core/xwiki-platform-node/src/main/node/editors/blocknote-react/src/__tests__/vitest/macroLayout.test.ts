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
  MacroLayoutStore,
  computeMacroLayout,
} from "../../features/macros/macroLayout";
import { describe, expect, test, vi } from "vitest";
import type { OutputNode } from "../../features/macros/macroOutput";

const call = { name: "box", parameters: { title: null }, content: null };

function node(type: string, ...children: OutputNode[]): OutputNode {
  return { type, children };
}

function marker(name?: string): OutputNode {
  return name === undefined
    ? { type: "xwikiEditable" }
    : { type: "xwikiEditable", name };
}

describe("computeMacroLayout", () => {
  // eslint-disable-next-line max-statements
  test("gives each editable area its child of the common ancestor, with the read-only children before it", () => {
    const icon = node("image");
    const header = node("xwikiGroup", marker("title"));
    const separator = node("paragraph");
    const contentMarker = marker();
    const footer = node("paragraph");
    const box = node(
      "xwikiGroup",
      icon,
      header,
      separator,
      contentMarker,
      footer,
    );

    const layout = computeMacroLayout([box], call, [
      // The editable areas are not in the order of their markers.
      { id: "content", name: "" },
      { id: "title", name: "Title" },
    ]);

    // The macro block draws the box, with the editable areas instead of the header, and without the children drawn by
    // the editable areas.
    expect(layout.slotAt).toBe(header);
    expect(layout.drawnByAreas).toEqual([separator, contentMarker]);
    expect(layout.areas.get("title")).toEqual({
      nodes: [header],
      marker: (header as { children: OutputNode[] }).children[0],
      call,
    });
    expect(layout.areas.get("content")).toEqual({
      nodes: [separator, contentMarker],
      marker: contentMarker,
      call,
    });
  });

  test("draws the editable areas after the output when the output doesn't have their marker", () => {
    // The title and the content share their child of the common ancestor.
    const output = [
      node("xwikiGroup", node("xwikiGroup", marker("title"), marker())),
      node("xwikiGroup", marker("footer")),
    ];

    const layout = computeMacroLayout(output, call, [
      { id: "title", name: "title" },
      { id: "content", name: "" },
    ]);

    expect(layout.slotAt).toBeUndefined();
    expect(layout.drawnByAreas).toEqual([]);
    expect(layout.areas.size).toBe(0);
    expect(computeMacroLayout([], call, [{ id: "a", name: "" }])).toEqual({
      drawnByAreas: [],
      areas: new Map(),
    });
  });

  test("places only the first editable area of a parameter", () => {
    const contentMarker = marker();
    const layout = computeMacroLayout([contentMarker], call, [
      { id: "first", name: "" },
      { id: "second", name: "" },
    ]);

    expect([...layout.areas.keys()]).toEqual(["first"]);
    expect(layout.slotAt).toBe(contentMarker);
  });
});

describe("MacroLayoutStore", () => {
  // eslint-disable-next-line max-statements
  test("notifies the editable areas whose layout changes", () => {
    const store = new MacroLayoutStore();
    const listener = vi.fn();
    const stop = store.subscribe("a1", listener);
    const layout = { nodes: [], marker: marker(), call };

    store.publish("m1", new Map([["a1", layout]]));

    expect(store.get("a1")).toBe(layout);
    expect(listener).toHaveBeenCalledTimes(1);

    // The editable area is removed, or the macro block is destroyed.
    store.publish("m1", new Map());

    expect(store.get("a1")).toBeUndefined();
    expect(listener).toHaveBeenCalledTimes(2);

    stop();
    store.publish("m1", new Map([["a1", layout]]));
    expect(listener).toHaveBeenCalledTimes(2);
  });
});
