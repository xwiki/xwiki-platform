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
import jquery from "jquery";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import type { RequireJSMock } from "@xwiki/platform-test-requirejs";

function readSource(path: string): string {
  return readFileSync(
    resolve(import.meta.dirname, "../../../../main/webjar", path),
    "utf-8",
  );
}

const MODAL_SOURCE = readSource("modal/modal.js");
const OFFICE_IMPORTER_SOURCE = readSource("office/officeImporter.js");

const FORM_HTML = `
  <input type="file" name="filePath" />
  <input type="checkbox" name="filterStyles" checked />
  <input type="checkbox" name="useOfficeViewer" />
`;

const IMPORT_TARGET = {
  documentReference: { name: "WebHome" },
  locale: "fr",
};

const IMPORTER_URL =
  "/get/WebHome?sheet=XWiki.WYSIWYG.OfficeImporter&language=fr";

type Settled = JQuery.Promise<unknown>;

type OfficeImporter = {
  selectFile(input: unknown): Settled;
  importFile(input: unknown): Settled;
};

type Globals = Record<string, unknown>;

const globals = globalThis as unknown as Globals;

const translations = { get: (key: string) => key };

let requirejs: RequireJSMock;
let officeImporter: OfficeImporter;

function loadOfficeImporter(): void {
  globals.XWiki = {
    Document: class {
      constructor(private readonly reference: { name: string }) {}

      getURL(action: string, query: string): string {
        return `/${action}/${this.reference.name}?${query}`;
      }
    },
  };
  // Bootstrap is not loaded: showing the modal only fires the event the importer listens to, and hiding it fires the
  // event the modal step settles its promise on.
  jquery.fn.modal = function (this: JQuery, action?: string) {
    return this.trigger(
      action === "hide" ? "hidden.bs.modal" : "show.bs.modal",
    );
  } as typeof jquery.fn.modal;
  requirejs = mockRequireJS({
    jquery,
    bootstrap: {},
    "xwiki-l10n!xwiki-wysiwyg-modal-translation-keys": translations,
    "xwiki-icon!xwiki-wysiwyg-modal-icons": {
      cross: { render: () => document.createElement("span") },
    },
    "xwiki-l10n!xwiki-wysiwyg-office-importer-translation-keys": translations,
  });
  // Evaluate the scripts in the global scope, where the RequireJS mock is installed.
  (0, eval)(MODAL_SOURCE);
  (0, eval)(OFFICE_IMPORTER_SOURCE);
  globals.require(
    ["xwiki-wysiwyg-office-importer"],
    (module: OfficeImporter) => {
      officeImporter = module;
    },
  );
}

function mockGet(...responses: Settled[]) {
  const get = vi.spyOn(jquery, "get");
  for (const response of responses) {
    get.mockReturnValueOnce(response as JQuery.jqXHR);
  }
  return get;
}

function modal(): JQuery {
  return jquery(".office-importer-modal");
}

function selectTestFile(): File {
  const file = new File(["content"], "test.docx");
  const input = modal().find('input[name="filePath"]');
  // A file input value can't be set programmatically.
  Object.defineProperty(input[0], "files", { value: [file] });
  return file;
}

function submit(): void {
  modal().find(".modal-footer .btn-primary").trigger("click");
}

function cancel(): void {
  modal().modal("hide");
}

describe("xwiki-wysiwyg-office-importer", () => {
  beforeEach(loadOfficeImporter);

  afterEach(() => {
    vi.restoreAllMocks();
    requirejs.restore();
    delete globals.XWiki;
    delete jquery.fn.modal;
    document.body.innerHTML = "";
  });

  describe("selectFile", () => {
    it("loads the form of the target document translation and resolves with the selected options", () => {
      const get = mockGet(jquery.Deferred().resolve(FORM_HTML).promise());
      const done = vi.fn();

      officeImporter.selectFile(IMPORT_TARGET).done(done);
      const file = selectTestFile();
      submit();

      expect(get).toHaveBeenCalledWith(IMPORTER_URL);
      expect(modal().find(".modal-title").text()).toBe("title");
      expect(done).toHaveBeenCalledWith({
        files: [file],
        filterStyles: true,
        useOfficeViewer: false,
      });
    });

    it("stays open when submitted without a file", () => {
      mockGet(jquery.Deferred().resolve(FORM_HTML).promise());
      const done = vi.fn();
      const fail = vi.fn();

      officeImporter.selectFile(IMPORT_TARGET).done(done).fail(fail);
      submit();

      expect(done).not.toHaveBeenCalled();
      expect(fail).not.toHaveBeenCalled();
    });

    it("rejects when the user cancels", () => {
      mockGet(jquery.Deferred().resolve(FORM_HTML).promise());
      const done = vi.fn();
      const fail = vi.fn();

      officeImporter.selectFile(IMPORT_TARGET).done(done).fail(fail);
      cancel();

      expect(done).not.toHaveBeenCalled();
      expect(fail).toHaveBeenCalled();
    });

    it("reuses the loaded form when reopened", () => {
      const get = mockGet(jquery.Deferred().resolve(FORM_HTML).promise());
      officeImporter.selectFile(IMPORT_TARGET);
      cancel();
      const done = vi.fn();

      officeImporter.selectFile(IMPORT_TARGET).done(done);
      selectTestFile();
      submit();

      expect(get).toHaveBeenCalledTimes(1);
      expect(modal()).toHaveLength(1);
      expect(done).toHaveBeenCalled();
    });

    it("shows an error when the form fails to load", () => {
      mockGet(jquery.Deferred().reject().promise());

      officeImporter.selectFile(IMPORT_TARGET);

      const body = modal().find(".modal-body");
      expect(body.find(".errormessage").text()).toBe("failedToLoadForm");
      expect(body.hasClass("loading")).toBe(false);
    });
  });

  describe("importFile", () => {
    const fileOptions = {
      fileName: "test.docx",
      filterStyles: true,
      useOfficeViewer: false,
    };

    it("converts to the default syntax when no output syntax is given", () => {
      const get = mockGet(jquery.Deferred().resolve("<p/>").promise());
      const done = vi.fn();

      officeImporter
        .importFile({ ...IMPORT_TARGET, ...fileOptions })
        .done(done);

      expect(get).toHaveBeenCalledWith(IMPORTER_URL, fileOptions);
      expect(done).toHaveBeenCalledWith("<p/>");
    });

    it("sends the output syntax and its version", () => {
      const get = mockGet(jquery.Deferred().resolve("").promise());

      officeImporter.importFile({
        ...IMPORT_TARGET,
        ...fileOptions,
        outputSyntax: "markdown",
        outputSyntaxVersion: "1.2",
      });

      expect(get).toHaveBeenCalledWith(IMPORTER_URL, {
        ...fileOptions,
        outputSyntax: "markdown",
        outputSyntaxVersion: "1.2",
      });
    });

    it("drops the output syntax version when the syntax is missing", () => {
      const get = mockGet(jquery.Deferred().resolve("").promise());

      officeImporter.importFile({
        ...IMPORT_TARGET,
        ...fileOptions,
        outputSyntaxVersion: "1.2",
      });

      expect(get).toHaveBeenCalledWith(IMPORTER_URL, fileOptions);
    });

    it("rejects when the conversion fails", () => {
      mockGet(jquery.Deferred().reject().promise());
      const fail = vi.fn();

      officeImporter
        .importFile({ ...IMPORT_TARGET, ...fileOptions })
        .fail(fail);

      expect(fail).toHaveBeenCalled();
    });
  });
});
