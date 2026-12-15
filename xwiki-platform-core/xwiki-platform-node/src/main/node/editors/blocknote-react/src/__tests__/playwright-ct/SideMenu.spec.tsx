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
import { expect, test } from "@playwright/experimental-ct-react";
import type { BlockType } from "../../blocknote";
import type { Locator, Page } from "@playwright/test";

const INLINE_MACRO = {
  type: "xwikiInlineMacro",
  props: {
    call: JSON.stringify({ name: "mention", parameters: {} }),
    id: "mention",
  },
};

const TEXT = { type: "text", text: " some text", styles: {} };

/**
 * Hovers the block and checks that the side menu is centered on the block's first line. The tests use headings because
 * their top margin moves the block's box away from its first line.
 */
async function expectSideMenuOnFirstLine(page: Page, block: Locator) {
  const inlineContent = block.locator(".bn-inline-content").first();
  await inlineContent.hover();
  const sideMenu = page.locator(".bn-side-menu");
  await expect(sideMenu).toBeVisible();
  // Wait for floating-ui to apply the offset, which happens after the side menu is shown.
  await expect
    .poll(async () => {
      const menuBox = (await sideMenu.boundingBox())!;
      const lineBox = (await inlineContent.boundingBox())!;
      const lineHeight = parseFloat(
        await inlineContent.evaluate((el) => getComputedStyle(el).lineHeight),
      );
      return Math.abs(
        menuBox.y + menuBox.height / 2 - (lineBox.y + lineHeight / 2),
      );
    })
    .toBeLessThanOrEqual(1);
}

for (const [name, content] of [
  ["a heading starting with an inline macro", [INLINE_MACRO, TEXT]],
  ["an empty heading", []],
] as const) {
  test(`The side menu is centered on the first line of ${name}`, async ({
    mount,
    page,
  }) => {
    const component = await mount(
      <BlockNoteForTest
        content={
          [
            { type: "heading", props: { level: 2 }, content },
          ] as unknown as BlockType[]
        }
        options={{ syntax: FULL_SYNTAX }}
      />,
    );

    await expectSideMenuOnFirstLine(page, component.locator(".bn-block-outer"));
  });
}

test("The placeholder and the side menu are on the first line of an empty heading styled by the skin", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={
        [
          { type: "heading", props: { level: 2 }, content: [] },
        ] as unknown as BlockType[]
      }
      options={{ syntax: FULL_SYNTAX }}
    />,
  );
  // Like the XWiki skin, which styles the heading element rather than the block around it.
  await page.addStyleTag({
    content:
      "h2.bn-inline-content { margin-top: 20px; font-size: 21px; line-height: 23px; }",
  });

  // The placeholder is drawn on the heading element, so it takes the heading's margin and font.
  const blockContent = component.locator(".bn-block-content");
  const placeholder = await blockContent.evaluate((el) => {
    const blockNotePlaceholder = getComputedStyle(el, "::after");
    return {
      inline: getComputedStyle(el.querySelector("h2")!, "::before").content,
      // BlockNote's placeholder is hidden, but its text is still computed.
      blockNote: blockNotePlaceholder.content,
      blockNoteDisplay: blockNotePlaceholder.display,
    };
  });
  expect(placeholder).toEqual({
    inline: '"Heading"',
    blockNote: '"Heading"',
    blockNoteDisplay: "none",
  });

  await expectSideMenuOnFirstLine(page, component.locator(".bn-block-outer"));
});
