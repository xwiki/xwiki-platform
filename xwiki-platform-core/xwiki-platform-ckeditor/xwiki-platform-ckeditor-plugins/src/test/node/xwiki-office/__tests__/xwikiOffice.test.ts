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

import { mockRequireJS } from "@xwiki/platform-test-requirejs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import type { RequireJSMock } from "@xwiki/platform-test-requirejs";

const PLUGIN_SOURCE = readFileSync(
  resolve(
    import.meta.dirname,
    "../../../../main/webjar/xwiki-office/plugin.js",
  ),
  "utf-8",
);

type Command = {
  name?: string;
  exec(editor: unknown): void;
};

type UploadWidget = {
  onUploaded(this: unknown, upload: unknown): void;
};

type PluginDefinition = {
  initOfficeImporter(editor: unknown): void;
};

let requirejs: RequireJSMock;
let restoreGlobals: () => void;
let plugin: PluginDefinition;
let uploadWidget: UploadWidget;

function installGlobals(): () => void {
  const globals = globalThis as unknown as Record<string, unknown>;
  globals.jQuery = {};
  globals.CKEDITOR = {
    config: {},
    plugins: {
      add: (_name: string, definition: PluginDefinition) => {
        plugin = definition;
      },
    },
    fileTools: {
      addUploadWidget: (
        _editor: unknown,
        _name: string,
        definition: UploadWidget,
      ) => {
        uploadWidget = definition;
      },
    },
  };
  return () => {
    delete globals.jQuery;
    delete globals.CKEDITOR;
  };
}

function createEditor() {
  const commands: Record<string, Command> = {};
  const notification = { update: vi.fn() };
  const editor = {
    commands,
    notification,
    config: { "xwiki-office": { enabled: true, importer: "/importer" } },
    localization: { get: (key: string) => key },
    ui: { addButton: vi.fn() },
    addCommand: (name: string, command: Command) => {
      commands[name] = { ...command, name };
    },
    fire: vi.fn(),
    showNotification: vi.fn(() => notification),
    widgets: { del: vi.fn() },
  };
  plugin.initOfficeImporter(editor);
  return editor;
}

describe("xwiki-office", () => {
  beforeEach(() => {
    // No module is registered, so requiring the shared office importer fails as when its bundle fails to load.
    requirejs = mockRequireJS();
    restoreGlobals = installGlobals();
    (0, eval)(PLUGIN_SOURCE);
  });

  afterEach(() => {
    restoreGlobals();
    requirejs.restore();
  });

  it("finishes the toolbar command when the office importer fails to load", () => {
    const editor = createEditor();
    const command = editor.commands.officeImporter;

    command.exec(editor);

    expect(editor.showNotification).toHaveBeenCalledWith(
      "xwiki-office.importer.fail",
      "warning",
    );
    expect(editor.fire).toHaveBeenCalledWith("afterCommandExec", {
      name: "officeImporter",
      command,
    });
  });

  it("removes the upload placeholder when the office importer fails to load", () => {
    const editor = createEditor();
    const widget = {};

    uploadWidget.onUploaded.call(widget, {
      fileName: "test.docx",
      file: { filterStyles: true, useOfficeViewer: false },
    });

    expect(editor.notification.update).toHaveBeenCalledWith({
      message: "xwiki-office.importer.fail",
      type: "warning",
    });
    expect(editor.widgets.del).toHaveBeenCalledWith(widget);
  });
});
