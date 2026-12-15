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
import { BlockNoteForTest } from "./BlockNote.story";
import { FULL_SYNTAX } from "./syntax.mock";
import type { BlockType } from "../../blocknote";
import type { MacroBlockInvocation } from "../../services/macroEditor";

/**
 * The call of a box macro whose title and content are edited in place (their value is in the editable areas).
 */
const BOX_CALL = JSON.stringify({
  name: "box",
  parameters: { title: null, cssClass: "note" },
  content: null,
});

/**
 * The output of the box macro: an icon, then the title and the content, each in its own group.
 */
const BOX_OUTPUT = [
  {
    type: "xwikiGroup",
    props: { xwikiParameters: { class: "box" } },
    children: [
      { type: "paragraph", props: {}, content: "Icon" },
      {
        type: "xwikiGroup",
        props: { xwikiParameters: { class: "box-title" } },
        children: [{ type: "xwikiEditable", name: "title" }],
      },
      {
        type: "xwikiGroup",
        props: { xwikiParameters: { class: "box-content" } },
        children: [{ type: "xwikiEditable" }],
      },
    ],
  },
];

function paragraph(id: string, text: string) {
  return { id, type: "paragraph", props: {}, content: text, children: [] };
}

/**
 * @param withOutput - whether the output of the box macro is available
 * @returns the edited content: a box macro with its editable areas, followed by a paragraph
 */
function content(): BlockType[] {
  return [
    {
      id: "box",
      type: "xwikiMacroBlock",
      props: { call: BOX_CALL },
      children: [
        {
          id: "title",
          type: "xwikiMacroEditable",
          props: { name: "title" },
          children: [paragraph("t1", "My title")],
        },
        {
          id: "content",
          type: "xwikiMacroEditable",
          props: { name: "" },
          children: [
            paragraph("c1", "First line"),
            paragraph("c2", "Second line"),
          ],
        },
      ],
    },
    paragraph("after", "After"),
  ] as unknown as BlockType[];
}

/**
 * Renders a box macro whose title and content are edited in place, with or without its output.
 */
export const BoxMacroForTest: React.FC<{
  withOutput?: boolean;
  macroEditorResult?: MacroBlockInvocation;
}> = ({ withOutput = true, macroEditorResult }) => (
  <BlockNoteForTest
    content={content()}
    options={{
      syntax: FULL_SYNTAX,
      features: {
        macros: {
          outputs: withOutput
            ? { box: { call: BOX_CALL, output: BOX_OUTPUT } }
            : {},
        },
      },
    }}
    macroEditor={{ result: macroEditorResult }}
    showDocument
  />
);
