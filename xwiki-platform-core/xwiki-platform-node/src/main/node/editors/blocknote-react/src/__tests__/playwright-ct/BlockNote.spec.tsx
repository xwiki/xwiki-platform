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
import { pressKeySettled } from "./utils";
import { expect, test } from "@playwright/experimental-ct-react";
import type { BlockOfType, BlockType } from "../../blocknote";
import type { MacroWithUnknownParamsType } from "@xwiki/platform-macros-api";
import type { SyntaxConfig } from "@xwiki/platform-syntaxes-config";

test("BlockNote shows with empty content", async ({ mount }) => {
  const component = await mount(
    <BlockNoteForTest content={[]} options={{ syntax: FULL_SYNTAX }} />,
  );

  await expect(component).toBeVisible();
  await expect(component).toHaveText("");
});

test("BlockNote shows with initial content", async ({ mount }) => {
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["Hello,", "world!"])}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  await expect(component).toBeVisible();
  await expect(component).toHaveText("Hello,world!");
});

test("BlockNote's content can be modified", async ({ mount }) => {
  const component = await mount(
    <BlockNoteForTest content={[]} options={{ syntax: FULL_SYNTAX }} />,
  );

  const editorEl = component.locator(".bn-editor");

  await editorEl.fill("Some basic content!!!");
  await expect(editorEl).toHaveText("Some basic content!!!");

  await editorEl.press("Backspace");
  await editorEl.press("Backspace");
  await editorEl.press("Backspace");
  await expect(editorEl).toHaveText("Some basic content");
});

test("Allowed syntax features should be available", async ({ mount, page }) => {
  const component = await mount(
    <BlockNoteForTest content={[]} options={{ syntax: FULL_SYNTAX }} />,
  );

  const editorEl = component.locator(".bn-editor");

  await editorEl.press("/");

  const slashMenuEl = page.locator(
    "[data-floating-ui-portal] .bn-suggestion-menu",
  );

  await slashMenuEl.waitFor({ state: "attached" });

  const menuItems = await slashMenuEl
    .locator(".bn-suggestion-menu-item p:first-child")
    .all();

  const menuItemsText = await Promise.all(
    menuItems.map((item) => item.textContent()),
  );

  expect(menuItemsText).toContain("Table");
  expect(menuItemsText).toContain("Quote");
  // The images feature replaces BlockNote's "Image" item, which keeps its place.
  expect(menuItemsText.indexOf("Image")).toBeLessThan(
    menuItemsText.indexOf("Video"),
  );
});

test("Disallowed syntax features should be unavailable", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const syntax = structuredClone(FULL_SYNTAX);
  syntax.features.blocks.tables.basicTables = false;
  syntax.features.blocks.quotes = false;
  syntax.features.blocks.images.basicImages = false;

  const component = await mount(
    <BlockNoteForTest content={[]} options={{ syntax }} />,
  );

  const editorEl = component.locator(".bn-editor");

  await editorEl.press("/");

  const slashMenuEl = page.locator(
    "[data-floating-ui-portal] .bn-suggestion-menu",
  );

  await slashMenuEl.waitFor({ state: "attached" });

  const menuItems = await slashMenuEl
    .locator(".bn-suggestion-menu-item p:first-child")
    .all();

  const menuItemsText = await Promise.all(
    menuItems.map((item) => item.textContent()),
  );

  expect(menuItemsText).not.toContain("Table");
  expect(menuItemsText).not.toContain("Quote");
  expect(menuItemsText).not.toContain("Image");
});

test("A disabled editor feature leaves BlockNote's default slash menu item", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[]}
      options={{ syntax: FULL_SYNTAX, features: { images: false } }}
    />,
  );

  await component.locator(".bn-editor").click();
  await page.keyboard.type("/image");
  await expect(
    page.locator('.bn-suggestion-menu-item[aria-selected="true"]'),
  ).toContainText("Image");
  await page.keyboard.press("Enter");

  // BlockNote's "Image" item inserts an empty image block, instead of opening the image suggestions.
  await expect(
    component.locator('.bn-block-content[data-content-type="image"]'),
  ).toHaveCount(1);
  await expect(page.locator(".bn-suggestion-menu")).toHaveCount(0);
});

test("The links feature can be disabled", async ({ mount, page }) => {
  const component = await mount(
    <BlockNoteForTest
      content={[]}
      options={{ syntax: FULL_SYNTAX, features: { links: false } }}
    />,
  );

  await component.locator(".bn-editor").press("/");

  const slashMenuEl = page.locator(
    "[data-floating-ui-portal] .bn-suggestion-menu",
  );
  await slashMenuEl.waitFor({ state: "attached" });
  const menuItems = slashMenuEl.locator(
    ".bn-suggestion-menu-item p:first-child",
  );
  await expect(menuItems.filter({ hasText: /^Table$/ })).toHaveCount(1);
  await expect(menuItems.filter({ hasText: /^Link$/ })).toHaveCount(0);
});

test("The formatting toolbar offers only the text styles that the syntax supports", async ({
  mount,
  page,
}) => {
  const syntax = structuredClone(FULL_SYNTAX);
  syntax.features.inlineContents.textStyles.superscript = false;
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["Yeah"])}
      options={{ syntax }}
    />,
  );

  // Trigger the formatting toolbar.
  await component.locator("p.bn-inline-content").dblclick();
  await page.locator('button[data-test="subscript"]').waitFor();
  await expect(page.locator('button[data-test="superscript"]')).toHaveCount(0);
});

test("The formatting toolbar doesn't offer the toggle blocks that the syntax can't save", async ({
  mount,
  page,
}) => {
  const syntax = structuredClone(FULL_SYNTAX);
  syntax.features.blocks.headings.toggleableHeadings = false;
  syntax.features.blocks.lists.toggleableLists = false;
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["Yeah"])}
      options={{ syntax }}
    />,
  );

  // Trigger the formatting toolbar, and open its block type list.
  await component.locator("p.bn-inline-content").dblclick();
  await page
    .locator(".bn-formatting-toolbar")
    .getByRole("button", { name: "Paragraph" })
    .click();
  await page
    .getByRole("menuitem", { name: "Heading 1", exact: true })
    .waitFor();
  await expect(page.getByRole("menuitem", { name: "Toggle" })).toHaveCount(0);
});

test("The formatting toolbar names the current toggle block, even if the syntax can't save it", async ({
  mount,
  page,
}) => {
  const syntax = structuredClone(FULL_SYNTAX);
  syntax.features.blocks.headings.toggleableHeadings = false;
  syntax.features.blocks.lists.toggleableLists = false;
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["Yeah"])}
      options={{ syntax }}
    />,
  );
  const toolbar = page.locator(".bn-formatting-toolbar");

  // Turn the paragraph into a toggle list while the formatting toolbar is open.
  await component.locator("p.bn-inline-content").dblclick();
  await toolbar.getByRole("button", { name: "Paragraph" }).waitFor();
  await pressKeySettled(page, "ControlOrMeta+Shift+6");

  await toolbar.getByRole("button", { name: "Toggle List" }).click();
  await expect(page.getByRole("menuitem", { name: "Toggle" })).toHaveText([
    "Toggle List",
  ]);
});

test("Macros can be inserted with the macro editor", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["Yeah"])}
      options={{ syntax: FULL_SYNTAX, features: { macros: { list: macros } } }}
      macroEditor={{
        result: {
          kind: "block",
          id: "info",
          params: { title: "Note" },
          body: { type: "none" },
        },
      }}
    />,
  );

  // Trigger the formatting toolbar.
  await component.locator("p.bn-inline-content").dblclick();
  await page.locator('button[data-test="insertMacro"]').click();

  // The macro editor gets the editor instance, and its prefill data.
  const calls = JSON.parse(
    await page.locator('output[data-test="macroEditorCalls"]').innerText(),
  );
  expect(calls).toEqual([
    {
      action: "insert",
      syntax: FULL_SYNTAX.id,
      prefill: {
        kind: "block",
        id: null,
        params: null,
        body: {
          type: "inlineContents",
          content: [{ type: "text", text: "Yeah", styles: {} }],
        },
      },
    },
  ]);
  // The macro call returned by the macro editor replaces the selected block.
  await expect(
    component.locator('.xwiki-macro-block[data-macro-name="info"]'),
  ).toHaveText("macro:info");
});

test("Macros are edited with the macro editor", async ({ mount, page }) => {
  const call = { name: "info", parameters: { title: "Note" } };
  const component = await mount(
    <BlockNoteForTest
      content={[
        {
          id: "macro",
          type: "xwikiMacroBlock",
          props: { call: JSON.stringify(call) },
          children: [],
        } as unknown as BlockType,
      ]}
      options={{ syntax: FULL_SYNTAX }}
      macroEditor={{
        result: {
          kind: "block",
          id: "warning",
          params: {},
          body: { type: "none" },
        },
      }}
    />,
  );

  await component
    .locator('.xwiki-macro-block[data-macro-name="info"]')
    .dblclick();

  const calls = JSON.parse(
    await page.locator('output[data-test="macroEditorCalls"]').innerText(),
  );
  expect(calls).toEqual([
    {
      action: "edit",
      syntax: FULL_SYNTAX.id,
      invocation: {
        kind: "block",
        id: "info",
        params: { title: "Note" },
        body: { type: "none" },
      },
    },
  ]);
  // The edited macro call is replaced by the one returned by the macro editor.
  await expect(
    component.locator('.xwiki-macro-block[data-macro-name="warning"]'),
  ).toHaveText("macro:warning");
});

test("A canceled macro edition leaves the macro unchanged", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[
        {
          id: "macro",
          type: "xwikiMacroBlock",
          props: { call: JSON.stringify({ name: "info", parameters: {} }) },
          children: [],
        } as unknown as BlockType,
      ]}
      options={{ syntax: FULL_SYNTAX }}
      macroEditor={{}}
    />,
  );

  const macro = component.locator('.xwiki-macro-block[data-macro-name="info"]');
  await macro.dblclick();

  await page.locator('output[data-test="macroEditorCalls"]').waitFor();
  await expect(macro).toHaveText("macro:info");
});

test("Macros can't be inserted without a macro editor, when disabled, or when the syntax can't save them", async ({
  mount,
  page,
}) => {
  const syntaxWithoutMacros = structuredClone(FULL_SYNTAX);
  syntaxWithoutMacros.features.blocks.macros = false;
  syntaxWithoutMacros.features.inlineContents.macros = false;
  for (const props of [
    { options: { syntax: FULL_SYNTAX } },
    {
      options: { syntax: FULL_SYNTAX, features: { macros: false as const } },
      macroEditor: {},
    },
    { options: { syntax: syntaxWithoutMacros }, macroEditor: {} },
  ]) {
    const component = await mount(
      <BlockNoteForTest content={buildParagraphs(["Yeah"])} {...props} />,
    );

    await component.locator("p.bn-inline-content").dblclick();
    // The formatting toolbar is shown, without the macro insertion action.
    await page.locator('button[data-test="subscript"]').waitFor();
    await expect(page.locator('button[data-test="insertMacro"]')).toHaveCount(
      0,
    );

    await component.unmount();
  }
});

test("Macro blocks show their output from the metadata store", async ({
  mount,
}) => {
  const call = JSON.stringify({ name: "info", parameters: {} });
  const component = await mount(
    <BlockNoteForTest
      content={[
        {
          id: "with-output",
          type: "xwikiMacroBlock",
          props: { call },
          children: [],
        } as unknown as BlockType,
        {
          id: "modified",
          type: "xwikiMacroBlock",
          props: { call: JSON.stringify({ name: "warning", parameters: {} }) },
          children: [],
        } as unknown as BlockType,
      ]}
      options={{
        syntax: FULL_SYNTAX,
        features: {
          macros: {
            outputs: {
              "with-output": {
                call,
                output: [{ type: "paragraph", content: "Some information" }],
              },
              // The output of a macro call that was modified since it was rendered.
              modified: {
                call: JSON.stringify({
                  name: "warning",
                  parameters: { a: "b" },
                }),
                output: [{ type: "paragraph", content: "Some warning" }],
              },
            },
          },
        },
      }}
    />,
  );

  await expect(
    component.locator('.xwiki-macro-block[data-macro-name="info"]'),
  ).toHaveText("Some information");
  await expect(
    component.locator('.xwiki-macro-block[data-macro-name="warning"]'),
  ).toHaveText("macro:warning");
});

test("Code blocks with supported and unsupported languages", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  // Unsupported languages used to make the editor fail with an uncaught error, or log a syntax highlighting error.
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("console", (message) => {
    if (message.type() === "error") {
      errors.push(message.text());
    }
  });

  // The code block with the unsupported language comes first because it used to prevent the next code blocks from
  // being highlighted.
  const languages = ["velocity", "java", "js"];
  const component = await mount(
    <BlockNoteForTest
      content={languages.map((language) =>
        buildCodeBlock(language, "if (true) { return 'foo'; }"),
      )}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  const codeBlocks = component.locator(
    '.bn-block-content[data-content-type="codeBlock"]',
  );
  await expect(codeBlocks).toHaveCount(languages.length);
  for (const [index, language] of languages.entries()) {
    const codeBlock = codeBlocks.nth(index);
    await expect(codeBlock).toHaveAttribute("data-language", language);
    await expect(codeBlock.locator("code")).toHaveText(
      "if (true) { return 'foo'; }",
    );
    await expect(codeBlock.locator("select")).toHaveValue(language);
  }

  // Supported languages (including aliases) are highlighted, unsupported ones are displayed as plain text.
  const highlightedTokens = 'code span[style*="--shiki-light"]';
  await expect(
    codeBlocks.nth(1).locator(highlightedTokens).first(),
  ).toBeAttached();
  await expect(
    codeBlocks.nth(2).locator(highlightedTokens).first(),
  ).toBeAttached();
  await expect(codeBlocks.nth(0).locator(highlightedTokens)).toHaveCount(0);

  expect(errors).toEqual([]);
});

test("Code block languages use ids known by the code macro", async ({
  mount,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[
        buildCodeBlock("bash", "echo 'foo'"),
        buildCodeBlock("md", "**foo**"),
        buildCodeBlock("text", "foo"),
      ]}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  const codeBlocks = component.locator(
    '.bn-block-content[data-content-type="codeBlock"]',
  );
  await expect(codeBlocks).toHaveCount(3);

  // The code macro languages are selectable, and highlighted.
  const highlightedTokens = 'code span[style*="--shiki-light"]';
  for (const [index, [language, name]] of [
    ["bash", "Shell"],
    ["md", "Markdown"],
  ].entries()) {
    const select = codeBlocks.nth(index).locator("select");
    await expect(select).toHaveValue(language);
    await expect(select.locator("option:checked")).toHaveText(name);
    await expect(
      codeBlocks.nth(index).locator(highlightedTokens).first(),
    ).toBeAttached();
  }

  // Selecting a language sets the id known by the code macro.
  const codeBlock = codeBlocks.nth(2);
  await codeBlock.locator("select").selectOption({ label: "Shell" });
  await expect(codeBlock).toHaveAttribute("data-language", "bash");
  await codeBlock.locator("select").selectOption({ label: "Markdown" });
  await expect(codeBlock).toHaveAttribute("data-language", "md");
});

test("Code blocks created by typing ``` use the typed language or Plain Text", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["", ""])}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  // Each paragraph becomes a code block, so the next one to type in is always the first remaining paragraph.
  const paragraph = component.locator("p.bn-inline-content").first();
  for (const text of ["``` ", "```py "]) {
    await paragraph.click();
    for (const key of text) {
      await pressKeySettled(page, key === " " ? "Space" : key);
    }
  }

  const codeBlocks = component.locator(
    '.bn-block-content[data-content-type="codeBlock"]',
  );
  await expect(codeBlocks).toHaveCount(2);
  // Plain Text is the default language, which is not exposed as a data attribute.
  await expect(codeBlocks.nth(0)).not.toHaveAttribute("data-language");
  await expect(codeBlocks.nth(0).locator("select")).toHaveValue("text");
  await expect(codeBlocks.nth(1)).toHaveAttribute("data-language", "python");
  await expect(codeBlocks.nth(1).locator("select")).toHaveValue("python");
});

test("Ctrl+Alt+C turns the current block into a code block", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={buildParagraphs(["foo"])}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  await component.locator("p.bn-inline-content").click();
  await pressKeySettled(page, "ControlOrMeta+Alt+c");

  const codeBlock = component.locator(
    '.bn-block-content[data-content-type="codeBlock"]',
  );
  await expect(codeBlock).toHaveCount(1);
  await expect(codeBlock.locator("code")).toHaveText("foo");
  await expect(codeBlock.locator("select")).toHaveValue("text");
  await expect(component.locator("p.bn-inline-content")).toHaveCount(0);
});

test("The code blocks have the CSS classes set in the options of the code blocks feature", async ({
  mount,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[buildCodeBlock("java", "int count = 0;")]}
      options={{
        syntax: FULL_SYNTAX,
        features: { codeBlocks: { className: "box code" } },
      }}
    />,
  );

  await expect(
    component.locator(
      '.bn-block-content[data-content-type="codeBlock"] pre.box.code',
    ),
  ).toHaveCount(1);
});

test("The language selector keeps the focus when changing the language", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteForTest
      content={[buildCodeBlock("java", "int count = 0;")]}
      options={{ syntax: FULL_SYNTAX }}
    />,
  );

  const codeBlock = component.locator(
      '.bn-block-content[data-content-type="codeBlock"]',
    ),
    select = codeBlock.locator("select");
  // Changing the language renders the code block again, which replaces the language selector. The expected languages
  // are read from the selector so that the test doesn't depend on the list of languages BlockNote supports.
  await select.focus();
  await pressKeySettled(page, "s");
  await expect(codeBlock).not.toHaveAttribute("data-language", "java");
  await expect(select).toBeFocused();

  // The next keys are still handled by the language selector.
  const nextLanguage = await select
    .locator("option:checked + option")
    .getAttribute("value");
  await pressKeySettled(page, "ArrowDown");
  await expect(codeBlock).toHaveAttribute("data-language", nextLanguage!);
  await expect(select).toBeFocused();
});

function buildParagraphs(blocks: string[]): BlockType[] {
  return blocks.map((blockText) => ({
    id: Math.random().toString(),
    type: "paragraph",
    props: {
      backgroundColor: "default",
      textAlignment: "left",
      textColor: "default",
    },
    content: [
      {
        type: "text",
        text: blockText,
        styles: {},
      },
    ],
    children: [],
  }));
}

function buildCodeBlock(
  language: string,
  code: string,
): BlockOfType<"codeBlock"> {
  return {
    id: Math.random().toString(),
    type: "codeBlock",
    props: { language },
    content: [{ type: "text", text: code, styles: {} }],
    children: [],
  };
}

const FULL_SYNTAX: SyntaxConfig = {
  id: "default-syntax",
  features: {
    blocks: {
      headings: {
        levels1To3: true,
        levels4To6: true,
        toggleableHeadings: true,
      },
      images: {
        basicImages: true,
        altText: true,
        caption: true,
        customBorder: true,
        customDimensions: true,
        insideLinks: true,
      },
      lists: {
        bulletLists: true,
        blockInListItems: true,
        checkableLists: true,
        toggleableLists: true,
        contiguousNumberedLists: true,
        contiguousNumberedListsAnyStartIndex: true,
        mixableCheckableListItems: true,
        multipleBlocksInListItems: true,
        unorderedNumberedLists: true,
        listsNesting: true,
      },
      quotes: true,
      code: {
        basicCodeBlocks: true,
        language: true,
      },
      dividers: true,
      macros: true,
      nesting: true,
      styling: {
        justifyAlignment: true,
        lcrAlignment: true,
      },
      tables: {
        basicTables: true,
        blockInTableCells: true,
        colRows: true,
        colSpan: true,
        headerColumns: true,
        multipleBlocksInTableCells: true,
        multipleFooterRows: true,
        multipleHeaderRows: true,
        noHeaderRowTable: true,
        singleFooterRow: true,
        singleHeaderRow: true,
      },
    },
    inlineContents: {
      images: true,
      links: {
        basicLinks: true,
        customText: true,
        customTextStyling: true,
        descriptiveTooltip: true,
        metadata: true,
      },
      code: {
        basicInlineCode: true,
        language: true,
      },
      macros: true,
      mentions: true,
      rawHtml: true,
      textStyles: {
        bold: true,
        italic: true,
        strikethrough: true,
        underline: true,
        nesting: true,
        fontFamily: true,
        fontSize: true,
        subscript: true,
        superscript: true,
      },
    },
  },
};
const macros: MacroWithUnknownParamsType[] = [
  {
    renderAs: "block",
    infos: {
      id: "sample-macro",
      name: "Sample Macro",
      description: "A sample macro",
      params: {},
      bodyType: "none",
      defaultParameters: {},
      paramsDescription: {},
    },
    render: () => [],
  },
];
