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

import { createExtension } from "@blocknote/core";
import { Plugin, PluginKey } from "prosemirror-state";

/**
 * Tells the editors on the same page apart, since each one can show its placeholders in another language.
 */
let editorCount = 0;

/**
 * Returns the CSS rules that show the placeholders on the empty inline content. They mirror the rules of BlockNote's
 * placeholder plugin, but target the inline content's `::before` rather than the block content's `::after`.
 *
 * The rules all have the same specificity, so the last matching one wins. They are returned in the order BlockNote's
 * rules end up in its style sheet, where it inserts each one at the top: a block type's placeholder wins over the empty
 * document one, which wins over the focused block one.
 *
 * @param editorClass - the class that scopes the rules to one editor
 * @param placeholders - the placeholder of each block type, plus the `default` one for the focused empty block and the
 *   `emptyDocument` one for the only block of an empty document
 * @returns the CSS rules, to append in this order
 */
function createPlaceholderRules(
  editorClass: string,
  placeholders: Record<string, string | undefined>,
): string[] {
  const { default: focusedBlock, emptyDocument, ...blockTypes } = placeholders;
  const placeholderByFilter: [string, string | undefined][] = [
    // BlockNote's placeholder plugin decorates the block content with these attributes.
    ["[data-is-empty-and-focused]", focusedBlock],
    ["[data-is-only-empty-block]", emptyDocument],
    ...Object.entries(blockTypes)
      .reverse()
      .map(([type, text]): [string, string | undefined] => [
        `[data-content-type="${type}"]`,
        text,
      ]),
  ];
  return placeholderByFilter
    .filter(([, text]) => text !== undefined)
    .map(
      ([filter, text]) =>
        `.${editorClass} .bn-block-content${filter} .bn-inline-content:has(> .ProseMirror-trailingBreak:only-child)::before { content: ${JSON.stringify(text)}; }`,
    );
}

/**
 * Shows BlockNote's placeholders on the empty inline content, where the caret is and the typed text goes. BlockNote
 * draws them as the block content's `::after`, a flex item next to the inline content, so the margins and the font
 * that the host page gives the inline content, such as a heading element, don't apply to them. The styles that hide
 * BlockNote's own placeholder and lay this one out are in `BlockNoteViewWrapper.css`.
 */
const InlinePlaceholderExtension = createExtension(({ editor }) => {
  const editorClass = `xwiki-inline-placeholder-${++editorCount}`;
  return {
    key: "inlinePlaceholder",
    prosemirrorPlugins: [
      new Plugin({
        key: new PluginKey("inlinePlaceholder"),
        view: (view) => {
          const style = document.createElement("style");
          const root = view.root;
          if (root instanceof ShadowRoot) {
            root.append(style);
          } else {
            root.head.append(style);
          }
          // A rule the browser rejects, e.g. for lack of :has(), must not stop the editor from loading.
          try {
            for (const rule of createPlaceholderRules(
              editorClass,
              editor.dictionary.placeholders,
            )) {
              style.sheet!.insertRule(rule, style.sheet!.cssRules.length);
            }
          } catch (error) {
            console.warn("Failed to insert the placeholder CSS rules.", error);
          }
          return { destroy: () => style.remove() };
        },
        props: { attributes: { class: editorClass } },
      }),
    ],
  };
});

export { InlinePlaceholderExtension, createPlaceholderRules };
