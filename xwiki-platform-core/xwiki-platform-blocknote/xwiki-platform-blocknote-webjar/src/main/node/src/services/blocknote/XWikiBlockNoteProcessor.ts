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
import { MACRO_ID_PARAMETER, isMacroNode } from "./macroNodes";
import { COLORS_DEFAULT } from "@blocknote/core";
import {
  BlockNoteDocument,
  METADATA_PROP,
  XWIKI_GENERATED_LABEL,
  XWIKI_METADATA_KEYS,
  blockNoteIteratorName,
  blockNoteProcessorName,
  getLinkMetadata,
  parseMetadata,
  setLinkMetadata,
  stringifyMetadata,
  stripLinkMetadata,
} from "@xwiki/platform-editors-blocknote-react";
import { Container, inject, injectable } from "inversify";
import { uuidv4 } from "lib0/random";
import type {
  BlockMetadata,
  BlockNoteIterator,
  BlockNoteProcessor,
  NodeType,
  SaveOptions,
} from "@xwiki/platform-editors-blocknote-react";

/**
 * The color properties and styles, mapped to the entry of the BlockNote palette that the editor displays for them.
 */
const COLOR_KEYS = {
  textColor: "text",
  backgroundColor: "background",
} as const;

/**
 * The CSS colors named like the colors of the BlockNote palette, which the editor would otherwise display with the
 * palette color instead of the CSS one.
 */
const CSS_COLORS_NAMED_LIKE_PALETTE: Record<string, string> = {
  gray: "rgb(128, 128, 128)",
  brown: "rgb(165, 42, 42)",
  red: "rgb(255, 0, 0)",
  orange: "rgb(255, 165, 0)",
  yellow: "rgb(255, 255, 0)",
  green: "rgb(0, 128, 0)",
  blue: "rgb(0, 0, 255)",
  purple: "rgb(128, 0, 128)",
  pink: "rgb(255, 192, 203)",
};

/**
 * @param color - a CSS color
 * @returns the red, green and blue channels of the given color, comma separated, if it's a hexadecimal or rgb() color
 */
function getRGBChannels(color: string): string | undefined {
  const hex = /^#([\da-f]{3}|[\da-f]{6})$/i.exec(color.trim())?.[1];
  if (hex) {
    const digits =
      hex.length === 3
        ? [...hex].map((digit) => digit + digit)
        : hex.match(/../g)!;
    return digits.map((digit) => parseInt(digit, 16)).join(",");
  }
  return /^rgb\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)$/i
    .exec(color.trim())
    ?.slice(1)
    .map(Number)
    .join(",");
}

/**
 * @param color - a CSS color
 * @param key - the entry of the BlockNote palette to look into
 * @returns the name of the BlockNote palette color equal to the given color, if any
 */
function getPaletteColorName(
  color: string,
  key: "text" | "background",
): string | undefined {
  const channels = getRGBChannels(color);
  return channels
    ? Object.keys(COLORS_DEFAULT).find(
        (name) => getRGBChannels(COLORS_DEFAULT[name][key]) === channels,
      )
    : undefined;
}

/**
 * XWik specific implementation of a BlockNoteProcessor.
 *
 * @beta
 */
@injectable("Singleton")
export class XWikiBlockNoteProcessor implements BlockNoteProcessor {
  private static readonly DEFAULTS = {
    // Generic styles
    backgroundColor: "default",
    textColor: "default",

    // FIXME: Left text alignment is the default but at the same time the user might have explicitly set it in order to
    // overwrite the inherited alignment. It's not easy to distinguish between the two cases. Given that we discourage
    // the users from using non-semantic text styles in general (they should focus on the content and leave the style to
    // the theme and skin), I think it's acceptable to lose the explicit left alignment for now, instead of polluting
    // the saved source syntax with a lot of unnecessary styles.
    textAlignment: "left",

    // Image
    caption: "",

    // Table cells
    colspan: 1,
    rowspan: 1,

    // Code block
    language: "text",
  };

  public static bind(container: Container): void {
    container
      .bind<BlockNoteProcessor>(blockNoteProcessorName)
      .to(XWikiBlockNoteProcessor)
      .inSingletonScope()
      .whenNamed("XWiki");
  }

  constructor(
    @inject(blockNoteIteratorName) private readonly iterator: BlockNoteIterator,
  ) {}

  public load(blockNoteJSON: string): BlockNoteDocument {
    const blockNoteContent = blockNoteJSON ? JSON.parse(blockNoteJSON) : [];
    const blockNoteDocument = new BlockNoteDocument(blockNoteContent);
    // The macro nodes, including the ones nested in the parameters or content of other macro calls, in document order.
    const macroNodes: { node: Record<string, unknown>; nested: boolean }[] = [];
    this.iterator.iterate(blockNoteContent, {
      visit: (node, macro) => {
        if (typeof node === "object" && isMacroNode(node)) {
          macroNodes.push({
            node: node as Record<string, unknown>,
            nested: macro !== undefined,
          });
          // Enter the macro call, to find the nested macro calls.
          return false;
        }
        // The nodes in the parameters or content of a macro call are not pre-processed, except the macro nodes, which
        // are pre-processed at the end (see below). They are still entered, to find the nested macro calls.
        return macro === undefined && this.loadNode(node);
      },
    });
    // A macro call is pre-processed after the macro calls nested in it (which come after it in document order), because
    // its output is associated with the macro call as it is once the nested macro calls are pre-processed.
    macroNodes
      .reverse()
      .forEach(({ node, nested }) =>
        this.loadMacro(node, blockNoteDocument, nested),
      );
    return blockNoteDocument;
  }

  private loadNode(node: NodeType): boolean {
    if (typeof node === "object") {
      if (node.type === "link") {
        this.normalizeLinkContent(node);
        this.loadLinkMetadata(node);
      } else if (
        "props" in node &&
        node.props !== null &&
        typeof node.props === "object"
      ) {
        this.loadBlockMetadata(node);
        this.loadColors(node.props as Record<string, unknown>);
      } else if (
        node.type === "text" &&
        "styles" in node &&
        node.styles !== null &&
        typeof node.styles === "object"
      ) {
        this.serializeXWikiParameters(node.styles as Record<string, unknown>);
        this.loadColors(node.styles as Record<string, unknown>);
      }
    }
    return false;
  }

  /**
   * Pre-processes a macro node (block or inline macro):
   * <ul>
   * <li>By default, BlockNote supports only primitive values for block and inline content properties, so the macro call
   * object is converted into a string (JSON serialization).</li>
   * <li>The macro output is moved to the output of the macro calls of the document. The macro output can contain information that only the
   * current user is allowed to view (macros are rendered server-side with the rights of the current user) so it must
   * not be part of the edited content, which is shared with the other users when editing in realtime. The same goes
   * for the output of the macros nested in the macro parameters or content (i.e. the parameters or the content that
   * are editable in-place).</li>
   * </ul>
   *
   * @param macroNode - the macro node to pre-process, whose nested macro calls are already pre-processed
   * @param blockNoteDocument - the BlockNote document where to backup the macro output
   * @param nested - whether the macro is nested in the parameters or content of another macro call
   */
  private loadMacro(
    macroNode: Record<string, unknown>,
    blockNoteDocument: BlockNoteDocument,
    nested: boolean,
  ): void {
    const props = macroNode.props as Record<string, unknown>;
    const call = JSON.stringify(props.call);
    if (!nested) {
      props.call = call;
    }
    // The macro calls don't have XWiki metadata.
    delete props[METADATA_PROP];

    this.moveMacroOutput(macroNode, call, blockNoteDocument, nested);
  }

  /**
   * Moves the output of a macro call to the output of the macro calls of the document. Every macro call gets an id, so
   * that its output can be kept once it's rendered (again), and an empty output is kept as well, to remember that the
   * macro call was rendered.
   *
   * @param macroNode - the macro node (mutable)
   * @param call - the macro call (JSON)
   * @param blockNoteDocument - the BlockNote document where to keep the macro output
   * @param nested - whether the macro is nested in the parameters or content of another macro call
   */

  private moveMacroOutput(
    macroNode: Record<string, unknown>,
    call: string,
    blockNoteDocument: BlockNoteDocument,
    nested: boolean,
  ): void {
    const id = this.getMacroId(macroNode, nested);
    const props = macroNode.props as Record<string, unknown>;
    const output = props.output;
    delete props.output;
    if (Array.isArray(output)) {
      blockNoteDocument.macroOutputs[id] = { call, output };
    }
  }

  /**
   * @param macroNode - a macro node
   * @param nested - whether the macro is nested in the parameters or content of another macro call
   * @returns the id used to associate the macro output with the given macro node, generated if needed
   */
  private getMacroId(
    macroNode: Record<string, unknown>,
    nested: boolean,
  ): string {
    if (!nested && macroNode.type === "xwikiMacroBlock") {
      // BlockNote preserves the block id.
      macroNode.id = macroNode.id ?? uuidv4();
      return macroNode.id as string;
    }
    // Inline content and nested macros don't have an id that BlockNote preserves so we use a dedicated property.
    const props = macroNode.props as Record<string, unknown>;
    props.id = uuidv4();
    return props.id as string;
  }

  /**
   * Moves the XWiki metadata (e.g. the parameters, the resource reference) out of the given properties, which the
   * BlockNote schema doesn't know about.
   *
   * @param props - the properties of a node of the loaded content (mutable)
   * @returns the XWiki metadata found in the given properties
   */
  private extractMetadata(props: Record<string, unknown>): BlockMetadata {
    const metadata: BlockMetadata = {};
    XWIKI_METADATA_KEYS.filter((key) => key.name in props).forEach((key) => {
      metadata[key.name] = props[key.name];
      delete props[key.name];
    });
    return metadata;
  }

  /**
   * Moves the XWiki metadata of a block (e.g. its parameters) into the metadata property of the block, where the editor
   * keeps it, as part of the edited content (so that it is shared with the other users editing in realtime, and
   * restored by undo / redo). The metadata is put back in the block properties on save. A metadata property found in
   * the loaded block is replaced, because the metadata of the loaded content comes only from its XWiki properties.
   *
   * @param block - the raw block node (mutable)
   */
  private loadBlockMetadata(block: Record<string, unknown>): void {
    const props = block.props as Record<string, unknown>;
    const metadata = stringifyMetadata(this.extractMetadata(props));
    // BlockNote drops the properties that the table cells don't have, the metadata property included, so the metadata
    // of the table cells is currently lost.
    if (metadata) {
      props[METADATA_PROP] = metadata;
    } else {
      delete props[METADATA_PROP];
    }
  }

  /**
   * Moves the XWiki metadata of a link (e.g. its resource reference, its parameters) into its URL, where the editor
   * keeps it (the links are inline content, which BlockNote doesn't let us extend with properties), as part of the
   * edited content. The metadata is put back in the link properties on save. The metadata already held by the loaded
   * link URL is dropped, because the metadata of the loaded content comes only from its XWiki properties.
   *
   * @param link - the raw link node (mutable)
   */
  private loadLinkMetadata(link: Record<string, unknown>): void {
    const metadata = this.extractMetadata(
      (link.props ?? {}) as Record<string, unknown>,
    );
    link.href = setLinkMetadata(
      stripLinkMetadata(link.href as string),
      metadata,
    );
    // The BlockNote link schema doesn't support properties.
    delete link.props;

    this.showGeneratedLabel(link, metadata[XWIKI_GENERATED_LABEL.name]);
  }

  /**
   * BlockNote's link inline content, unlike block or table-cell content, doesn't accept bare strings inside its
   * content array: each array element must be a styled-text object (`type: "text"` with `text` and `styles`). A bare
   * string element makes BlockNote throw when it builds the ProseMirror node (it reads `.text` on the string). Wrap
   * any bare string element into a styled-text object so such link content can still be loaded. A whole-string content
   * is left untouched, since BlockNote accepts it (the link content type is `string | StyledText[]`).
   *
   * @param link - the raw link node (mutable)
   */
  private normalizeLinkContent(link: Record<string, unknown>): void {
    if (Array.isArray(link.content)) {
      link.content = link.content.map((child) =>
        typeof child === "string"
          ? { type: "text", text: child, styles: {} }
          : child,
      );
    }
  }

  /**
   * A link without a label is rendered with an empty content and its generated label stored as metadata. Show the
   * generated label as the link content so that the link is visible and editable. If the user changes it, the label is
   * no longer generated and the marker is dropped on save (see {@link saveLinkMetadata}).
   *
   * @param link - the raw link node (mutable)
   * @param generatedLabel - the generated label backed up from the link metadata, if any
   */
  private showGeneratedLabel(
    link: Record<string, unknown>,
    generatedLabel: unknown,
  ): void {
    if (typeof generatedLabel === "string" && this.getLinkText(link) === "") {
      link.content = [{ type: "text", text: generatedLabel, styles: {} }];
    }
  }

  /**
   * @param link - the raw link node
   * @returns the plain text of the link content (the link label); returns undefined if the link has styled content
   */
  private getLinkText(link: Record<string, unknown>): string | undefined {
    let content = link.content;
    if (!Array.isArray(content)) {
      content = [content];
    }
    let text = "";
    for (const child of content as (
      | string
      | { type: "text"; text: string; styles?: Record<string, unknown> }
    )[]) {
      if (typeof child === "string") {
        text += child;
      } else if (
        child?.type === "text" &&
        (!child.styles || Object.keys(child.styles).length === 0)
      ) {
        text += child.text;
      } else {
        return;
      }
    }
    return text;
  }

  /**
   * The editor displays only the BlockNote palette colors, stored by name, while the saved content holds CSS colors. A
   * CSS color named like a palette color (e.g. `brown`) is converted to rgb(), else the editor would show and save it
   * as the palette color.
   *
   * @param obj - the properties of a block or the styles of a text (mutable)
   */
  private loadColors(obj: Record<string, unknown>): void {
    for (const [name, key] of Object.entries(COLOR_KEYS)) {
      const color = obj[name];
      if (typeof color !== "string") {
        continue;
      }
      if (Object.hasOwn(COLORS_DEFAULT, color)) {
        obj[name] = CSS_COLORS_NAMED_LIKE_PALETTE[color] ?? color;
      } else {
        obj[name] = getPaletteColorName(color, key) ?? color;
      }
    }
  }

  /**
   * Reverses {@link loadColors}: saves the palette colors as the CSS colors that the editor displays for them.
   *
   * @param obj - the properties of a block or the styles of a text (mutable)
   */
  private saveColors(obj: Record<string, unknown>): void {
    for (const [name, key] of Object.entries(COLOR_KEYS)) {
      const color = obj[name];
      if (typeof color === "string" && Object.hasOwn(COLORS_DEFAULT, color)) {
        obj[name] = COLORS_DEFAULT[color][key];
      }
    }
  }

  /**
   * Converts the `xwikiParameters` value in a text style object from an object to a JSON string so that BlockNote
   * can store it as a primitive style value.
   *
   * @param obj - the text styles object to update in place
   */
  private serializeXWikiParameters(obj: Record<string, unknown>): void {
    if (
      obj.xwikiParameters !== null &&
      typeof obj.xwikiParameters === "object"
    ) {
      obj.xwikiParameters = JSON.stringify(obj.xwikiParameters);
    }
  }

  public save(
    blockNoteDocument: BlockNoteDocument,
    options: SaveOptions = {},
  ): string {
    const blockNoteContentCopy = structuredClone(blockNoteDocument.content);
    this.iterator.iterate(blockNoteContentCopy, {
      visit: (node, macro) => {
        if (typeof node === "object" && isMacroNode(node)) {
          this.saveMacro(
            node as Record<string, unknown>,
            options,
            macro !== undefined,
          );
          // Enter the macro call (an object now), to post-process the nested macro calls.
          return false;
        }
        // The nodes in the parameters or content of a macro call are not post-processed, except the macro nodes, which
        // are post-processed when the iteration reaches them (see above). They are still entered, to find the nested
        // macro calls.
        return macro === undefined && this.saveNode(node);
      },
    });
    return JSON.stringify(blockNoteContentCopy);
  }

  private saveNode(node: NodeType): boolean {
    if (typeof node === "object") {
      if (node.type === "link") {
        this.saveLinkMetadata(node);
      } else if (
        "props" in node &&
        node.props !== null &&
        typeof node.props === "object"
      ) {
        this.removeDefaults(node.props);
        this.saveColors(node.props);
        this.saveBlockMetadata(node.props);
      } else if (
        node.type === "text" &&
        "styles" in node &&
        node.styles !== null &&
        typeof node.styles === "object"
      ) {
        this.removeDefaults(node.styles);
        this.saveColors(node.styles);
        this.restoreXWikiParameters(node.styles as Record<string, unknown>);
      }
    }
    return false;
  }

  private removeDefaults(options: Record<string, unknown>): void {
    for (const [key, defaultValue] of Object.entries(
      XWikiBlockNoteProcessor.DEFAULTS,
    )) {
      if (options[key] === defaultValue) {
        delete options[key];
      }
    }
  }

  /**
   * Reverses the changes made by the loadMacro method. The macro output is not restored because it isn't needed
   * server-side (it is ignored when parsing the BlockNote content).
   *
   * @param macroNode - the macro node to post-process
   * @param options - how the BlockNote document is serialized
   * @param nested - whether the macro is nested in the parameters or content of another macro call
   */
  private saveMacro(
    macroNode: Record<string, unknown>,
    options: SaveOptions,
    nested: boolean,
  ): void {
    const props = macroNode.props as Record<string, unknown>;
    if (typeof props.call === "string") {
      props.call = JSON.parse(props.call);
    }
    if (options.macroIds) {
      this.addMacroIdParameter(macroNode, nested);
    }
    // The id used to look up the macro output.
    delete props.id;
    // The macro calls don't have XWiki metadata.
    delete props[METADATA_PROP];
  }

  /**
   * Adds the id of the given macro call to its parameters (see {@link MACRO_ID_PARAMETER}).
   *
   * @param macroNode - the macro node, whose call is an object
   * @param nested - whether the macro is nested in the parameters or content of another macro call
   */
  private addMacroIdParameter(
    macroNode: Record<string, unknown>,
    nested: boolean,
  ): void {
    const props = macroNode.props as Record<string, unknown>;
    const id =
      !nested && macroNode.type === "xwikiMacroBlock" ? macroNode.id : props.id;
    const call = props.call as { parameters?: Record<string, unknown> } | null;
    if (typeof id === "string" && id && call && typeof call === "object") {
      call.parameters = { ...call.parameters, [MACRO_ID_PARAMETER]: id };
    }
  }

  /**
   * Reverses {@link loadBlockMetadata}: moves the metadata kept in the metadata property of a block back to the block
   * properties.
   *
   * @param props - the properties of the raw block node (mutable)
   */
  private saveBlockMetadata(props: Record<string, unknown>): void {
    Object.assign(props, parseMetadata(props[METADATA_PROP]));
    delete props[METADATA_PROP];
  }

  /**
   * Reverses {@link loadLinkMetadata}: moves the metadata kept in the link URL back to the link properties.
   *
   * @param link - the raw link node (mutable)
   */
  private saveLinkMetadata(link: Record<string, unknown>): void {
    if (typeof link.href !== "string") {
      return;
    }
    const metadata = getLinkMetadata(link.href);
    if (Object.keys(metadata).length) {
      link.href = stripLinkMetadata(link.href);
      // Drop the generated label marker if the user changed the (originally generated) label, so that the modified
      // label is preserved on save instead of being discarded as a generated label.
      if (metadata[XWIKI_GENERATED_LABEL.name] !== this.getLinkText(link)) {
        delete metadata[XWIKI_GENERATED_LABEL.name];
      }
      link.props = metadata;
    }
  }

  /**
   * Reverses the serialization done by {@link serializeXWikiParameters}: converts the `xwikiParameters` JSON string
   * back to an object, or removes the key entirely when it is empty (so the Java backend does not receive an empty
   * entry).
   *
   * @param obj - the text styles object to update in place
   */
  private restoreXWikiParameters(obj: Record<string, unknown>): void {
    if (typeof obj.xwikiParameters === "string") {
      if (obj.xwikiParameters === "") {
        delete obj.xwikiParameters;
      } else {
        obj.xwikiParameters = JSON.parse(obj.xwikiParameters);
      }
    }
  }
}
