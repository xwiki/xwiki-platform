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
import "./macro.css";
import {
  MACRO_EDITABLE_TYPE,
  getMacroCallWithEditables,
} from "./macroEditables";
import { useMacroEditing } from "./macroEditing";
import { computeMacroLayout, useEditableAreaLayout } from "./macroLayout";
import { MacroOutput } from "./macroOutput";
import { useMacroOutput } from "./macroOutputCache";
import {
  invocationToMacroCall,
  macroCallToInvocation,
} from "../../misc/macroInvocation";
import {
  createReactBlockSpec,
  createReactInlineContentSpec,
} from "@blocknote/react";
import { NodeSelection } from "prosemirror-state";
import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
} from "react";
import type { MacroCall } from "../../misc/macroInvocation";
import type { MacroEditing } from "./macroEditing";
import type { MacroLayoutStore } from "./macroLayout";
import type { OutputNode } from "./macroOutput";
import type { MacroOutputCache } from "./macroOutputCache";
import type { BlockNoteEditor } from "@blocknote/core";
import type { MouseEvent, RefObject } from "react";

// eslint-disable-next-line @typescript-eslint/no-explicit-any
type AnyEditor = BlockNoteEditor<any, any, any>;

/**
 * An editable area: a child block of a macro block, holding the blocks of a parameter (or of the content) of the macro
 * call, edited in place.
 */
type EditableAreaBlock = { id: string; props: { name: string } };

/**
 * @param outputs - the output of the macro calls of the editor instance
 * @param id - identifies the macro call (the block id or the `id` property)
 * @param call - the current macro call (JSON)
 * @returns the server-rendered output of the specified macro call, or an empty array if not available; the calling
 *   component is rendered again when a new output is cached for the macro call
 */
function useOutput(
  outputs: MacroOutputCache,
  id: string,
  call: string,
): OutputNode[] {
  return (useMacroOutput(outputs, id, call) ?? []) as OutputNode[];
}

/**
 * @param slotRef - the ref that BlockNote gives to a frame, to mount the child blocks of the block
 * @returns a ref to attach to the element holding the child blocks of the block, and that element; used to tell the
 *   events on the frame (the macro output) from the events on the child blocks
 */
function useSlot(
  slotRef: (element: HTMLElement | null) => void,
): [(element: HTMLElement | null) => void, RefObject<HTMLElement | null>] {
  const slot = useRef<HTMLElement | null>(null);
  const ref = useCallback(
    (element: HTMLElement | null) => {
      slot.current = element;
      slotRef(element);
    },
    [slotRef],
  );
  return [ref, slot];
}

/**
 * @param slot - the element holding the child blocks of a block
 * @param event - an event on the frame of the block
 * @returns whether the given event happened on the frame itself (the macro output), not on the child blocks
 */
function isFrameEvent(
  slot: RefObject<HTMLElement | null>,
  event: MouseEvent,
): boolean {
  return !slot.current?.contains(event.target as Node);
}

/**
 * Makes the macro output drawn by a frame read-only, leaving editable only the element holding the child blocks of the
 * block (the slot). The frame root and the ancestors of the slot stay editable: ProseMirror tracks the selection only
 * while its own root is the focused editing host, which isn't the case inside an editable element nested in a
 * non-editable one. The output is drawn again when it changes, so the elements are marked after each render.
 *
 * @param root - the root element of the frame
 * @param slot - the element holding the child blocks of the block
 * @param atomic - whether the whole frame is read-only (when there are no child blocks)
 */
function useReadOnlyOutput(
  root: RefObject<HTMLElement | null>,
  slot: RefObject<HTMLElement | null>,
  atomic = false,
): void {
  useLayoutEffect(() => {
    const markReadOnly = (element: Element) => {
      for (const child of Array.from(element.children)) {
        if (child === slot.current) {
          continue;
        } else if (slot.current && child.contains(slot.current)) {
          markReadOnly(child);
        } else if (child.getAttribute("contenteditable") !== "false") {
          child.setAttribute("contenteditable", "false");
        }
      }
    };
    if (root.current) {
      if (atomic) {
        root.current.setAttribute("contenteditable", "false");
      } else {
        root.current.removeAttribute("contenteditable");
        markReadOnly(root.current);
      }
    }
  });
}

/**
 * Selects the given macro block (node selection), as a click on an atomic block does. A click on the macro output
 * needs this because BlockNote leaves the events on the frame of a block to the frame.
 *
 * @param editor - the editor holding the macro block
 * @param id - the id of the macro block
 */
function selectMacroBlock(editor: AnyEditor, id: string): void {
  const view = editor.prosemirrorView;
  if (!view) {
    return;
  }
  let position: number | undefined;
  view.state.doc.descendants((node, pos) => {
    if (position === undefined && node.attrs.id === id) {
      position = pos;
    }
    return position === undefined;
  });
  if (position !== undefined) {
    view.dispatch(
      view.state.tr.setSelection(
        NodeSelection.create(view.state.doc, position),
      ),
    );
    view.focus();
  }
}

/**
 * Opens the macro editor for the given macro block, with the values of its editable areas. The macro call returned by
 * the macro editor replaces the edited one, and the editable areas are removed: the macro editor returns their values
 * in the syntax of the edited content, so they are kept in the macro call, read-only, until the content is loaded
 * again.
 *
 * @param editor - the editor holding the macro block
 * @param id - the id of the macro block
 * @param macroEditing - the macro editor
 */
function editMacroBlock(
  editor: AnyEditor,
  id: string,
  macroEditing: MacroEditing,
): void {
  const block = editor.getBlock(id);
  if (block?.type !== "xwikiMacroBlock") {
    return;
  }
  macroEditing.edit(
    macroCallToInvocation(
      getMacroCallWithEditables(
        block as unknown as Parameters<typeof getMacroCallWithEditables>[0],
      ),
      "block",
    ),
    (updated) =>
      editor.transact(() => {
        editor.updateBlock(id, {
          props: { call: JSON.stringify(invocationToMacroCall(updated)) },
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } as any);
        // BlockNote keeps the child blocks when updating a block with no children, so they are removed explicitly.
        const areas = editor.getBlock(id)?.children ?? [];
        if (areas.length) {
          editor.removeBlocks(areas);
        }
      }),
  );
}

/**
 * @param editor - the editor holding the macro block
 * @param id - the id of the macro block
 * @param macroEditing - the macro editor, if available
 * @param slot - the element holding the child blocks of the frame
 * @returns the handlers of the mouse events on the frame of a macro block or of one of its editable areas: a click on
 *   the macro output selects the macro block and a double-click opens the macro editor, while the events on the
 *   child blocks are left to the editor
 */
function useMacroFrameEvents(
  editor: AnyEditor,
  id: () => string | undefined,
  macroEditing: MacroEditing | undefined,
  slot: RefObject<HTMLElement | null>,
) {
  return {
    onMouseDown: (event: MouseEvent) => {
      const macroId = id();
      if (event.button === 0 && macroId && isFrameEvent(slot, event)) {
        // Prevent the browser from selecting the text of the macro output.
        event.preventDefault();
        selectMacroBlock(editor, macroId);
      }
    },
    onDoubleClick: (event: MouseEvent) => {
      const macroId = id();
      if (macroEditing && macroId && isFrameEvent(slot, event)) {
        editMacroBlock(editor, macroId, macroEditing);
      }
    },
  };
}

/**
 * Computes how the output of a macro block is drawn around its editable areas, and shares it with the editable areas.
 *
 * @param block - the macro block
 * @param output - the output of the macro call
 * @param call - the macro call
 * @param layouts - shares the layout of the macro blocks with their editable areas
 * @returns how the output of the given macro block is drawn around its editable areas
 */
function useMacroLayout(
  block: { id: string; children: EditableAreaBlock[] },
  output: OutputNode[],
  call: MacroCall,
  layouts: MacroLayoutStore,
) {
  // The frame is drawn again when the content of the editable areas changes, but the layout depends only on their
  // names and order.
  const areasKey = JSON.stringify(
    (block.children ?? []).map((area) => [area.id, area.props.name]),
  );
  const layout = useMemo(
    () =>
      computeMacroLayout(
        output,
        call,
        (JSON.parse(areasKey) as [string, string][]).map(([id, name]) => ({
          id,
          name,
        })),
      ),
    [output, call, areasKey],
  );
  useLayoutEffect(
    () => layouts.publish(block.id, layout.areas),
    [layouts, block.id, layout],
  );
  useEffect(
    () => () => layouts.publish(block.id, new Map()),
    [layouts, block.id],
  );
  return layout;
}

/**
 * Draws a macro block: the macro output, with its editable areas where the output has their markers (see
 * {@link computeMacroLayout}), or after it when the output doesn't have their markers (e.g. when there's no output).
 */
function MacroBlockFrame({
  block,
  editor,
  slotRef,
  outputs,
  layouts,
}: {
  readonly block: {
    id: string;
    props: { call: string };
    children: EditableAreaBlock[];
  };
  readonly editor: AnyEditor;
  readonly slotRef: (element: HTMLElement | null) => void;
  readonly outputs: MacroOutputCache;
  readonly layouts: MacroLayoutStore;
}) {
  const callJSON = block.props.call;
  const call = useMemo(() => JSON.parse(callJSON) as MacroCall, [callJSON]);
  const output = useOutput(outputs, block.id, callJSON);
  const layout = useMacroLayout(block, output, call, layouts);

  const [setSlot, slot] = useSlot(slotRef);
  const root = useRef<HTMLDivElement>(null);
  useReadOnlyOutput(root, slot, !block.children?.length);
  const events = useMacroFrameEvents(
    editor,
    () => block.id,
    useMacroEditing(),
    slot,
  );
  const content = useMemo(() => {
    // Holds the editable areas.
    const areas = <div className="xwiki-macro-editables" ref={setSlot} />;
    if (!output.length) {
      return (
        <>
          <span className="xwiki-macro-placeholder">macro:{call.name}</span>
          {areas}
        </>
      );
    }
    const replacements = new Map<OutputNode, React.ReactNode>(
      layout.drawnByAreas.map((node) => [node, null]),
    );
    if (layout.slotAt !== undefined) {
      replacements.set(layout.slotAt, areas);
    }
    return (
      <>
        <MacroOutput
          nodes={output}
          call={call}
          inline={false}
          outputs={outputs}
          replacements={replacements}
        />
        {layout.slotAt === undefined && areas}
      </>
    );
  }, [output, call, layout, outputs, setSlot]);

  return (
    // The frame takes the place of the block content element of BlockNote, and gets the same spacing.
    <div className="xwiki-macro-block-frame">
      <div
        className="xwiki-macro-block"
        data-macro-name={call.name}
        title={"macro:" + call.name}
        ref={root}
        {...events}
      >
        {content}
      </div>
    </div>
  );
}

/**
 * Draws an editable area of a macro block: its blocks, inside the fragment of the macro output that holds its marker
 * (see {@link computeMacroLayout}), or alone when the macro output doesn't have its marker.
 */
function EditableAreaFrame({
  block,
  editor,
  slotRef,
  outputs,
  layouts,
}: {
  readonly block: EditableAreaBlock;
  readonly editor: AnyEditor;
  readonly slotRef: (element: HTMLElement | null) => void;
  readonly outputs: MacroOutputCache;
  readonly layouts: MacroLayoutStore;
}) {
  const layout = useEditableAreaLayout(layouts, block.id);
  const [setSlot, slot] = useSlot(slotRef);
  const root = useRef<HTMLDivElement>(null);
  useReadOnlyOutput(root, slot);
  // The events on the macro output drawn by the editable area are handled as if they happened on the macro block.
  const events = useMacroFrameEvents(
    editor,
    () => editor.getParentBlock(block.id)?.id,
    useMacroEditing(),
    slot,
  );
  const content = useMemo(() => {
    const blocks = (
      <div className="xwiki-macro-editable-content" ref={setSlot} />
    );
    return layout ? (
      <MacroOutput
        nodes={layout.nodes}
        call={layout.call}
        inline={false}
        outputs={outputs}
        replacements={new Map([[layout.marker, blocks]])}
      />
    ) : (
      blocks
    );
  }, [layout, outputs, setSlot]);

  return (
    <div
      className="xwiki-macro-editable"
      data-parameter-name={block.props.name}
      ref={root}
      {...events}
    >
      {content}
    </div>
  );
}

/**
 * BlockNote block spec for an XWiki macro call (block macro).
 * `props.call` holds the macro call as a JSON string, serialized/deserialized
 * by `XWikiBlockNoteProcessor` on load/save. Not exposed in the slash menu.
 *
 * The server-rendered macro output is not stored in the block: it is retrieved by block id from the given output of the
 * macro calls of the editor instance, initialized by the integration (see `MacroFeatureOptions.outputs`). The output
 * is rendered for the current user (it can contain information that only the current user is allowed to view) so it
 * must not be part of the edited content, which is shared with the other users when editing in realtime.
 *
 * The output is rendered as React components by {@link MacroOutput}, so a macro whose parameter/content is used
 * verbatim (an `xwikiEditable` marker) and contains nested macro calls resolves through plain React composition, to
 * any depth. A double-click on the output opens the macro editor; a double-click inside a nested macro bubbles up to
 * it, so the whole macro island is edited as one call.
 *
 * The macro block is a layout block whose children are its editable areas (see `macroEditables.ts`): the parameters
 * and the content of the macro call that are edited in place, drawn where the macro output uses them. The events on
 * the editable areas are left to the editor.
 *
 * @param outputs - the output of the macro calls of the editor instance
 * @param layouts - shares the layout of the macro blocks with their editable areas
 * @returns the factory of the block spec
 */
const createXWikiMacroBlock = (
  outputs: MacroOutputCache,
  layouts: MacroLayoutStore,
) =>
  createReactBlockSpec(
    {
      type: "xwikiMacroBlock",
      propSchema: {
        call: { default: "{}" },
      },
      content: "none",
      layoutOnly: true,
      // The macro block stays when its last editable area is removed.
      children: { allow: [MACRO_EDITABLE_TYPE], min: 0, dissolve: false },
    },
    {
      renderFrame: ({ block, editor, slotRef }) => (
        <MacroBlockFrame
          block={
            block as unknown as Parameters<typeof MacroBlockFrame>[0]["block"]
          }
          editor={editor}
          slotRef={slotRef}
          outputs={outputs}
          layouts={layouts}
        />
      ),
    },
  );

/**
 * BlockNote block spec for an editable area of a macro block: a parameter (`props.name`) or the content (empty name)
 * of the macro call, edited in place. It holds any blocks, and lives only in a macro block.
 *
 * @param outputs - the output of the macro calls of the editor instance
 * @param layouts - shares the layout of the macro blocks with their editable areas
 * @returns the factory of the block spec
 */
const createXWikiMacroEditable = (
  outputs: MacroOutputCache,
  layouts: MacroLayoutStore,
) =>
  createReactBlockSpec(
    {
      type: MACRO_EDITABLE_TYPE,
      propSchema: {
        name: { default: "" },
      },
      content: "none",
      layoutOnly: true,
      placeable: "namedOnly",
    },
    {
      // Enter on an empty block of the editable area adds a block, instead of leaving the editable area.
      experimental_keyboard: { emptyChildEnter: "stay" },
      renderFrame: ({ block, editor, slotRef }) => (
        <EditableAreaFrame
          block={block as unknown as EditableAreaBlock}
          editor={editor}
          slotRef={slotRef}
          outputs={outputs}
          layouts={layouts}
        />
      ),
    },
  );

/**
 * BlockNote inline content spec for an XWiki macro call (inline macro).
 * Mirrors {@link createXWikiMacroBlock} but for inline content: `props.call` holds the
 * macro call as a JSON string, serialized/deserialized by `XWikiBlockNoteProcessor`
 * on load/save. Not exposed in the slash menu. Inline content has no id that BlockNote
 * preserves so `props.id` is used to retrieve the server-rendered macro output.
 *
 * @param outputs - the output of the macro calls of the editor instance
 * @returns the inline content spec
 */
const createXWikiInlineMacro = (outputs: MacroOutputCache) =>
  createReactInlineContentSpec(
    {
      type: "xwikiInlineMacro",
      propSchema: {
        call: { default: "{}" },
        id: { default: "" },
      },
      content: "none",
    },
    {
      render: ({ inlineContent, updateInlineContent }) => {
        const call = JSON.parse(inlineContent.props.call) as MacroCall;
        const macroEditing = useMacroEditing();
        const output = useOutput(
          outputs,
          inlineContent.props.id,
          inlineContent.props.call,
        );
        // Double-click opens the macro editor (when available), editing the call in place.
        const onDoubleClick = macroEditing
          ? () =>
              macroEditing.edit(
                macroCallToInvocation(call, "inline"),
                (updated) =>
                  updateInlineContent({
                    type: "xwikiInlineMacro",
                    props: {
                      call: JSON.stringify(invocationToMacroCall(updated)),
                      id: inlineContent.props.id,
                    },
                    // eslint-disable-next-line @typescript-eslint/no-explicit-any
                  } as any),
              )
          : undefined;
        if (output.length) {
          return (
            <span
              className="xwiki-macro-inline"
              data-macro-name={call.name}
              title={"macro:" + call.name}
              onDoubleClick={onDoubleClick}
            >
              <MacroOutput
                nodes={output}
                call={call}
                inline={true}
                outputs={outputs}
              />
            </span>
          );
        }
        return (
          <span
            className="xwiki-macro-inline xwiki-macro-placeholder"
            data-macro-name={call.name}
            title={"macro:" + call.name}
            onDoubleClick={onDoubleClick}
          >
            macro:{call.name}
          </span>
        );
      },
    },
  );

export {
  createXWikiInlineMacro,
  createXWikiMacroBlock,
  createXWikiMacroEditable,
  editMacroBlock,
};
