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
import {
  contributeFeatures,
  editorFeatureName,
} from "../../features/editorFeature";
import { createElement } from "react";
import { afterEach, describe, expect, test, vi } from "vitest";
import { mock } from "vitest-mock-extended";
import type {
  EditorFeature,
  FeatureContext,
  FeatureContribution,
} from "../../features/editorFeature";
import type { Container } from "inversify";

/**
 * @param id - the id of the feature
 * @param contribution - what the feature contributes
 * @returns a feature contributing the given contribution
 */
function feature(
  id: string,
  contribution?: FeatureContribution,
): EditorFeature {
  return { id, contribute: vi.fn(() => contribution) };
}

/**
 * @param boundFeatures - the features bound in the service container
 * @param features - the options of the features
 * @returns the context of an editor instance whose service container holds the given features
 */
function context(
  boundFeatures: EditorFeature[] = [],
  features?: Record<string, unknown>,
): FeatureContext {
  const serviceContainer = mock<Container>();
  serviceContainer.isBound.mockImplementation(
    (name) => name === editorFeatureName && boundFeatures.length > 0,
  );
  serviceContainer.getAll.mockImplementation((name) =>
    name === editorFeatureName ? boundFeatures : [],
  );
  return {
    options: { features },
    serviceContainer,
    syntax: {},
    t: (key: string) => key,
    getInstance: vi.fn(),
  } as unknown as FeatureContext;
}

describe("contributeFeatures", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe("merging", () => {
    test("merges the contributions of the bound features, in the order they are found", () => {
      const merged = contributeFeatures(
        context([
          feature("first", {
            slashMenuItems: () => [{ title: "first", onItemClick: () => {} }],
            components: "first component",
          }),
          feature("second", {
            slashMenuItems: () => [{ title: "second", onItemClick: () => {} }],
            formattingToolbar: { blockTypeSelectItems: [] },
            components: "second component",
          }),
        ]),
      );

      expect(merged.slashMenuItems().map(({ title }) => title)).toEqual([
        "first",
        "second",
      ]);
      expect(merged.components).toEqual([
        "first component",
        "second component",
      ]);
    });

    test("merges the block handle menu items of the features, in the order they are found", () => {
      const merged = contributeFeatures(
        context([
          feature("first", {
            dragHandleMenu: {
              items: [createElement("first", { key: "first" })],
            },
          }),
          feature("second", {
            dragHandleMenu: {
              items: [createElement("second", { key: "second" })],
            },
          }),
        ]),
      );

      expect(merged.dragHandleMenu.items.map(({ key }) => key)).toEqual([
        "first",
        "second",
      ]);
    });
  });

  describe("enabling", () => {
    test("doesn't ask a disabled feature for its contribution", () => {
      const disabled = feature("disabled", { components: "disabled" });
      const enabled = feature("enabled", { components: "enabled" });

      const merged = contributeFeatures(
        context([disabled, enabled], { disabled: false, enabled: {} }),
      );

      expect(disabled.contribute).not.toHaveBeenCalled();
      expect(merged.components).toEqual(["enabled"]);
    });

    test("asks a feature that is disabled by default for its contribution only when its options are set", () => {
      const optIn: EditorFeature = {
        ...feature("optIn", { components: "optIn" }),
        enabledByDefault: false,
      };

      expect(contributeFeatures(context([optIn])).components).toEqual([]);
      expect(
        contributeFeatures(context([optIn], { optIn: false })).components,
      ).toEqual([]);
      expect(
        contributeFeatures(context([optIn], { optIn: true })).components,
      ).toEqual(["optIn"]);
      expect(
        contributeFeatures(context([optIn], { optIn: {} })).components,
      ).toEqual(["optIn"]);
    });
  });

  test("contributes nothing when no feature is bound", () => {
    const merged = contributeFeatures(context());

    expect(merged.slashMenuItems()).toEqual([]);
    expect(merged.components).toEqual([]);
  });

  test("passes the context of the editor instance to the features", () => {
    const bound = feature("bound");
    const editorContext = context([bound]);

    contributeFeatures(editorContext);

    expect(bound.contribute).toHaveBeenCalledWith(editorContext);
  });

  test("keeps the other features when one of them fails", () => {
    const consoleError = vi
      .spyOn(console, "error")
      .mockImplementation(() => {});
    const failing: EditorFeature = {
      id: "failing",
      contribute: () => {
        throw new Error("Feature failed");
      },
    };

    const merged = contributeFeatures(
      context([failing, feature("other", { components: "other" })]),
    );

    expect(merged.components).toEqual(["other"]);
    expect(consoleError).toHaveBeenCalledWith(
      "The editor feature [failing] failed.",
      expect.objectContaining({ message: "Feature failed" }),
    );
  });

  test("keeps the first of the BlockNote options and the block toolbars set by several features, and reports it", () => {
    const consoleError = vi
      .spyOn(console, "error")
      .mockImplementation(() => {});
    const firstUpload = vi.fn();
    const firstToolbar = vi.fn();

    const merged = contributeFeatures(
      context([
        feature("first", {
          blockNoteOptions: { uploadFile: firstUpload },
          formattingToolbar: { blockToolbars: { image: firstToolbar } },
        }),
        feature("second", {
          blockNoteOptions: { uploadFile: vi.fn() },
          formattingToolbar: { blockToolbars: { image: vi.fn() } },
        }),
      ]),
    );

    expect(merged.blockNoteOptions.uploadFile).toBe(firstUpload);
    expect(merged.formattingToolbar.blockToolbars.image).toBe(firstToolbar);
    expect(consoleError).toHaveBeenCalledWith(
      "The BlockNote option [uploadFile] is set by several editor features. Only the first one is taken into account.",
    );
    expect(consoleError).toHaveBeenCalledWith(
      "The toolbar of the block type [image] is set by several editor features. Only the first one is taken into account.",
    );
  });

  test("keeps the first of the slash menu items replacing the same default item, and reports it", () => {
    const consoleError = vi
      .spyOn(console, "error")
      .mockImplementation(() => {});
    const first = { key: "image", title: "First", onItemClick: vi.fn() };
    const added = { title: "Added", onItemClick: vi.fn() };

    const merged = contributeFeatures(
      context([
        feature("first", { slashMenuItems: () => [first, added] }),
        feature("second", {
          slashMenuItems: () => [
            { key: "image", title: "Second", onItemClick: vi.fn() },
          ],
        }),
      ]),
    );

    expect(merged.slashMenuItems()).toEqual([first, added]);
    expect(consoleError).toHaveBeenCalledWith(
      "The slash menu item [image] is replaced by several editor features. Only the first one is taken into account.",
    );
  });

  test("merges the types added to the schema, keeping the first of the types added by several features, and reports it", () => {
    const consoleError = vi
      .spyOn(console, "error")
      .mockImplementation(() => {});
    const firstSpec = {};
    const otherSpec = {};

    const merged = contributeFeatures(
      context([
        feature("first", {
          schema: {
            blockSpecs: { chart: firstSpec },
            inlineContentSpecs: { mention: firstSpec },
          },
        } as unknown as FeatureContribution),
        feature("second", {
          schema: { blockSpecs: { chart: otherSpec, gallery: otherSpec } },
        } as unknown as FeatureContribution),
      ]),
    );

    expect(merged.schema.blockSpecs).toEqual({
      chart: firstSpec,
      gallery: otherSpec,
    });
    expect(merged.schema.blockSpecs.chart).toBe(firstSpec);
    expect(merged.schema.inlineContentSpecs).toEqual({ mention: firstSpec });
    expect(consoleError).toHaveBeenCalledWith(
      "The block type [chart] is set by several editor features. Only the first one is taken into account.",
    );
  });

  test("merges nothing when the features contribute nothing", () => {
    const merged = contributeFeatures(context([feature("nothing")]));

    expect(merged.schema).toEqual({
      blockSpecs: {},
      inlineContentSpecs: {},
      styleSpecs: {},
    });
    expect(merged.blockNoteExtensions).toEqual([]);
    expect(merged.blockNoteOptions).toEqual({});
    expect(merged.slashMenuItems()).toEqual([]);
    expect(merged.formattingToolbar).toEqual({
      items: [],
      blockTypeSelectItems: [],
      blockToolbars: {},
    });
    expect(merged.dragHandleMenu).toEqual({ items: [] });
    expect(merged.components).toEqual([undefined]);
  });
});
