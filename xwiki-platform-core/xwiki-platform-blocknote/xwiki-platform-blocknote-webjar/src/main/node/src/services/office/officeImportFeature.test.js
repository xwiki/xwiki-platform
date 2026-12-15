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
import { createOfficeImportFeature } from "./officeImportFeature";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const LABELS = {
  title: "Import Office File",
  subtext: "Import the content of an office file",
  inProgress: "Importing",
  done: "Imported",
  failed: "Failed",
};

let importer, instance, shown, created;

/**
 * @param options - the options of the editor instance
 * @returns what the feature contributes to the editor instance
 */
function contribute(options = {}) {
  return createOfficeImportFeature(LABELS).contribute({
    options,
    serviceContainer: { get: () => importer },
    getInstance: () => instance,
  });
}

/**
 * Clicks the slash menu item and waits for the import to be over.
 */
async function clickItem() {
  contribute().slashMenuItems()[0].onItemClick();
  await vi.waitFor(() => expect(importer.import).toHaveBeenCalled());
  // The import result is handled once the promise returned by the importer settles.
  await new Promise((resolve) => setTimeout(resolve));
}

/**
 * Replaces the XWiki notifications with fakes that record what is shown.
 */
function mockNotifications() {
  shown = [];
  created = [];
  global.XWiki = {
    widgets: {
      Notification: class {
        static show(text, type) {
          const notification = { text, type, replace: vi.fn() };
          shown.push(notification);
          return notification;
        }

        constructor(text, type) {
          this.text = text;
          this.type = type;
          created.push(this);
        }
      },
    },
  };
}

describe("createOfficeImportFeature", () => {
  beforeEach(() => {
    instance = {
      editor: { dictionary: { slash_menu: { emoji: { group: "Others" } } } },
    };
    importer = { import: vi.fn() };
    mockNotifications();
    vi.spyOn(console, "error").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("contributes nothing when the user can't attach files", () => {
    expect(contribute({ upload: false })).toBeUndefined();
  });

  it("adds an item to the Others group of the slash menu", () => {
    expect(contribute().slashMenuItems()).toMatchObject([
      { title: LABELS.title, subtext: LABELS.subtext, group: "Others" },
    ]);
  });

  it("replaces the progress notification once the content is imported", async () => {
    importer.import.mockImplementation(async (_instance, onImportStart) => {
      onImportStart("report.docx");
      return "report.docx";
    });

    await clickItem();

    expect(importer.import).toHaveBeenCalledWith(
      instance,
      expect.any(Function),
    );
    expect(shown).toMatchObject([
      { text: LABELS.inProgress, type: "inprogress" },
    ]);
    expect(shown[0].replace).toHaveBeenCalledWith(
      expect.objectContaining({ text: LABELS.done, type: "done" }),
    );
  });

  it("shows nothing when the user cancels", async () => {
    importer.import.mockResolvedValue(undefined);

    await clickItem();

    expect(shown).toEqual([]);
    expect(created).toEqual([]);
  });

  it("replaces the progress notification when the import fails", async () => {
    importer.import.mockImplementation(async (_instance, onImportStart) => {
      onImportStart("report.docx");
      throw new Error("conversion failed");
    });

    await clickItem();

    expect(created).toMatchObject([{ text: LABELS.failed, type: "error" }]);
    expect(shown[0].replace).toHaveBeenCalledWith(created[0]);
  });

  it("shows the failure when the import fails before it starts", async () => {
    importer.import.mockRejectedValue(new Error("module not found"));

    await clickItem();

    // The failure notification shows itself, since there is no progress notification to replace.
    expect(shown).toEqual([]);
    expect(created).toMatchObject([{ text: LABELS.failed, type: "error" }]);
  });
});
