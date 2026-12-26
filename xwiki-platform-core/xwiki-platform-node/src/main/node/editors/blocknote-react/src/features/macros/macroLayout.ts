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
import { analyzeMarkers } from "./macroEditables";
import { useCallback, useSyncExternalStore } from "react";
import type { MacroCall } from "../../misc/macroInvocation";
import type { Marker, MarkerAnalysis } from "./macroEditables";
import type { OutputNode } from "./macroOutput";

/**
 * What an editable area draws: a fragment of the macro output, with the blocks of the area where its marker is.
 */
type EditableAreaLayout = {
  /**
   * The output nodes to draw: the child of the common ancestor of the markers that holds the marker of the area,
   * preceded by the read-only children that come before it and after the previous marker.
   */
  nodes: OutputNode[];

  /**
   * The marker of the area, replaced by the blocks of the area.
   */
  marker: OutputNode;

  /**
   * The macro call, used to draw the read-only parameters found in the given nodes.
   */
  call: MacroCall;
};

/**
 * How the output of a macro block is drawn around its editable areas.
 */
type MacroLayout = {
  /**
   * The output node that the editable areas replace, in the output drawn by the macro block, or undefined if the
   * editable areas are drawn after the output (when none of them has a marker in the output).
   */
  slotAt?: OutputNode;

  /**
   * The other output nodes that the macro block doesn't draw, because the editable areas draw them.
   */
  drawnByAreas: OutputNode[];

  /**
   * What each editable area draws, by block id. The editable areas that are not listed are drawn without any part of
   * the output.
   */
  areas: Map<string, EditableAreaLayout>;
};

/**
 * @param analysis - the markers of the macro output
 * @param areas - the editable areas of the macro block, in document order
 * @returns the marker of each editable area that can be drawn in place, by block id: the first editable area of each
 *   parameter, if the marker of the parameter is editable in place
 */
function getPlacedMarkers(
  analysis: MarkerAnalysis,
  areas: { id: string; name: string }[],
): Map<string, Marker> {
  const placed = new Map<string, Marker>();
  const names = new Set<string>();
  for (const area of areas) {
    const name = area.name.toLowerCase();
    const marker = analysis.markers.find(
      (marker) => marker.name.toLowerCase() === name,
    );
    if (!names.has(name) && marker && analysis.isEditable(marker)) {
      placed.set(area.id, marker);
    }
    names.add(name);
  }
  return placed;
}

/**
 * Computes how the output of a macro block is drawn around its editable areas. Each editable area is placed at the
 * marker of its parameter, if it has a single one that is the only marker in its child of the common ancestor of the
 * markers (see `macroEditables.ts`). This is decided for the output of the current user, which can differ from the
 * output that the editable areas were created from (e.g. by another user, when editing in realtime).
 *
 * @param output - the output of the macro call
 * @param call - the macro call, without the values of the editable areas
 * @param areas - the editable areas of the macro block, in document order
 * @returns how the output is drawn around the editable areas
 */
// eslint-disable-next-line max-statements
function computeMacroLayout(
  output: OutputNode[],
  call: MacroCall,
  areas: { id: string; name: string }[],
): MacroLayout {
  const layout: MacroLayout = { drawnByAreas: [], areas: new Map() };
  const analysis = analyzeMarkers(output);
  const placed = analysis ? getPlacedMarkers(analysis, areas) : new Map();
  if (!analysis || !placed.size) {
    return layout;
  }

  // Each editable area draws its child of the common ancestor, preceded by the read-only children since the previous
  // one, in output order.
  const { siblings, childOf } = analysis;
  const placements = [...placed.entries()]
    .map(([id, marker]) => ({
      id,
      marker,
      index: siblings.indexOf(childOf(marker)),
    }))
    .sort((a, b) => a.index - b.index);
  placements.forEach(({ id, marker, index }, i) =>
    layout.areas.set(id, {
      nodes: siblings.slice(
        i ? placements[i - 1].index + 1 : index,
        index + 1,
      ) as OutputNode[],
      marker: marker.node as OutputNode,
      call,
    }),
  );
  const drawn = siblings.slice(
    placements[0].index,
    placements.at(-1)!.index + 1,
  ) as OutputNode[];
  layout.slotAt = drawn[0];
  layout.drawnByAreas = drawn.slice(1);
  return layout;
}

/**
 * Shares the layout computed by the macro blocks with their editable areas, which are drawn by different components
 * (each block has its own node view).
 */
class MacroLayoutStore {
  private readonly layouts = new Map<string, EditableAreaLayout>();

  private readonly areasByMacro = new Map<string, string[]>();

  private readonly listeners = new Map<string, Set<() => void>>();

  /**
   * Replaces the layout of the editable areas of a macro block, and notifies the editable areas whose layout changed.
   *
   * @param macroId - the id of the macro block
   * @param areas - what each editable area of the macro block draws, by block id (empty when the macro block is
   *   destroyed)
   */
  public publish(
    macroId: string,
    areas: Map<string, EditableAreaLayout>,
  ): void {
    const changed = new Set([
      ...(this.areasByMacro.get(macroId) ?? []),
      ...areas.keys(),
    ]);
    (this.areasByMacro.get(macroId) ?? []).forEach((id) =>
      this.layouts.delete(id),
    );
    areas.forEach((layout, id) => this.layouts.set(id, layout));
    if (areas.size) {
      this.areasByMacro.set(macroId, [...areas.keys()]);
    } else {
      this.areasByMacro.delete(macroId);
    }
    changed.forEach((id) =>
      [...(this.listeners.get(id) ?? [])].forEach((listener) => listener()),
    );
  }

  /**
   * @param areaId - the id of an editable area
   * @returns what the given editable area draws, or undefined if it's drawn without any part of the output
   */
  public get(areaId: string): EditableAreaLayout | undefined {
    return this.layouts.get(areaId);
  }

  /**
   * @param areaId - the id of an editable area
   * @param listener - called when the layout of the given editable area changes
   * @returns a function that stops listening
   */
  public subscribe(areaId: string, listener: () => void): () => void {
    const wrapper = () => listener();
    const listeners = this.listeners.get(areaId) ?? new Set();
    listeners.add(wrapper);
    this.listeners.set(areaId, listeners);
    return () => {
      listeners.delete(wrapper);
      if (!listeners.size) {
        this.listeners.delete(areaId);
      }
    };
  }
}

/**
 * @param layouts - the layout of the editable areas of the editor instance
 * @param areaId - the id of an editable area
 * @returns what the given editable area draws, or undefined; the calling component is rendered again when it changes
 */
function useEditableAreaLayout(
  layouts: MacroLayoutStore,
  areaId: string,
): EditableAreaLayout | undefined {
  const subscribe = useCallback(
    (listener: () => void) => layouts.subscribe(areaId, listener),
    [layouts, areaId],
  );
  return useSyncExternalStore(subscribe, () => layouts.get(areaId));
}

export { MacroLayoutStore, computeMacroLayout, useEditableAreaLayout };
export type { EditableAreaLayout, MacroLayout };
