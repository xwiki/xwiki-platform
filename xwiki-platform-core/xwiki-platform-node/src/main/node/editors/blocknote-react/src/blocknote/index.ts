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

import { addMetadataProp } from "../misc/contentMetadata";
import translations from "../translations";
import {
  BlockNoteEditor,
  BlockNoteSchema,
  combineByGroup,
  defaultBlockSpecs,
  defaultInlineContentSpecs,
  defaultStyleSpecs,
} from "@blocknote/core";
import { filterSuggestionItems } from "@blocknote/core/extensions";
import * as locales from "@blocknote/core/locales";
import { getDefaultReactSlashMenuItems } from "@blocknote/react";
import type {
  SchemaContribution,
  SlashMenuItem,
} from "../features/editorFeature";
import type {
  Block,
  InlineContent,
  Link,
  PartialLink,
  StyledText,
} from "@blocknote/core";
import type {
  BlockTypeSelectItem,
  DefaultReactSuggestionItem,
} from "@blocknote/react";
import type { SyntaxConfig } from "@xwiki/platform-syntaxes-config";

/**
 * Create the BlockNote editor's schema
 *
 * Contains all the blocks usable inside the editor
 *
 * @param contributed - the block types, inline content types and text styles added by the editing features, whose types are erased; they
 *   replace the types of the same name (e.g. BlockNote's code block), whose types the typed API keeps
 * @returns The created schema
 */
function createBlockNoteSchema(contributed?: SchemaContribution) {
  const blockNoteSchema = BlockNoteSchema.create({
    // All the block types can hold metadata (see setBlockMetadata). The typed API doesn't know about the metadata
    // property, which is accessed through dedicated functions.
    blockSpecs: addMetadataProp({
      ...defaultBlockSpecs,

      // The block types added by the editing features, whose types are erased under an index signature. They replace
      // the types of the same name (e.g. BlockNote's code block and image), the typed API keeping the types of these.
      ...Object.fromEntries(Object.entries(contributed?.blockSpecs ?? {})),
    }),

    inlineContentSpecs: {
      ...defaultInlineContentSpecs,

      // The inline content types added by the editing features. Their types stay erased under an index signature: a
      // statically-typed custom inline content entry would tighten the inline content schema and break the call sites
      // that expect the default inline content schema.
      ...Object.fromEntries(
        Object.entries(contributed?.inlineContentSpecs ?? {}),
      ),
    },

    styleSpecs: {
      ...defaultStyleSpecs,

      // The text styles added by the editing features, whose types are erased under an index signature.
      ...Object.fromEntries(Object.entries(contributed?.styleSpecs ?? {})),
    },
  });

  return blockNoteSchema;
}

/**
 * Create a translated dictionary for the BlockNote editor
 *
 * @param lang - The dictionary's language
 *
 * @returns The dictionary in the requested language
 */
function createDictionary(lang: EditorLanguage) {
  // eslint-disable-next-line import-x/namespace
  return locales[lang];
}

/**
 * @since 18.0.0RC1
 * @beta
 */
type EditorLanguage = keyof typeof locales & keyof typeof translations;

/**
 * Parameters used for generating the slash menu
 */
type SuggestionMenuItemsParams = {
  /** The query to filter the suggestions by */
  query: string;
  /** Instance of the BlockNote editor */
  editor: EditorType;
  /** Syntax of the current document */
  syntax: SyntaxConfig;
  /** The items contributed by the editing features */
  featureItems: SlashMenuItem[];
};

/**
 * @param blocks - the blocks supported by the syntax of the edited content
 * @returns whether the syntax can save toggle headings, which BlockNote only offers for the levels 1 to 3
 */
function supportsToggleHeadings(
  blocks: SyntaxConfig["features"]["blocks"],
): boolean {
  return blocks.headings.levels1To3 && blocks.headings.toggleableHeadings;
}

/**
 * @param blocks - the blocks supported by the syntax of the edited content
 * @returns the keys of BlockNote's default slash menu items inserting blocks that the syntax can't save
 */
function getUnsupportedDefaultItemKeys(
  blocks: SyntaxConfig["features"]["blocks"],
): Set<string> {
  const unsupported: [boolean, string[]][] = [
    [blocks.headings.levels1To3, ["heading", "heading_2", "heading_3"]],
    [blocks.headings.levels4To6, ["heading_4", "heading_5", "heading_6"]],
    [
      supportsToggleHeadings(blocks),
      ["toggle_heading", "toggle_heading_2", "toggle_heading_3"],
    ],
    [blocks.code.basicCodeBlocks, ["code_block"]],
    [blocks.quotes, ["quote"]],
    [blocks.lists.bulletLists, ["bullet_list"]],
    [blocks.lists.toggleableLists, ["toggle_list"]],
    [blocks.lists.contiguousNumberedLists, ["numbered_list"]],
    [blocks.lists.checkableLists, ["check_list"]],
    [blocks.tables.basicTables, ["table"]],
    [blocks.images.basicImages, ["image"]],
    [blocks.dividers, ["divider"]],
  ];
  return new Set(
    unsupported.flatMap(([supported, keys]) => (supported ? [] : keys)),
  );
}

/**
 * @param items - items of the block type list of the formatting toolbar
 * @param syntax - the syntax of the edited content
 * @param selectedBlock - the block whose type the list shows as the current one
 * @returns the given items, without the toggle blocks that the syntax can't save, except the type of the selected
 *   block: BlockNote shows the internal name of the current type when the list doesn't have it
 */
function removeUnsupportedToggleBlockTypes(
  items: BlockTypeSelectItem[],
  syntax: SyntaxConfig,
  selectedBlock: Pick<BlockType, "type" | "props">,
): BlockTypeSelectItem[] {
  const { blocks } = syntax.features;
  const selectedProps: Record<string, unknown> = selectedBlock.props;
  return items.filter((item) => {
    if (
      item.type === selectedBlock.type &&
      Object.entries(item.props ?? {}).every(
        ([name, value]) => selectedProps[name] === value,
      )
    ) {
      return true;
    }
    if (item.type === "heading" && item.props?.isToggleable) {
      return supportsToggleHeadings(blocks);
    }
    return item.type !== "toggleListItem" || blocks.lists.toggleableLists;
  });
}

/**
 * The editing features replace a default slash menu item by contributing an item with the same key, which takes the
 * place of the default one.
 *
 * @param defaultItems - BlockNote's default slash menu items
 * @param featureItems - the slash menu items contributed by the editing features
 * @returns the default items, some of them replaced, and the contributed items that don't replace any default item
 */
function replaceDefaultItems(
  defaultItems: SlashMenuItem[],
  featureItems: SlashMenuItem[],
): { items: SlashMenuItem[]; additionalItems: SlashMenuItem[] } {
  const defaultKeys = new Set(defaultItems.map((item) => item.key));
  const replacements = new Map(
    featureItems
      .filter((item) => item.key && defaultKeys.has(item.key))
      .map((item) => [item.key, item]),
  );
  return {
    items: defaultItems.map((item) => replacements.get(item.key) ?? item),
    additionalItems: featureItems.filter(
      (item) => !item.key || !defaultKeys.has(item.key),
    ),
  };
}

/**
 * Suggests a set of suggestion from the menu items.
 *
 * @param params - see {@link SuggestionMenuItemsParams}
 */
function querySuggestionsMenuItems({
  editor,
  query,
  syntax,
  featureItems,
}: SuggestionMenuItemsParams): DefaultReactSuggestionItem[] {
  // The default items keep the key of their BlockNote dictionary entry, even if their type doesn't declare it.
  const unsupportedKeys = getUnsupportedDefaultItemKeys(syntax.features.blocks);
  const { items, additionalItems } = replaceDefaultItems(
    (getDefaultReactSlashMenuItems(editor) as SlashMenuItem[]).filter(
      (item) => !unsupportedKeys.has(item.key!),
    ),
    featureItems,
  );

  return filterSuggestionItems(combineByGroup(items, additionalItems), query);
}

/**
 * Schema of the BlockNote editor
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorSchema = ReturnType<typeof createBlockNoteSchema>;

/**
 * Block schema for BlockNote
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorBlockSchema =
  EditorSchema extends BlockNoteSchema<
    infer BlockSchema,
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer _,
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer __
  >
    ? BlockSchema
    : never;

/**
 * Inline content schema for BlockNote
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorInlineContentSchema =
  EditorSchema extends BlockNoteSchema<
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer _,
    infer InlineContentSchema,
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer __
  >
    ? InlineContentSchema
    : never;

/**
 * Style schema for BlockNote
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorStyleSchema =
  EditorSchema extends BlockNoteSchema<
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer _,
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    infer __,
    infer StyleSchema
  >
    ? StyleSchema
    : never;

/**
 * Type of a BlockNote editor instance
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorType = BlockNoteEditor<
  EditorBlockSchema,
  EditorInlineContentSchema,
  EditorStyleSchema
>;

/**
 * Typesafe BlockNote type
 *
 * @since 18.0.0RC1
 * @beta
 */
type BlockType = Block<
  EditorBlockSchema,
  EditorInlineContentSchema,
  EditorStyleSchema
>;

/**
 * Typesafe BlockNote type of the a given kind
 *
 * @since 18.0.0RC1
 * @beta
 */
type BlockOfType<B extends BlockType["type"]> = Extract<BlockType, { type: B }>;

/**
 * Typesafe BlockNote inline content
 *
 * @since 18.0.0RC1
 * @beta
 */
type InlineContentType = InlineContent<
  EditorInlineContentSchema,
  EditorStyleSchema
>;

/**
 * Typesafe BlockNote styled text
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorStyledText = StyledText<EditorStyleSchema>;

/**
 * Typesafe BlockNote link
 *
 * @since 18.0.0RC1
 * @beta
 */
type EditorLink = Link<EditorStyleSchema>;

/**
 * Typesafe BlockNote link to insert, whose content is the label rather than styled text
 *
 * @since 18.10.0RC1
 * @beta
 */
type EditorPartialLink = PartialLink<EditorStyleSchema>;

export type {
  BlockOfType,
  BlockType,
  EditorBlockSchema,
  EditorInlineContentSchema,
  EditorLanguage,
  EditorLink,
  EditorPartialLink,
  EditorSchema,
  EditorStyleSchema,
  EditorStyledText,
  EditorType,
  InlineContentType,
};

export {
  createBlockNoteSchema,
  createDictionary,
  querySuggestionsMenuItems,
  removeUnsupportedToggleBlockTypes,
};
