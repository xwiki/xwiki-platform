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
import { BoxMacroForTest } from "./MacroEditables.story";
import { clickSettled, pressKeySettled } from "./utils";
import { expect, test } from "@playwright/experimental-ct-react";
import type { Page } from "@playwright/test";

type TestBlock = {
  type: string;
  props: Record<string, unknown>;
  content?: { text: string }[];
  children: TestBlock[];
};

/**
 * @param page - the page holding the editor
 * @returns the edited content, as the editor gives it on change
 */
async function getDocument(page: Page): Promise<TestBlock[]> {
  return JSON.parse(
    await page.locator('output[data-test="document"]').innerText(),
  );
}

/**
 * @param page - the page holding the editor
 * @param name - the name of an editable area of the box macro (empty for the content)
 * @returns the text of the blocks of the given editable area of the box macro
 */
async function getAreaTexts(page: Page, name: string): Promise<string[]> {
  const [box] = await getDocument(page);
  const area = box.children.find((child) => child.props.name === name);
  return (area?.children ?? []).map((block) =>
    (block.content ?? []).map((text) => text.text).join(""),
  );
}

/**
 * @param page - the page holding the editor
 * @returns the calls of the macro editor
 */
async function getMacroEditorCalls(page: Page): Promise<unknown[]> {
  return JSON.parse(
    await page.locator('output[data-test="macroEditorCalls"]').innerText(),
  );
}

test("The editable areas are drawn in place, in the macro output", async ({
  mount,
}) => {
  const component = await mount(<BoxMacroForTest />);

  const box = component.locator(".xwiki-macro-block[data-macro-name=box]");
  await expect(box.locator(".box > p").first()).toHaveText("Icon");
  await expect(
    box.locator(".box .box-title .xwiki-macro-editable-content p"),
  ).toHaveText(["My title"]);
  await expect(
    box.locator(".box .box-content .xwiki-macro-editable-content p"),
  ).toHaveText(["First line", "Second line"]);
  // Only the editable areas can be edited.
  await expect(box.locator(".box > p").first()).toHaveAttribute(
    "contenteditable",
    "false",
  );
});

test("Typing in an editable area modifies only that area", async ({
  mount,
  page,
}) => {
  const component = await mount(<BoxMacroForTest />);

  await clickSettled(page, component.locator("p", { hasText: "My title" }));
  await pressKeySettled(page, "End");
  await page.keyboard.type("!");
  await expect.poll(() => getAreaTexts(page, "title")).toEqual(["My title!"]);
  expect(await getAreaTexts(page, "")).toEqual(["First line", "Second line"]);
  // The macro call keeps no value for the parameters edited in place.
  const [box] = await getDocument(page);
  expect(JSON.parse(box.props.call as string)).toEqual({
    name: "box",
    parameters: { title: null, cssClass: "note" },
    content: null,
  });
});

test("Enter splits a block of an editable area", async ({ mount, page }) => {
  const component = await mount(<BoxMacroForTest />);

  await clickSettled(page, component.locator("p", { hasText: "First line" }));
  await pressKeySettled(page, "End");
  await pressKeySettled(page, "Enter");
  await page.keyboard.type("Middle line");
  await expect
    .poll(() => getAreaTexts(page, ""))
    .toEqual(["First line", "Middle line", "Second line"]);
});

test("The editable areas are not merged with each other", async ({
  mount,
  page,
}) => {
  const component = await mount(<BoxMacroForTest />);

  await clickSettled(page, component.locator("p", { hasText: "First line" }));
  await pressKeySettled(page, "Home");
  await pressKeySettled(page, "Backspace");
  await clickSettled(page, component.locator("p", { hasText: "My title" }));
  await pressKeySettled(page, "End");
  await pressKeySettled(page, "Delete");
  await page.keyboard.type("!");

  await expect.poll(() => getAreaTexts(page, "title")).toEqual(["My title!"]);
  expect(await getAreaTexts(page, "")).toEqual(["First line", "Second line"]);
});

test("A click on the macro output shows the action to edit the macro", async ({
  mount,
  page,
}) => {
  const component = await mount(<BoxMacroForTest />);

  await clickSettled(page, component.locator(".box > p").first());
  await page.locator('button[data-test="editMacro"]').click();

  // The macro editor gets the values of the editable areas.
  expect(await getMacroEditorCalls(page)).toEqual([
    {
      action: "edit",
      syntax: expect.any(String),
      invocation: expect.objectContaining({
        kind: "block",
        id: "box",
      }),
    },
  ]);
  const [call] = (await getMacroEditorCalls(page)) as {
    invocation: { params: { title: unknown }; body: unknown };
  }[];
  expect(JSON.stringify(call.invocation.params.title)).toContain("My title");
  expect(JSON.stringify(call.invocation.body)).toContain("Second line");
});

test("A double-click on the macro output opens the macro editor", async ({
  mount,
  page,
}) => {
  const component = await mount(<BoxMacroForTest />);

  await component.locator(".box > p").first().dblclick();
  await expect.poll(() => getMacroEditorCalls(page)).toHaveLength(1);

  // A double-click in an editable area selects a word.
  await component.locator("p", { hasText: "First line" }).dblclick();
  await expect(page.locator(".bn-formatting-toolbar")).toBeVisible();
  expect(await getMacroEditorCalls(page)).toHaveLength(1);
});

test("The content around the macro is not merged with the editable areas", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(<BoxMacroForTest />);

  await clickSettled(page, component.locator("p", { hasText: "After" }));
  await pressKeySettled(page, "Home");
  await pressKeySettled(page, "Backspace");
  await clickSettled(page, component.locator("p", { hasText: "Second line" }));
  await pressKeySettled(page, "End");
  await pressKeySettled(page, "Delete");
  await page.keyboard.type("!");

  await expect
    .poll(() => getAreaTexts(page, ""))
    .toEqual(["First line", "Second line!"]);
  const document = await getDocument(page);
  expect(document[1].content?.map((text) => text.text).join("")).toBe("After");
});

test("The editable areas are drawn after the macro placeholder without output", async ({
  mount,
  page,
}) => {
  const component = await mount(<BoxMacroForTest withOutput={false} />);

  const box = component.locator(".xwiki-macro-block[data-macro-name=box]");
  await expect(box.locator(".xwiki-macro-placeholder")).toHaveText("macro:box");
  await expect(box.locator(".xwiki-macro-editable-content p")).toHaveText([
    "My title",
    "First line",
    "Second line",
  ]);

  await clickSettled(page, component.locator("p", { hasText: "Second line" }));
  await pressKeySettled(page, "End");
  await page.keyboard.type("!");
  await expect
    .poll(() => getAreaTexts(page, ""))
    .toEqual(["First line", "Second line!"]);
});

test("The macro call returned by the macro editor replaces the editable areas, until undone", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BoxMacroForTest
      macroEditorResult={{
        kind: "block",
        id: "box",
        params: { title: "New title", cssClass: "note" },
        body: { type: "raw", content: "New content." },
      }}
    />,
  );

  await clickSettled(page, component.locator(".box > p").first());
  await page.locator('button[data-test="editMacro"]').click();

  await expect
    .poll(async () => (await getDocument(page))[0].children)
    .toEqual([]);
  const [box] = await getDocument(page);
  expect(JSON.parse(box.props.call as string)).toEqual({
    name: "box",
    parameters: { title: "New title", cssClass: "note" },
    content: "New content.",
  });

  // Undo brings back the editable areas, and the macro stays selected.
  // The macro editor is closed without focusing the editor back.
  await component.locator(".ProseMirror").focus();
  await pressKeySettled(page, "ControlOrMeta+z");
  await expect
    .poll(() => getAreaTexts(page, ""))
    .toEqual(["First line", "Second line"]);
  await expect(page.locator('button[data-test="editMacro"]')).toBeVisible();
});
