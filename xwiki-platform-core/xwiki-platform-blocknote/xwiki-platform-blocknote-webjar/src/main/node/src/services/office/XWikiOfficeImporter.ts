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
import { BLOCKNOTE_SYNTAX } from "../blocknote/syntax";
import {
  blockNoteProcessorName,
  fileUploaderName,
} from "@xwiki/platform-editors-blocknote-react";
import { toXWikiEntityReference } from "@xwiki/platform-model-xwiki";
import { EntityReference } from "@xwiki/platform-xwiki-model-api";
import { loadById } from "@xwiki/platform-xwiki-utils";
import { Container, inject, injectable, named } from "inversify";
import type {
  BlockNoteProcessor,
  BlockType,
  EditorInstance,
  FileUploader,
} from "@xwiki/platform-editors-blocknote-react";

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
  ) {}

  /**
   * Lets the user choose an office file and inserts its content after the block holding the caret, or in its place when
   * that block is an empty paragraph. The caret is then moved to the end of the inserted content.
   *
   * @param instance - the editor instance where the content is imported
   * @param onImportStart - called once the user has chosen the file, before it is uploaded and converted
   * @returns the name of the imported file, or undefined if the user canceled
   * @throws UnsupportedContentError when the editor can't hold the content of the office file, which is then not
   *   imported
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
    this.insert(
      instance,
      target,
      await this.convert(instance, officeImporter, {
        documentReference,
        file,
        selection,
      }),
    );
    return file.name;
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
   * Attaches the office file to the source document, then converts it to BlockNote syntax.
   *
   * @returns the content of the office file, in BlockNote syntax
   */
  private async convert(
    instance: EditorInstance,
    officeImporter: XWikiWYSIWYGOfficeImporter,
    {
      documentReference,
      file,
      selection,
    }: {
      documentReference: EntityReference;
      file: File;
      selection: OfficeImportSelection;
    },
  ): Promise<string> {
    const uploadedFile = await instance.serviceContainer
      .get<FileUploader>(fileUploaderName)
      .upload(instance, file);
    const [outputSyntax, outputSyntaxVersion] = BLOCKNOTE_SYNTAX.split("/");
    return officeImporter.importFile({
      documentReference,
      // The upload can rename the file, and the importer looks for the attachment by the name it was stored under.
      fileName: uploadedFile.name,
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
   * @param content - the content to insert, in BlockNote syntax
   */
  private insert(
    { editor }: EditorInstance,
    target: BlockType,
    content: string,
  ): void {
    const blocks = this.processor.load(content).content;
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
