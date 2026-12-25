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
import { getTemporaryUploads } from "../attachments/temporaryUploads";
import { BLOCKNOTE_SYNTAX } from "../blocknote/syntax";
import {
  XWIKI_REFERENCE,
  blockNoteIteratorName,
  blockNoteProcessorName,
  fileUploaderName,
  getBlockMetadata,
} from "@xwiki/platform-editors-blocknote-react";
import { toXWikiEntityReference } from "@xwiki/platform-model-xwiki";
import {
  EntityReference,
  EntityType,
  Model,
} from "@xwiki/platform-xwiki-model-api";
import { loadById } from "@xwiki/platform-xwiki-utils";
import { Container, inject, injectable, named } from "inversify";
import type {
  BlockNoteIterator,
  BlockNoteProcessor,
  BlockType,
  EditorInstance,
  FileUploader,
} from "@xwiki/platform-editors-blocknote-react";
import type { ResourceReference } from "@xwiki/platform-rendering-api";
import type { LegacyXWikiDocument } from "@xwiki/platform-xwiki-utils";

/**
 * The choices made in the office import modal.
 */
type OfficeImportSelection = {
  files: FileList;
  filterStyles: boolean;
  useOfficeViewer: boolean;
};

/**
 * The office importer module provided by xwiki-platform-wysiwyg-webjar.
 */
type XWikiWYSIWYGOfficeImporter = {
  selectFile(input: {
    documentReference: EntityReference;
  }): PromiseLike<OfficeImportSelection>;
  importFile(input: {
    documentReference: EntityReference;
    fileName: string;
    filterStyles: boolean;
    useOfficeViewer: boolean;
    outputSyntax: string;
    outputSyntaxVersion: string;
  }): PromiseLike<string>;
};

const officeImporterName = "OfficeImporter";

/**
 * Thrown when the editor can't hold the converted content of the office file, e.g. an image inside a link.
 *
 * @since 19.0.0RC1
 * @since 18.10.2
 */
class UnsupportedContentError extends Error {
  constructor(options?: ErrorOptions) {
    super("The editor can't hold the content of the office file.", options);
    this.name = "UnsupportedContentError";
  }
}

/**
 * Imports the content of an office file into the edited content, using the office import modal and service shared by
 * the WYSIWYG editors. The office file is attached to the source document of the edited content, the same way the
 * pasted and dropped files are, and converted to BlockNote syntax.
 *
 * @since 19.0.0RC1
 * @since 18.10.2
 */
@injectable("Singleton")
class XWikiOfficeImporter {
  public static bind(container: Container): void {
    container
      .bind<XWikiOfficeImporter>(officeImporterName)
      .to(XWikiOfficeImporter)
      .inSingletonScope();
  }

  constructor(
    @inject(blockNoteProcessorName)
    @named("XWiki")
    private readonly processor: BlockNoteProcessor,
    @inject(blockNoteIteratorName)
    private readonly iterator: BlockNoteIterator,
  ) {}

  /**
   * Lets the user choose an office file and inserts its content after the block holding the caret, or in its place when
   * that block is an empty paragraph. The caret is then moved to the end of the inserted content.
   *
   * @param instance - the editor instance where the content is imported
   * @param onImportStart - called once the user has chosen the file, before it is uploaded and converted
   * @returns the name of the imported file, or undefined if the user canceled
   * @throws UnsupportedContentError when the editor can't hold the content of the office file, which is then not
   *   imported, and the files that the import attached to the source document are removed
   */
  public async import(
    instance: EditorInstance,
    onImportStart?: (fileName: string) => void,
  ): Promise<string | undefined> {
    // The caret leaves the editor while the modal is open, so the insertion point is taken now.
    const target = instance.editor.getTextCursorPosition().block;
    const officeImporter = await loadById<XWikiWYSIWYGOfficeImporter>(
      "xwiki-wysiwyg-office-importer",
    );
    const documentReference = this.getDocumentReference(instance);
    const selection = await this.selectFile(officeImporter, documentReference);
    if (!selection) {
      return undefined;
    }
    const file = selection.files[0];
    onImportStart?.(file.name);
    await this.importFile(instance, officeImporter, {
      target,
      documentReference,
      file,
      selection,
    });
    return file.name;
  }

  /**
   * Uploads, converts and inserts the chosen office file, then removes what the import attached if the editor rejects
   * the converted content.
   */
  private async importFile(
    instance: EditorInstance,
    officeImporter: XWikiWYSIWYGOfficeImporter,
    {
      target,
      documentReference,
      file,
      selection,
    }: {
      target: BlockType;
      documentReference: EntityReference;
      file: File;
      selection: OfficeImportSelection;
    },
  ): Promise<void> {
    const uploadedFile = await instance.serviceContainer
      .get<FileUploader>(fileUploaderName)
      .upload(instance, file);
    const blocks = this.processor.load(
      await this.convert(officeImporter, {
        documentReference,
        fileName: uploadedFile.name,
        selection,
      }),
    ).content;
    try {
      this.insert(instance, target, blocks);
    } catch (error) {
      // Unlike the other import failures, this one comes after the server attached the extracted images.
      if (error instanceof UnsupportedContentError) {
        await this.removeImportedFiles(instance, documentReference, {
          officeFileName: uploadedFile.name,
          imageNames: this.getImageNames(blocks, documentReference),
        });
      }
      throw error;
    }
  }

  /**
   * @returns the choices made in the office import modal, or undefined if the user canceled
   */
  private async selectFile(
    officeImporter: XWikiWYSIWYGOfficeImporter,
    documentReference: EntityReference,
  ): Promise<OfficeImportSelection | undefined> {
    try {
      return await officeImporter.selectFile({ documentReference });
    } catch (error) {
      // The modal rejects without a reason when the user cancels.
      if (error) {
        throw error;
      }
      return undefined;
    }
  }

  /**
   * Converts the uploaded office file to BlockNote syntax.
   *
   * @returns the content of the office file, in BlockNote syntax
   */
  private async convert(
    officeImporter: XWikiWYSIWYGOfficeImporter,
    {
      documentReference,
      fileName,
      selection,
    }: {
      documentReference: EntityReference;
      fileName: string;
      selection: OfficeImportSelection;
    },
  ): Promise<string> {
    const [outputSyntax, outputSyntaxVersion] = BLOCKNOTE_SYNTAX.split("/");
    return officeImporter.importFile({
      documentReference,
      // The upload can rename the file, and the importer looks for the attachment by the name it was stored under.
      fileName,
      filterStyles: selection.filterStyles,
      useOfficeViewer: selection.useOfficeViewer,
      outputSyntax,
      outputSyntaxVersion,
    });
  }

  /**
   * @param instance - the editor instance where the content is imported
   * @returns the source document of the edited content, which the office file is attached to, with the locale of the
   *   edited translation
   */
  private getDocumentReference({ options }: EditorInstance): EntityReference {
    const { sourceDocumentReference } = options;
    if (!sourceDocumentReference) {
      return XWiki.currentDocument.documentReference;
    }
    const reference = toXWikiEntityReference(sourceDocumentReference);
    // The conversion drops the locale, which tells the importer the document translation the content goes into.
    return new EntityReference(
      reference.name,
      reference.type,
      reference.parent,
      sourceDocumentReference.locale,
    );
  }

  /**
   * @param instance - the editor instance where the content is imported
   * @param target - the block holding the caret when the import started
   * @param blocks - the content to insert
   */
  private insert(
    { editor }: EditorInstance,
    target: BlockType,
    blocks: BlockType[],
  ): void {
    // The target block may have been removed while the office file was converted, e.g. by another user. The content
    // always holds at least one block.
    const block =
      editor.getBlock(target.id) ?? editor.document[editor.document.length - 1];
    const inserted = this.insertAt(editor, block, blocks);
    // The end of the last top-level block would put the caret before its nested blocks.
    let last = inserted[inserted.length - 1];
    while (last.children.length > 0) {
      last = last.children[last.children.length - 1];
    }
    editor.setTextCursorPosition(last, "end");
    // The import modal took the focus away from the editor.
    editor.focus();
  }

  /**
   * Inserts the given blocks after the given block, or in its place when it is an empty paragraph.
   *
   * @returns the inserted blocks
   * @throws UnsupportedContentError when the editor can't hold the given blocks
   */
  private insertAt(
    editor: EditorInstance["editor"],
    block: BlockType,
    blocks: BlockType[],
  ) {
    try {
      return this.isEmptyParagraph(block)
        ? editor.replaceBlocks([block], blocks).insertedBlocks
        : editor.insertBlocks(blocks, block, "after");
    } catch (error) {
      // The editor rejects the blocks its schema can't hold, before changing the content.
      throw new UnsupportedContentError({ cause: error });
    }
  }

  /**
   * @param blocks - the converted content of the office file
   * @param documentReference - the source document, where the importer attaches the images of the office file
   * @returns the names of the attachments of the source document that the converted content displays as images
   */
  private getImageNames(
    blocks: BlockType[],
    documentReference: EntityReference,
  ): string[] {
    const imageNames: string[] = [];
    this.iterator.iterate(blocks, {
      visit: (node) => {
        // Plain text nodes are strings.
        if (typeof node !== "object" || node.type !== "image") {
          return false;
        }
        const reference = getBlockMetadata(node as BlockType)[
          XWIKI_REFERENCE.name
        ] as ResourceReference | undefined;
        if (reference?.type === "attach") {
          const attachmentReference = Model.resolve(
            reference.reference,
            EntityType.ATTACHMENT,
            documentReference,
          );
          if (attachmentReference?.parent?.equals(documentReference)) {
            imageNames.push(attachmentReference.name);
          }
        }
        return false;
      },
    });
    return imageNames;
  }

  /**
   * Removes the files that a failed import attached to the source document, so that each attempt doesn't leave a copy
   * behind. A failure here is only logged, so that the caller still gets the reason the import failed.
   *
   * @param instance - the editor instance where the content was imported
   * @param documentReference - the source document
   * @param files - the name of the uploaded office file, and of the images the importer extracted from it
   */
  private async removeImportedFiles(
    instance: EditorInstance,
    documentReference: EntityReference,
    {
      officeFileName,
      imageNames,
    }: { officeFileName: string; imageNames: string[] },
  ): Promise<void> {
    // A file uploaded to the temporary store is attached by the next save, unless it's forgotten. It keeps its name, so
    // an attachment of the document with that name is not the import's to delete.
    const temporary =
      getTemporaryUploads(instance)?.remove(officeFileName) ?? false;
    const fileNames = temporary ? imageNames : [officeFileName, ...imageNames];
    const document = new XWiki.Document(documentReference);
    // One at a time: each delete saves the document, and concurrent saves remove each other's attachment files.
    for (const fileName of new Set(fileNames)) {
      try {
        await this.removeNewAttachment(document, fileName);
      } catch (error) {
        console.error(
          "Failed to remove a file attached by the office import.",
          error,
        );
      }
    }
  }

  /**
   * Removes the given attachment only when the import created it. An attachment with older versions existed before,
   * and the import only overwrote it, so it's kept.
   */
  private async removeNewAttachment(
    document: LegacyXWikiDocument,
    fileName: string,
  ): Promise<void> {
    const url = document.getRestURL(
      `attachments/${encodeURIComponent(fileName)}`,
    );
    if (!(await this.hasSingleVersion(url, fileName))) {
      return;
    }
    const response = await fetch(url, { method: "DELETE" });
    if (!response.ok) {
      throw new Error(`Failed to delete [${fileName}]: ${response.status}`);
    }
  }

  /**
   * @param url - the REST URL of the attachment
   * @param fileName - the name of the attachment
   * @returns whether the attachment exists and has a single version
   */
  private async hasSingleVersion(
    url: string,
    fileName: string,
  ): Promise<boolean> {
    const history = await fetch(`${url}/history`, {
      headers: { Accept: "application/json" },
    });
    // Nothing to remove.
    if (history.status === 404) {
      return false;
    }
    if (!history.ok) {
      throw new Error(
        `Failed to get the history of [${fileName}]: ${history.status}`,
      );
    }
    const { attachments } = (await history.json()) as {
      attachments?: unknown[];
    };
    return attachments?.length === 1;
  }

  private isEmptyParagraph(block: BlockType): boolean {
    return (
      block.type === "paragraph" &&
      Array.isArray(block.content) &&
      block.content.length === 0 &&
      block.children.length === 0
    );
  }
}

export { UnsupportedContentError, XWikiOfficeImporter, officeImporterName };
