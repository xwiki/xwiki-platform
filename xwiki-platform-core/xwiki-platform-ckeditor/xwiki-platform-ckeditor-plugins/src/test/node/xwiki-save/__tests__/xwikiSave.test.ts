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
import { beforeEach, describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const PLUGIN_SOURCE = readFileSync(
  resolve(import.meta.dirname, "../../../../main/webjar/xwiki-save/plugin.js"),
  "utf-8",
);

const ELEMENT_MODE_NONE = 0;
const ELEMENT_MODE_REPLACE = 1;
const ELEMENT_MODE_INLINE = 3;

type PluginDefinition = {
  updateContentType(editor: unknown): void;
  updateFormFields(fullData?: boolean): boolean;
};

let plugin: PluginDefinition;
let instances: Record<string, unknown>;

function addEditor(name: string, elementMode: number, tagName?: string) {
  const editor = {
    config: {},
    element: tagName && { is: (expected: string) => expected === tagName },
    elementMode,
    isDetached: () => false,
    plugins: { "xwiki-save": {} },
    updateElement: vi.fn(() => true),
  };
  instances[name] = editor;
  return editor;
}

beforeEach(() => {
  instances = {};
  const globals = globalThis as unknown as Record<string, unknown>;
  globals.jQuery = {};
  globals.CKEDITOR = {
    config: {},
    ELEMENT_MODE_NONE,
    ELEMENT_MODE_REPLACE,
    ELEMENT_MODE_INLINE,
    focusManager: { prototype: {} },
    instances,
    plugins: {
      add: (_name: string, definition: PluginDefinition) => {
        plugin = definition;
      },
    },
  };
  // The plugin is not a module: it registers itself on the global CKEDITOR when it's evaluated.
  (0, eval)(PLUGIN_SOURCE);
  plugin.updateContentType = vi.fn();
});

describe("updateFormFields", () => {
  it("updates only the text areas", () => {
    const replaced = addEditor("replaced", ELEMENT_MODE_REPLACE, "textarea");
    const inline = addEditor("inline", ELEMENT_MODE_INLINE, "textarea");
    const inPlace = addEditor("inPlace", ELEMENT_MODE_INLINE, "div");

    expect(plugin.updateFormFields()).toBe(true);

    expect(replaced.updateElement).toHaveBeenCalledOnce();
    expect(inline.updateElement).toHaveBeenCalledOnce();
    expect(inPlace.updateElement).not.toHaveBeenCalled();
  });

  it("supports the editors that have no element", () => {
    // The CKEditor administration creates such an editor in order to load the configuration.
    const editor = addEditor("configuration", ELEMENT_MODE_NONE);

    expect(plugin.updateFormFields()).toBe(true);

    expect(editor.updateElement).not.toHaveBeenCalled();
  });
});
