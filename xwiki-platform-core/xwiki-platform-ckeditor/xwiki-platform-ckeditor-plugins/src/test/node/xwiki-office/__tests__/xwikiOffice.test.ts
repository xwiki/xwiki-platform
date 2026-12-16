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
  importOfficeFile(editor: unknown, formData: unknown): void;
};

type Settled = {
  done(callback: (value: unknown) => void): Settled;
  fail(callback: () => void): Settled;
  always(callback: () => void): Settled;
};

// Stands for the global XWiki.EntityReference, which the plugin uses to copy the source document reference.
class EntityReference {
  constructor(
    public name: string,
    public type: number,
    public parent?: unknown,
    public locale?: string,
  ) {}
}

const SPACE_REFERENCE = new EntityReference("Space", 1);

const DOCUMENT_REFERENCE = new EntityReference("WebHome", 2, SPACE_REFERENCE);

const IMPORT_TARGET = {
  documentReference: new EntityReference("WebHome", 2, SPACE_REFERENCE, "fr"),
};

// A synchronous stand-in for the jQuery promises returned by the shared office importer.
function settled(resolved: boolean, value?: unknown): Settled {
  const promise: Settled = {
    done: (callback) => {
      if (resolved) {
        callback(value);
      }
      return promise;
    },
    fail: (callback) => {
      if (!resolved) {
        callback();
      }
      return promise;
    },
    always: (callback) => {
      callback();
      return promise;
    },
  };
  return promise;
}

let requirejs: RequireJSMock;
let restoreGlobals: () => void;
let plugin: PluginDefinition;
let uploadWidget: UploadWidget;

function installGlobals(): () => void {
  const globals = globalThis as unknown as Record<string, unknown>;
  globals.jQuery = {};
  globals.XWiki = { EntityReference };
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
    delete globals.XWiki;
    delete globals.CKEDITOR;
  };
}

function createEditor() {
  const commands: Record<string, Command> = {};
  const notification = { update: vi.fn() };
  const editor = {
    commands,
    notification,
    config: {
      "xwiki-office": { enabled: true },
      sourceDocument: { documentReference: DOCUMENT_REFERENCE },
    },
    getContentLocale: () => "fr",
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
    // No module is registered by default, so requiring the shared office importer fails as when its bundle fails
    // to load.
    requirejs = mockRequireJS();
    restoreGlobals = installGlobals();
    (0, eval)(PLUGIN_SOURCE);
  });

  afterEach(() => {
    vi.restoreAllMocks();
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

  it("imports the selected file into the edited document translation", () => {
    const formData = { files: ["test.docx"] };
    const selectFile = vi.fn(() => settled(true, formData));
    requirejs.set("xwiki-wysiwyg-office-importer", { selectFile });
    const importOfficeFile = vi
      .spyOn(plugin, "importOfficeFile")
      .mockImplementation(() => {});
    const editor = createEditor();
    const command = editor.commands.officeImporter;

    command.exec(editor);

    expect(selectFile).toHaveBeenCalledWith(IMPORT_TARGET);
    expect(importOfficeFile).toHaveBeenCalledWith(editor, formData);
    expect(editor.fire).toHaveBeenCalledWith("afterCommandExec", {
      name: "officeImporter",
      command,
    });
  });

  it("leaves the locale of the source document reference unset", () => {
    requirejs.set("xwiki-wysiwyg-office-importer", {
      selectFile: () => settled(false),
    });
    const editor = createEditor();

    editor.commands.officeImporter.exec(editor);

    expect(DOCUMENT_REFERENCE.locale).toBeUndefined();
  });

  it("finishes the toolbar command without importing when the user cancels", () => {
    requirejs.set("xwiki-wysiwyg-office-importer", {
      selectFile: () => settled(false),
    });
    const importOfficeFile = vi.spyOn(plugin, "importOfficeFile");
    const editor = createEditor();
    const command = editor.commands.officeImporter;

    command.exec(editor);

    expect(importOfficeFile).not.toHaveBeenCalled();
    expect(editor.showNotification).not.toHaveBeenCalled();
    expect(editor.fire).toHaveBeenCalledWith("afterCommandExec", {
      name: "officeImporter",
      command,
    });
  });

  it("replaces the upload placeholder with the imported content", () => {
    const importFile = vi.fn(() => settled(true, "<p>imported</p>"));
    requirejs.set("xwiki-wysiwyg-office-importer", { importFile });
    const editor = createEditor();
    const widget = { replaceWith: vi.fn() };

    uploadWidget.onUploaded.call(widget, {
      fileName: "test.docx",
      file: { filterStyles: true, useOfficeViewer: false },
    });

    expect(importFile).toHaveBeenCalledWith({
      ...IMPORT_TARGET,
      fileName: "test.docx",
      filterStyles: true,
      useOfficeViewer: false,
    });
    expect(widget.replaceWith).toHaveBeenCalledWith("<p>imported</p>");
    expect(editor.notification.update).toHaveBeenCalledWith({
      message: "xwiki-office.importer.done",
      type: "success",
    });
  });

  it("removes the upload placeholder when the import fails", () => {
    requirejs.set("xwiki-wysiwyg-office-importer", {
      importFile: () => settled(false),
    });
    const editor = createEditor();
    const widget = { replaceWith: vi.fn() };

    uploadWidget.onUploaded.call(widget, {
      fileName: "test.docx",
      file: { filterStyles: false, useOfficeViewer: true },
    });

    expect(widget.replaceWith).not.toHaveBeenCalled();
    expect(editor.notification.update).toHaveBeenCalledWith({
      message: "xwiki-office.importer.fail",
      type: "warning",
    });
    expect(editor.widgets.del).toHaveBeenCalledWith(widget);
  });
});
