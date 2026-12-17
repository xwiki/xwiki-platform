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
import { useEditor } from "../../hooks";
import { FormattingToolbarExtension } from "@blocknote/core/extensions";
import { NodeSelection } from "prosemirror-state";
import { useEffect } from "react";
import type { EditorType } from "../../blocknote";

/**
 * @param editor - the editor
 * @returns whether the selection of the given editor is a selected macro block
 */
function isMacroBlockSelected(editor: EditorType): boolean {
  const selection = editor.prosemirrorState.selection;
  if (!(selection instanceof NodeSelection)) {
    return false;
  }
  const id = selection.node.attrs.id as string | undefined;
  return !!id && (editor.getBlock(id)?.type as string) === "xwikiMacroBlock";
}

/**
 * Shows the formatting toolbar, with the action to edit the macro call, when a macro block is selected (e.g. by a click
 * on its output). BlockNote hides the formatting toolbar for a selected block that has child blocks (the editable areas
 * of the macro block), because it shows only for the selections holding text or an atomic block.
 */
function MacroBlockToolbar(): null {
  const editor = useEditor();
  useEffect(() => {
    const store = editor.getExtension(FormattingToolbarExtension)?.store;
    return store?.subscribe(({ currentVal }) => {
      if (!currentVal && editor.isEditable && isMacroBlockSelected(editor)) {
        store.setState(true);
      }
    });
  }, [editor]);
  return null;
}

export { MacroBlockToolbar };
