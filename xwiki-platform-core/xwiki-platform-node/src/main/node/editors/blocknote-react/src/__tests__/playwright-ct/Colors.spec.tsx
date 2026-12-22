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
import { clickSettled, pressKeySettled } from "./utils";
import { expect, test } from "@playwright/experimental-ct-react";
import type { BlockType } from "../../blocknote";

function paragraph(
  props: Partial<BlockType["props"]>,
  styles: Record<string, string> = {},
): BlockType {
  return {
    id: "paragraph",
    type: "paragraph",
    props: {
      backgroundColor: "default",
      textAlignment: "left",
      textColor: "default",
      ...props,
    },
    content: [{ type: "text", text: "Some text", styles }],
    children: [],
  } as BlockType;
}

test("The formatting toolbar doesn't offer to pick colors by default", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[paragraph({})]}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  await clickSettled(page, component.locator("p.bn-inline-content"));
  await pressKeySettled(page, "Home");
  await pressKeySettled(page, "Shift+End");

  await expect(page.locator('[data-test="bold"]')).toBeVisible();
  await expect(page.locator('[data-test="colors"]')).not.toBeAttached();
});

test("The block handle menu doesn't offer to pick colors by default", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[paragraph({})]}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  await component.locator("p.bn-inline-content").hover();
  await clickSettled(page, page.locator('[data-test="dragHandle"]'));

  const menu = page.locator(".bn-drag-handle-menu");
  await expect(menu.getByText("Delete")).toBeVisible();
  await expect(menu.getByText("Colors")).not.toBeAttached();
});

test("The editor displays the palette colors of the content when the colors feature is disabled", async ({
  mount,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[paragraph({ backgroundColor: "blue" }, { textColor: "brown" })]}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );
  const editorEl = component.locator(".bn-editor");

  await expect(
    editorEl.locator('.bn-block-content[data-background-color="blue"]'),
  ).toBeAttached();
  await expect(
    editorEl.locator('[data-style-type="textColor"][data-value="brown"]'),
  ).toHaveText("Some text");
});

test("The colors feature offers to pick the color of the selected text", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[paragraph({})]}
      options={{ syntax: FULL_SYNTAX, features: { colors: true } }}
    />,
  );

  await clickSettled(page, component.locator("p.bn-inline-content"));
  await pressKeySettled(page, "Home");
  await pressKeySettled(page, "Shift+End");
  await clickSettled(page, page.locator('[data-test="colors"]'));
  await clickSettled(page, page.locator('[data-test="text-color-brown"]'));

  await expect(
    component.locator('[data-style-type="textColor"][data-value="brown"]'),
  ).toHaveText("Some text");
});

test("The colors feature offers to pick the color of a block from the block handle menu", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[paragraph({})]}
      options={{ syntax: FULL_SYNTAX, features: { colors: true } }}
    />,
  );

  await component.locator("p.bn-inline-content").hover();
  await clickSettled(page, page.locator('[data-test="dragHandle"]'));
  await page.locator(".bn-drag-handle-menu").getByText("Colors").hover();
  await clickSettled(page, page.locator('[data-test="background-color-blue"]'));

  await expect(
    component.locator('.bn-block-content[data-background-color="blue"]'),
  ).toBeAttached();
});
