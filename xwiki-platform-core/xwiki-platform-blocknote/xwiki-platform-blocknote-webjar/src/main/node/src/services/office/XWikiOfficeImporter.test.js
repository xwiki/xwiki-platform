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

describe("XWikiOfficeImporter", () => {
  let selection, selectFile, importFile, fileUploader, officeImporter;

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
      serviceContainer: { get: () => fileUploader },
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

    global.XWiki = {
      currentDocument: {
        documentReference: Model.resolve(
          "wiki:Space.Page",
          EntityType.DOCUMENT,
        ),
      },
    };

    const processor = { load: (json) => ({ content: JSON.parse(json) }) };
    officeImporter = new XWikiOfficeImporter(processor);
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
});
