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
  UnsupportedContentError,
  XWikiOfficeImporter,
} from "./XWikiOfficeImporter";
import { temporaryUploadsName } from "../attachments/temporaryUploads";
import { XWikiBlockNoteIterator } from "../blocknote/XWikiBlockNoteIterator";
import { XWikiBlockNoteProcessor } from "../blocknote/XWikiBlockNoteProcessor";
import { toCristalEntityReference } from "@xwiki/platform-model-xwiki";
import { EntityType, Model } from "@xwiki/platform-xwiki-model-api";
import { beforeEach, describe, expect, it, vi } from "vitest";
// Import for the side effect of registering the global define / requirejs used to load the shared office importer.
import "../../testUtils";

const IMPORTED_BLOCKS = [{ id: "imported", type: "heading" }];

function paragraph(id, text) {
  return {
    id,
    type: "paragraph",
    content: text ? [{ type: "text", text }] : [],
    children: [],
  };
}

function withChildren(blocks) {
  return blocks.map((block) => ({
    ...block,
    children: withChildren(block.children ?? []),
  }));
}

function image(name) {
  return {
    type: "image",
    props: { xwikiReference: { type: "attach", reference: name } },
  };
}

function attachmentName(url) {
  return decodeURIComponent(url.match(/attachments\/([^/]+)/)[1]);
}

/**
 * @param attachmentVersions - the number of versions of each attachment of the source document, by name
 * @returns a fetch stub answering the attachment history and delete requests of the REST API
 */
function attachmentsRestAPI(attachmentVersions) {
  return vi.fn(async (url, options) => {
    if (options?.method === "DELETE") {
      return { ok: true, status: 204 };
    }
    const name = attachmentName(url);
    const versions = attachmentVersions[name];
    return versions
      ? {
          ok: true,
          status: 200,
          json: async () => ({ attachments: Array(versions).fill({ name }) }),
        }
      : { ok: false, status: 404 };
  });
}

/**
 * Delays each request of the given fetch stub, so that requests sent without waiting for the previous one overlap.
 *
 * @param fetchStub - the fetch stub to wrap
 * @returns the highest number of requests in progress at the same time
 */
function trackConcurrency(fetchStub) {
  const requests = { pending: 0, maxPending: 0 };
  fetchStub.mockImplementation(
    (
      (implementation) =>
      async (...args) => {
        requests.maxPending = Math.max(requests.maxPending, ++requests.pending);
        await new Promise((resolve) => setTimeout(resolve));
        requests.pending--;
        return implementation(...args);
      }
    )(fetchStub.getMockImplementation()),
  );
  return requests;
}

/**
 * @returns the names of the attachments deleted through the REST API
 */
function deletedAttachments() {
  return fetch.mock.calls
    .filter(([, options]) => options?.method === "DELETE")
    .map(([url]) => attachmentName(url));
}

/**
 * Makes the editor reject the converted content, the way it rejects an image inside a link.
 */
function rejectContent(instance) {
  instance.editor.replaceBlocks.mockImplementation(() => {
    throw new TypeError("e.text is undefined");
  });
}

describe("XWikiOfficeImporter", () => {
  let selection,
    selectFile,
    importFile,
    fileUploader,
    temporaryUploads,
    attachmentVersions,
    officeImporter;

  /**
   * @param blocks - the edited content, the caret being in the first block
   * @param sourceDocumentReference - the serialized reference of the source document, if any
   * @param locale - the locale of the edited document translation, if any
   * @returns an editor instance editing the given content
   */
  function editorInstance(blocks, sourceDocumentReference, locale) {
    const reference = sourceDocumentReference
      ? toCristalEntityReference(
          Model.resolve(sourceDocumentReference, EntityType.DOCUMENT),
        )
      : undefined;
    if (reference && locale) {
      reference.locale = locale;
    }
    return {
      editor: {
        document: blocks,
        getTextCursorPosition: () => ({ block: blocks[0] }),
        getBlock: (id) => blocks.find((block) => block.id === id),
        // The editor returns complete blocks, while the test content may omit their children.
        replaceBlocks: vi.fn((_removed, inserted) => ({
          insertedBlocks: withChildren(inserted),
        })),
        insertBlocks: vi.fn((inserted) => withChildren(inserted)),
        setTextCursorPosition: vi.fn(),
        focus: vi.fn(),
      },
      serviceContainer: {
        get: (name) =>
          name === temporaryUploadsName ? temporaryUploads : fileUploader,
        isBound: (name) => name === temporaryUploadsName,
      },
      options: { sourceDocumentReference: reference },
    };
  }

  beforeEach(() => {
    selection = {
      files: [new File(["content"], "report.docx")],
      filterStyles: true,
      useOfficeViewer: false,
    };
    selectFile = vi.fn(async () => selection);
    importFile = vi.fn(async () => JSON.stringify(IMPORTED_BLOCKS));
    global.define("xwiki-wysiwyg-office-importer", () => ({
      selectFile,
      importFile,
    }));
    fileUploader = {
      upload: vi.fn(async (_instance, file) => ({ name: file.name })),
    };
    temporaryUploads = { add: vi.fn(), remove: vi.fn(() => false) };

    global.XWiki = {
      currentDocument: {
        documentReference: Model.resolve(
          "wiki:Space.Page",
          EntityType.DOCUMENT,
        ),
      },
      Document: class {
        getRestURL(entity) {
          return `/rest/page/${entity}`;
        }
      },
    };

    attachmentVersions = { "report.docx": 1 };
    global.fetch = attachmentsRestAPI(attachmentVersions);

    // The real processor, which moves the XWiki properties of the loaded nodes to their metadata.
    officeImporter = new XWikiOfficeImporter(
      new XWikiBlockNoteProcessor(new XWikiBlockNoteIterator()),
      new XWikiBlockNoteIterator(),
    );
  });

  it("converts the uploaded file to BlockNote syntax, on the document translation it is attached to", async () => {
    const instance = editorInstance(
      [paragraph("p1")],
      "wiki:Space.Other",
      "fr",
    );

    const fileName = await officeImporter.import(instance);

    expect(fileName).toBe("report.docx");
    const documentReference = selectFile.mock.calls[0][0].documentReference;
    expect(Model.serialize(documentReference)).toBe("wiki:Space.Other");
    expect(documentReference.locale).toBe("fr");
    expect(fileUploader.upload).toHaveBeenCalledWith(
      instance,
      selection.files[0],
    );
    expect(importFile).toHaveBeenCalledWith({
      documentReference,
      fileName: "report.docx",
      filterStyles: true,
      useOfficeViewer: false,
      outputSyntax: "blocknote",
      outputSyntaxVersion: "1.0",
    });
  });

  it("imports into the current document when the editor has no source document", async () => {
    await officeImporter.import(editorInstance([paragraph("p1")]));

    expect(selectFile).toHaveBeenCalledWith({
      documentReference: XWiki.currentDocument.documentReference,
    });
  });

  it("asks the importer for the name the upload gave the file", async () => {
    fileUploader.upload.mockResolvedValue({ name: "report-1.docx" });

    await officeImporter.import(editorInstance([paragraph("p1")]));

    expect(importFile.mock.calls[0][0].fileName).toBe("report-1.docx");
  });

  describe("insertion", () => {
    it("replaces the empty paragraph holding the caret", async () => {
      const target = paragraph("p1");
      const instance = editorInstance([target, paragraph("p2", "next")]);

      await officeImporter.import(instance);

      expect(instance.editor.replaceBlocks).toHaveBeenCalledWith(
        [target],
        IMPORTED_BLOCKS,
      );
      expect(instance.editor.insertBlocks).not.toHaveBeenCalled();
    });

    it("inserts after the block holding the caret when it has content", async () => {
      const target = paragraph("p1", "text");
      const instance = editorInstance([target]);

      await officeImporter.import(instance);

      expect(instance.editor.insertBlocks).toHaveBeenCalledWith(
        IMPORTED_BLOCKS,
        target,
        "after",
      );
    });

    it("puts the caret at the end of the imported content and focuses the editor", async () => {
      importFile.mockResolvedValue(
        JSON.stringify([
          { id: "heading", type: "heading" },
          {
            id: "list",
            type: "bulletListItem",
            children: [
              { id: "item1", type: "bulletListItem" },
              { id: "item2", type: "bulletListItem" },
            ],
          },
        ]),
      );
      const instance = editorInstance([paragraph("p1", "text")]);

      await officeImporter.import(instance);

      expect(instance.editor.setTextCursorPosition).toHaveBeenCalledWith(
        expect.objectContaining({ id: "item2" }),
        "end",
      );
      expect(instance.editor.focus).toHaveBeenCalled();
    });
  });

  describe("failures", () => {
    it("does nothing when the user cancels", async () => {
      selectFile.mockRejectedValue(undefined);
      const onImportStart = vi.fn();
      const instance = editorInstance([paragraph("p1")]);

      const fileName = await officeImporter.import(instance, onImportStart);

      expect(fileName).toBeUndefined();
      expect(onImportStart).not.toHaveBeenCalled();
      expect(fileUploader.upload).not.toHaveBeenCalled();
      expect(instance.editor.replaceBlocks).not.toHaveBeenCalled();
    });

    it("fails with a dedicated error when the editor can't hold the converted content", async () => {
      const instance = editorInstance([paragraph("p1")]);
      const cause = new TypeError("e.text is undefined");
      instance.editor.replaceBlocks.mockImplementation(() => {
        throw cause;
      });

      const result = officeImporter.import(instance);

      await expect(result).rejects.toThrow(UnsupportedContentError);
      await expect(result).rejects.toMatchObject({ cause });
      expect(instance.editor.setTextCursorPosition).not.toHaveBeenCalled();
    });

    it("fails without changing the content when the upload fails", async () => {
      fileUploader.upload.mockRejectedValue(new Error("upload failed"));
      const instance = editorInstance([paragraph("p1")]);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        "upload failed",
      );
      expect(importFile).not.toHaveBeenCalled();
      expect(instance.editor.replaceBlocks).not.toHaveBeenCalled();
    });
  });

  describe("cleanup after a failure", () => {
    it("removes the office file and the images that the import attached", async () => {
      importFile.mockResolvedValue(
        JSON.stringify([
          image("report_1.png"),
          {
            type: "paragraph",
            content: [
              {
                type: "link",
                href: "https://www.xwiki.org",
                content: [image("report_2.gif")],
              },
            ],
          },
          // Not attached by the import: it's on another document.
          image("Space.Other@logo.png"),
        ]),
      );
      attachmentVersions["report_1.png"] = 1;
      attachmentVersions["report_2.gif"] = 1;
      const instance = editorInstance([paragraph("p1")]);
      rejectContent(instance);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        UnsupportedContentError,
      );
      expect(deletedAttachments().sort()).toEqual([
        "report.docx",
        "report_1.png",
        "report_2.gif",
      ]);
    });

    it("removes the attachments one at a time", async () => {
      importFile.mockResolvedValue(
        JSON.stringify([image("report_1.png"), image("report_2.gif")]),
      );
      attachmentVersions["report_1.png"] = 1;
      attachmentVersions["report_2.gif"] = 1;
      const requests = trackConcurrency(fetch);
      const instance = editorInstance([paragraph("p1")]);
      rejectContent(instance);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        UnsupportedContentError,
      );
      expect(deletedAttachments()).toHaveLength(3);
      expect(requests.maxPending).toBe(1);
    });

    it("keeps the attachments that the import only overwrote", async () => {
      importFile.mockResolvedValue(JSON.stringify([image("report_1.png")]));
      attachmentVersions["report.docx"] = 2;
      attachmentVersions["report_1.png"] = 3;
      const instance = editorInstance([paragraph("p1")]);
      rejectContent(instance);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        UnsupportedContentError,
      );
      expect(deletedAttachments()).toEqual([]);
    });

    it("leaves the attachments alone when the conversion fails", async () => {
      importFile.mockRejectedValue(new Error("conversion failed"));

      await expect(
        officeImporter.import(editorInstance([paragraph("p1")])),
      ).rejects.toThrow("conversion failed");
      expect(fetch).not.toHaveBeenCalled();
      expect(temporaryUploads.remove).not.toHaveBeenCalled();
    });

    it("leaves the attachments alone when the content is inserted but a later step fails", async () => {
      const instance = editorInstance([paragraph("p1")]);
      instance.editor.focus.mockImplementation(() => {
        throw new Error("focus failed");
      });

      await expect(officeImporter.import(instance)).rejects.toThrow(
        "focus failed",
      );
      expect(fetch).not.toHaveBeenCalled();
    });

    it("forgets the office file uploaded to the temporary store, and keeps the attachment with the same name", async () => {
      // The temporary upload keeps its name, so this single version attachment existed before the import.
      temporaryUploads.remove.mockReturnValue(true);
      importFile.mockResolvedValue(JSON.stringify([image("report_1.png")]));
      attachmentVersions["report_1.png"] = 1;
      const instance = editorInstance([paragraph("p1")]);
      rejectContent(instance);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        UnsupportedContentError,
      );
      expect(temporaryUploads.remove).toHaveBeenCalledWith("report.docx");
      // The server attaches the extracted images directly, whatever the upload.
      expect(deletedAttachments()).toEqual(["report_1.png"]);
    });

    it("still reports why the import failed when the cleanup fails", async () => {
      const consoleError = vi
        .spyOn(console, "error")
        .mockImplementation(() => {});
      fetch.mockRejectedValue(new TypeError("NetworkError"));
      const instance = editorInstance([paragraph("p1")]);
      rejectContent(instance);

      await expect(officeImporter.import(instance)).rejects.toThrow(
        UnsupportedContentError,
      );
      expect(consoleError).toHaveBeenCalledWith(
        "Failed to remove a file attached by the office import.",
        expect.any(TypeError),
      );
      consoleError.mockRestore();
    });

    it("leaves the attachments alone when the import succeeds", async () => {
      await officeImporter.import(editorInstance([paragraph("p1")]));

      expect(fetch).not.toHaveBeenCalled();
      expect(temporaryUploads.remove).not.toHaveBeenCalled();
    });
  });
});
