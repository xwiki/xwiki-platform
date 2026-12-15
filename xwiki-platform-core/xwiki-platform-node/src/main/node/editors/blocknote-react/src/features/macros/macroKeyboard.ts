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
import { MACRO_EDITABLE_TYPE } from "./macroEditables";
import { createExtension } from "@blocknote/core";
import { Selection } from "prosemirror-state";
import type { BlockNoteEditor } from "@blocknote/core";
import type { ResolvedPos } from "prosemirror-model";
import type { EditorState } from "prosemirror-state";

/**
 * @param position - a position in the edited content
 * @returns the position before the editable area of a macro block holding the given position, or -1 if the given
 *   position is not in an editable area
 */
function getEditableArea(position: ResolvedPos): number {
  for (let depth = position.depth; depth > 0; depth--) {
    if (position.node(depth).type.name === MACRO_EDITABLE_TYPE) {
      return position.before(depth);
    }
  }
  return -1;
}

/**
 * @param state - the editor state
 * @param forward - whether the content is deleted forward (Delete) or backward (Backspace)
 * @returns whether deleting at the selection would join content from two different editable areas, or from an
 *   editable area and the content around the macro block
 */
function crossesEditableArea(state: EditorState, forward: boolean): boolean {
  const { selection, doc } = state;
  if (!selection.empty) {
    return getEditableArea(selection.$from) !== getEditableArea(selection.$to);
  }
  const { $from } = selection;
  if (!$from.parent.isTextblock) {
    return false;
  }
  // The selection is inside a block, so its deletion stays in the editable area holding the block.
  if (
    forward
      ? $from.parentOffset < $from.parent.content.size
      : $from.parentOffset > 0
  ) {
    return false;
  }
  // The block is joined with the closest text block in the deletion direction.
  const next = Selection.findFrom(
    doc.resolve(forward ? $from.after() : $from.before()),
    forward ? 1 : -1,
    true,
  );
  return !!next && getEditableArea(next.$from) !== getEditableArea($from);
}

/**
 * @param editor - the editor
 * @param forward - whether the content is deleted forward (Delete) or backward (Backspace)
 * @returns whether the deletion is prevented because it would join content across the boundary of an editable area
 */
function preventDeletion(
  editor: BlockNoteEditor<any, any, any>, // eslint-disable-line @typescript-eslint/no-explicit-any
  forward: boolean,
): boolean {
  return crossesEditableArea(editor.prosemirrorState, forward);
}

/**
 * Keeps the content of each editable area of a macro block (see `macroEditables.ts`) in its area: Backspace at the start
 * of an editable area and Delete at its end do nothing, instead of joining the content of two editable areas or of an
 * editable area and the content around the macro block, which would move it out of the macro parameter it belongs to.
 */
const MacroKeyboardExtension = createExtension({
  key: "xwikiMacroKeyboard",
  keyboardShortcuts: {
    Backspace: ({ editor }) => preventDeletion(editor, false),
    Delete: ({ editor }) => preventDeletion(editor, true),
  },
});

export { MacroKeyboardExtension, crossesEditableArea };
