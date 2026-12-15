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
import { useMacroEditing } from "./macroEditing";
import { editMacroBlock } from "./macroSpec";
import { MACRO_NAME_PREFIX } from "./utils";
import { useEditor } from "../../hooks";
import { useComponentsContext } from "@blocknote/react";
import { useTranslation } from "react-i18next";
import { RiPencilFill } from "react-icons/ri";
import type {
  InlineMacroInvocation,
  MacroBlockInvocation,
  MacroCallParams,
} from "../../services/macroEditor";
import type { MacroEditing } from "./macroEditing";

/** Opens the macro editor for a macro block, applying the macro call it returns to the macro block. */
type MacroEdit = (macroEditing: MacroEditing) => void;

/**
 * Resolve the given selected block into a macro edit: a server-rendered `xwikiMacroBlock` (its call stored in the
 * `call` prop, with the values of its editable areas) or a client-rendered `Macro_<id>` block (its parameters stored
 * directly in the props). A block inside an editable area of a server-rendered macro block resolves to that macro
 * block. Returns null for any other block.
 */
function resolveMacroEdit(
  editor: ReturnType<typeof useEditor>,
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  macroBlock: any,
): MacroEdit | null {
  const type: string = macroBlock.type;
  const props = macroBlock.props;
  if (type === "xwikiMacroBlock") {
    return (macroEditing) =>
      editMacroBlock(editor, macroBlock.id, macroEditing);
  }
  if (type.startsWith(MACRO_NAME_PREFIX)) {
    const invocation: MacroBlockInvocation | InlineMacroInvocation = {
      kind: "block",
      id: type.slice(MACRO_NAME_PREFIX.length),
      params: props as MacroCallParams,
      body: { type: "none" },
    };
    return (macroEditing) =>
      macroEditing.edit(invocation, (updated) =>
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        editor.updateBlock(macroBlock.id, { props: updated.params as any }),
      );
  }
  return getEditableAreaMacroEdit(editor, macroBlock.id);
}

/**
 * @param editor - the editor
 * @param blockId - the id of a block
 * @returns the edit of the macro block whose editable area holds the given block, or null if the given block isn't in
 *   an editable area
 */
function getEditableAreaMacroEdit(
  editor: ReturnType<typeof useEditor>,
  blockId: string,
): MacroEdit | null {
  let parent = editor.getParentBlock(blockId);
  while (parent && (parent.type as string) !== MACRO_EDITABLE_TYPE) {
    parent = editor.getParentBlock(parent.id);
  }
  const macroBlock = parent && editor.getParentBlock(parent.id);
  return macroBlock
    ? (macroEditing) => editMacroBlock(editor, macroBlock.id, macroEditing)
    : null;
}

export const CustomMacroEditButton: React.FC = () => {
  const macroEditing = useMacroEditing();
  const Components = useComponentsContext()!;
  const { t } = useTranslation();

  const editor = useEditor();

  // A block macro is edited when it is node-selected (clicked) or the text cursor is inside it.
  // getSelection() returns undefined for a node selection, so resolve the block from the text cursor
  // position instead — the same approach the image toolbar uses to detect a selected image block.
  const getMacroEdit = () =>
    resolveMacroEdit(editor, editor.getTextCursorPosition().block);

  // The toolbar isn't rendered again when the selected block is modified without changing the selection (e.g. on
  // undo), so the macro call to edit is read when the button is clicked, not when the button is rendered.
  const openMacroEditor = () => {
    const edit = getMacroEdit();
    if (edit && macroEditing) {
      edit(macroEditing);
    }
  };

  return (
    // Hide the edit action when no macro editor is available.
    macroEditing &&
    getMacroEdit() && (
      <Components.FormattingToolbar.Button
        className={"bn-button"}
        data-test="editMacro"
        label={t("blocknote.linkToolbar.macros.edit.label")}
        mainTooltip={t("blocknote.linkToolbar.macros.edit.tooltip")}
        icon={<RiPencilFill />}
        onClick={openMacroEditor}
      />
    )
  );
};
