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
import type { MacroCall } from "../../misc/macroInvocation";

/*
 * The parameters and the content of a macro call that the macro output uses verbatim (non-generated content) are
 * marked in the output with `xwikiEditable` nodes, and their value is a BlockNote fragment. Some of them are edited in
 * place: their value moves from the macro call to a child block of the macro block (an "editable area"), so that it
 * is edited like the rest of the content (concurrent changes are merged, undo works, the toolbars apply). The macro
 * block is a layout block whose children are the editable areas, and each editable area is a layout block holding the
 * blocks of the value. The output is drawn around them: the macro block draws it down to the deepest node holding all
 * the markers (the common ancestor), and each editable area draws the child of the common ancestor that holds its
 * marker, with the blocks of the value where the marker is.
 *
 * Since the editable areas are drawn one after the other, a marker is edited in place only when no other marker
 * shares its child of the common ancestor; otherwise that child would have to be drawn once for each of its markers.
 * The other values stay in the macro call, shown read-only and edited with the macro editor. The same goes for the
 * values that are not block fragments (e.g. plain text), for the markers that are not block-level (e.g. in a
 * paragraph or a table cell) and for the values with several markers.
 */

/**
 * The type of the blocks holding the parameters and the content of a macro call that are edited in place.
 */
const MACRO_EDITABLE_TYPE = "xwikiMacroEditable";

/**
 * The type of the macro blocks that can have editable areas.
 */
const MACRO_BLOCK_TYPE = "xwikiMacroBlock";

/**
 * The type of the nodes marking, in the macro output, where a parameter or the content of the macro call is used
 * verbatim.
 */
const EDITABLE_MARKER_TYPE = "xwikiEditable";

/**
 * The macro nodes, whose output has its own markers.
 */
const MACRO_TYPES = new Set([MACRO_BLOCK_TYPE, "xwikiInlineMacro"]);

/**
 * The types of inline content, which can't be part of a block fragment.
 */
const INLINE_TYPES = new Set(["text", "link", "xwikiInlineMacro"]);

/**
 * A raw (JSON) node of a macro output or of the edited content.
 */
type RawNode = {
  type?: unknown;
  id?: unknown;
  name?: unknown;
  props?: Record<string, unknown>;
  content?: unknown;
  children?: unknown;
};

/**
 * A marker found in a macro output.
 */
type Marker = {
  /**
   * The marker node.
   */
  node: RawNode;

  /**
   * The name of the parameter whose value is used where the marker is, or the empty string for the macro content.
   */
  name: string;

  /**
   * The ancestors of the marker, from the output root (excluded) down to its parent.
   */
  ancestors: RawNode[];

  /**
   * Whether the marker is a block (found among the child blocks of its parent, or at the root of the output) rather
   * than inline content.
   */
  block: boolean;
};

/**
 * The markers of a macro output, with the deepest node holding all of them.
 */
type MarkerAnalysis = {
  /**
   * The markers, in document order.
   */
  markers: Marker[];

  /**
   * The child blocks of the deepest node holding all the markers (the output itself when they don't share an
   * ancestor).
   */
  siblings: unknown[];

  /**
   * @param marker - one of the markers
   * @returns the child of the common ancestor that holds the given marker (or the marker itself)
   */
  childOf(marker: Marker): RawNode;

  /**
   * @param marker - one of the markers
   * @returns whether the given marker can be edited in place: it's a block, it's the only marker of its parameter (or
   *   content) and it's the only marker in its child of the common ancestor
   */
  isEditable(marker: Marker): boolean;
};

function isObject(value: unknown): value is RawNode {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function asArray(value: unknown): unknown[] {
  if (Array.isArray(value)) {
    return value;
  }
  return isObject(value) ? [value] : [];
}

/**
 * @param node - an output node
 * @returns the inline content of the given node: its content, or the content of its cells for a table
 */
function getInlineContent(node: RawNode): unknown[] {
  if (node.type !== "table") {
    return asArray(node.content);
  }
  const rows = (node.content as { rows?: { cells?: unknown[] }[] })?.rows;
  return (rows ?? [])
    .flatMap((row) => row.cells ?? [])
    .flatMap((cell) => asArray(isObject(cell) ? cell.content : cell));
}

/**
 * Collects the markers of the given nodes, in document order, without entering the nested macros (whose markers are
 * for their own macro call).
 */
function collectMarkers(
  nodes: unknown[],
  ancestors: RawNode[],
  block: boolean,
  markers: Marker[],
): void {
  for (const node of nodes) {
    if (!isObject(node) || MACRO_TYPES.has(node.type as string)) {
      continue;
    }
    if (node.type === EDITABLE_MARKER_TYPE) {
      const name = typeof node.name === "string" ? node.name : "";
      markers.push({ node, name, ancestors, block });
    } else {
      const path = [...ancestors, node];
      collectMarkers(getInlineContent(node), path, false, markers);
      collectMarkers(asArray(node.children), path, true, markers);
    }
  }
}

/**
 * @param markers - markers of a macro output
 * @returns the depth of the deepest common ancestor of the given markers (0 when it's the output root)
 */
function getCommonAncestorDepth(markers: Marker[]): number {
  const first = markers[0].ancestors;
  let depth = 0;
  while (
    depth < first.length &&
    markers.every((marker) => marker.ancestors[depth] === first[depth])
  ) {
    depth++;
  }
  return depth;
}

/**
 * @param output - a macro output
 * @returns the markers of the given output, or undefined if it has none
 */
// eslint-disable-next-line max-statements
function analyzeMarkers(output: unknown): MarkerAnalysis | undefined {
  const root = asArray(output);
  const markers: Marker[] = [];
  collectMarkers(root, [], true, markers);
  if (!markers.length) {
    return undefined;
  }

  const depth = getCommonAncestorDepth(markers);
  const commonAncestor = depth ? markers[0].ancestors[depth - 1] : undefined;
  const siblings = commonAncestor ? asArray(commonAncestor.children) : root;
  const childOf = (marker: Marker) => marker.ancestors[depth] ?? marker.node;

  const markersByChild = countBy(markers, childOf);
  const markersByName = countBy(markers, (marker) => marker.name.toLowerCase());
  return {
    markers,
    siblings,
    childOf,
    isEditable: (marker) =>
      marker.block &&
      markersByName.get(marker.name.toLowerCase()) === 1 &&
      markersByChild.get(childOf(marker)) === 1 &&
      siblings.includes(childOf(marker)),
  };
}

function countBy<K>(markers: Marker[], key: (marker: Marker) => K) {
  const counts = new Map<K, number>();
  markers.forEach((marker) =>
    counts.set(key(marker), (counts.get(key(marker)) ?? 0) + 1),
  );
  return counts;
}

/**
 * @param parameters - the parameters of a macro call
 * @param name - a parameter name, as found in the macro descriptor
 * @returns the name of the given parameter in the macro call (the parameter names are case-insensitive, and the macro
 *   call keeps the case used by the user), or undefined if the macro call doesn't have it
 */
function findParameter(
  parameters: Record<string, unknown>,
  name: string,
): string | undefined {
  const lowerName = name.toLowerCase();
  return Object.keys(parameters).find((key) => key.toLowerCase() === lowerName);
}

/**
 * @param value - the value of a parameter or of the content of a macro call
 * @returns whether the given value is a fragment of blocks, that can be edited in place
 */
function isBlockFragment(value: unknown): value is RawNode[] {
  return (
    Array.isArray(value) &&
    value.every(
      (node) => isObject(node) && !INLINE_TYPES.has(node.type as string),
    )
  );
}

/**
 * @param call - a macro call
 * @param key - a parameter of the macro call, or the empty string for its content
 * @returns the value of the given parameter, or the content of the macro call
 */
function getValue(call: MacroCall, key: string): unknown {
  return key ? call.parameters[key] : call.content;
}

/**
 * @param call - a macro call
 * @param key - a parameter of the macro call, or the empty string for its content
 * @param value - the new value of the given parameter, or the new content of the macro call
 */
function setValue(call: MacroCall, key: string, value: unknown): void {
  if (key) {
    call.parameters[key] = value;
  } else {
    call.content = value;
  }
}

/**
 * @param call - a macro call
 * @param output - the output of the given macro call
 * @returns the parameters of the given macro call (the empty string standing for its content) to edit in place, in
 *   the order of their markers in the given output
 */
function getEditableParameters(call: MacroCall, output: unknown): string[] {
  const analysis = analyzeMarkers(output);
  const keys: string[] = [];
  for (const marker of analysis?.markers ?? []) {
    const key = marker.name ? findParameter(call.parameters, marker.name) : "";
    if (
      key !== undefined &&
      analysis!.isEditable(marker) &&
      isBlockFragment(getValue(call, key))
    ) {
      keys.push(key);
    }
  }
  return keys;
}

/**
 * @param node - a raw block
 * @returns whether the given block is an empty paragraph without children
 */
function isEmptyParagraph(node: RawNode): boolean {
  return (
    node.type === "paragraph" &&
    asArray(node.content).length === 0 &&
    asArray(node.children).length === 0
  );
}

/**
 * Moves the parameters and the content of the given macro call that are edited in place to editable areas, i.e. to
 * child blocks of the macro block. The macro call keeps these parameters (and the content), with a `null` value, so
 * that their order is kept. Only the macro blocks whose call is an object and whose output is available are
 * converted, the other nodes being left untouched.
 *
 * @param macroNode - a raw macro block, with its call (object) and its output (mutable)
 * @param output - the output of the given macro call
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
function extractInPlaceEditables(
  macroNode: Record<string, unknown>,
  output: unknown,
): void {
  const call = (macroNode.props as Record<string, unknown> | undefined)?.call;
  if (macroNode.type !== MACRO_BLOCK_TYPE || !isObject(call)) {
    return;
  }
  const macroCall = call as unknown as MacroCall;
  macroCall.parameters = macroCall.parameters ?? {};
  const keys = getEditableParameters(macroCall, output);
  if (!keys.length) {
    return;
  }
  macroNode.children = keys.map((key) => {
    const value = getValue(macroCall, key) as RawNode[];
    setValue(macroCall, key, null);
    return {
      type: MACRO_EDITABLE_TYPE,
      props: { name: key },
      // An editable area holds at least one block.
      children: value.length ? value : [{ type: "paragraph" }],
    };
  });
}

/**
 * Puts the values of the editable areas of the given macro block back into its call: the reverse of
 * {@link extractInPlaceEditables}. A parameter (or the content) whose editable area was removed gets an empty value,
 * and an editable area holding only an empty paragraph gives an empty value.
 *
 * @param macroNode - a raw macro block, whose call is an object (mutable)
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
function restoreInPlaceEditables(macroNode: Record<string, unknown>): void {
  const call = (macroNode.props as Record<string, unknown> | undefined)?.call;
  if (macroNode.type !== MACRO_BLOCK_TYPE || !isObject(call)) {
    return;
  }
  mergeEditables(call as unknown as MacroCall, asArray(macroNode.children));
  macroNode.children = [];
}

/**
 * Puts the values of the given editable areas into the given macro call.
 *
 * @param call - a macro call (mutable)
 * @param children - the child blocks of the macro block
 */
function mergeEditables(call: MacroCall, children: unknown[]): void {
  call.parameters = call.parameters ?? {};
  const merged = new Set<string>();
  children.filter(isObject).forEach((child) => {
    const key = child.props?.name;
    if (
      child.type !== MACRO_EDITABLE_TYPE ||
      typeof key !== "string" ||
      merged.has(key)
    ) {
      return;
    }
    merged.add(key);
    const value = asArray(child.children);
    setValue(
      call,
      key,
      value.length === 1 && isEmptyParagraph(value[0] as RawNode) ? [] : value,
    );
  });
  // The parameters (or the content) whose editable area was removed.
  Object.entries(call.parameters)
    .filter(([, value]) => value === null)
    .forEach(([key]) => (call.parameters[key] = []));
  if (call.content === null) {
    call.content = [];
  }
}

/**
 * @param block - a macro block of the edited content, whose call is a JSON string
 * @returns the call of the given macro block, with the values of its editable areas
 */
function getMacroCallWithEditables(block: {
  props: { call: string };
  children?: unknown[];
}): MacroCall {
  const call = JSON.parse(block.props.call) as MacroCall;
  // The blocks of the editable areas are copied, so that the returned macro call can be modified.
  mergeEditables(call, structuredClone(block.children ?? []));
  return call;
}

export {
  MACRO_EDITABLE_TYPE,
  analyzeMarkers,
  extractInPlaceEditables,
  findParameter,
  getEditableParameters,
  getMacroCallWithEditables,
  restoreInPlaceEditables,
};
export type { Marker, MarkerAnalysis };
