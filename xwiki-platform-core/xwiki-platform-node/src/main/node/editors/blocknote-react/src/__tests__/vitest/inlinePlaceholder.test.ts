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

import { createPlaceholderRules } from "../../components/Placeholder/inlinePlaceholder";
import { describe, expect, it } from "vitest";

describe("createPlaceholderRules", () => {
  const selector = (filter: string) =>
    `.editor .bn-block-content${filter} .bn-inline-content:has(> .ProseMirror-trailingBreak:only-child)::before`;

  it("puts the block type rules last, so that they win over the empty document and focused block ones", () => {
    expect(
      createPlaceholderRules("editor", {
        default: "Type here",
        emptyDocument: "Start writing",
        heading: "Heading",
      }),
    ).toEqual([
      `${selector("[data-is-empty-and-focused]")} { content: "Type here"; }`,
      `${selector("[data-is-only-empty-block]")} { content: "Start writing"; }`,
      `${selector('[data-content-type="heading"]')} { content: "Heading"; }`,
    ]);
  });

  it("skips the placeholders that have no text", () => {
    expect(
      createPlaceholderRules("editor", {
        default: "Type here",
        emptyDocument: undefined,
      }),
    ).toEqual([
      `${selector("[data-is-empty-and-focused]")} { content: "Type here"; }`,
    ]);
  });

  it("escapes the placeholder text", () => {
    expect(createPlaceholderRules("editor", { quote: 'Say "hi"' })).toEqual([
      `${selector('[data-content-type="quote"]')} { content: "Say \\"hi\\""; }`,
    ]);
  });
});
