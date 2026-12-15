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
import { BlockNoteWithLinkMetadataHandler } from "./LinkEdition.story";
import { clickSettled, pressKeySettled } from "./utils";
import { expect, test } from "@playwright/experimental-ct-react";
import type { BlockType } from "../../blocknote";
import type { Locator, Page } from "@playwright/test";

// The url of the edited link carries a query parameter, like the XWiki integration does to keep the
// metadata of the link that the BlockNote schema can't hold.
const LINK_URL = "https://xwiki.org/?id=42";

test("beforeEdit transforms the link data used to pre-fill the link editor", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      beforeEditTitle="prefilled title"
    />,
  );

  await editLink(component.locator(".bn-editor"), page);

  // The link editor is opened with the link data returned by beforeEdit, not with the original one.
  await expect(page.locator('[data-test="linkEditorInput"]')).toHaveText(
    JSON.stringify({ url: LINK_URL, title: "prefilled title" }),
  );
});

test("beforeUpdate receives the submitted link data and the previous one, as stored in the content", async ({
  mount,
  page,
}) => {
  const submit = {
    title: "2nd",
    url: "https://example.org/",
    reference: {
      type: "url",
      typed: false,
      reference: "https://example.org/",
      parameters: {},
    },
  };

  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      beforeEditTitle="prefilled title"
      submit={submit}
    />,
  );

  await editLink(component.locator(".bn-editor"), page);

  // beforeUpdate gets the link data submitted by the link editor, together with the link data as it
  // is stored in the content: not the one transformed by beforeEdit, so that the integration can
  // recover from it the metadata it hides from the link editor.
  await expect(page.locator('[data-test="beforeUpdateInput"]')).toHaveText(
    JSON.stringify({
      linkData: submit,
      previous: { url: LINK_URL, title: "second" },
    }),
  );
});

test("beforeUpdate can rewrite the url written into the content", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      submit={{ title: "second", url: "https://example.org/" }}
      beforeUpdateUrl="https://rewritten.example/"
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editLink(editorEl, page);

  // The url written into the content is the one returned by beforeUpdate.
  await expect(
    editorEl.locator('a[href="https://rewritten.example/"]'),
  ).toHaveText("second");
});

test("A canceled link edition leaves the link unchanged", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      cancel
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editLink(editorEl, page);

  await expect(page.locator('[data-test="linkEditorInput"]')).toBeAttached();
  await expect(editorEl.locator(`a[href="${LINK_URL}"]`)).toHaveText("second");
  await expect(
    page.locator('[data-test="beforeUpdateInput"]'),
  ).not.toBeAttached();
});

test("The create link button opens the link editor prefilled with the selected text, as label and target", async ({
  mount,
  page,
}) => {
  const submit = { title: "Second", url: "https://example.org/" };
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      submit={submit}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await selectFirstWord(editorEl, page);
  await page.locator('button[data-test="createLink"]').click();

  // The link target is the page named after the selected text, so that the link editor can suggest the matching pages.
  await expect(page.locator('[data-test="linkEditorInput"]')).toHaveText(
    JSON.stringify({
      title: "First",
      reference: {
        type: "doc",
        typed: false,
        reference: "First",
        parameters: {},
      },
    }),
  );
  // The selected text is replaced with the label of the inserted link.
  await expect(editorEl.locator('a[href="https://example.org/"]')).toHaveText(
    "Second",
  );
  // The new link has no previous version.
  await expect(page.locator('[data-test="beforeUpdateInput"]')).toHaveText(
    JSON.stringify({ linkData: submit }),
  );
});

test("Ctrl+K opens the link editor, as the create link button does", async ({
  mount,
  page,
}) => {
  const submit = { title: "Second", url: "https://example.org/" };
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      submit={submit}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await selectFirstWord(editorEl, page);
  // The shortcut is bound while the formatting toolbar shows the create link button.
  await expect(page.locator('button[data-test="createLink"]')).toBeVisible();
  await pressKeySettled(page, "ControlOrMeta+k");

  await expect(page.locator('[data-test="linkEditorInput"]')).toHaveText(
    JSON.stringify({
      title: "First",
      reference: {
        type: "doc",
        typed: false,
        reference: "First",
        parameters: {},
      },
    }),
  );
  await expect(editorEl.locator('a[href="https://example.org/"]')).toHaveText(
    "Second",
  );
});

test("The links can't be created or edited when there's no link editor", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink()}
      noLinkEditor
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await moveCaretIntoLink(editorEl, page);
  // The link toolbar is shown, without the edit action.
  await expect(page.locator('button[data-test="openLink"]')).toBeEnabled();
  await expect(page.locator('button[data-test="editLink"]')).not.toBeAttached();

  // The formatting toolbar is shown for the selected text, without the create link action.
  await pressKeySettled(page, "Home");
  await pressKeySettled(page, "Shift+End");
  await expect(page.locator('button[data-test="subscript"]')).toBeVisible();
  await expect(
    page.locator('button[data-test="createLink"]'),
  ).not.toBeAttached();
});

test("The open action of the link toolbar is disabled for a link target that can't be opened", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <BlockNoteWithLinkMetadataHandler
      content={buildParagraphWithLink("javascript:alert(1)")}
    />,
  );

  await moveCaretIntoLink(component.locator(".bn-editor"), page);

  await expect(page.locator('button[data-test="editLink"]')).toBeVisible();
  await expect(page.locator('button[data-test="openLink"]')).toBeDisabled();
});

/**
 * Moves the caret inside the link to trigger the link toolbar. The toolbar also opens
 * when the link is hovered, but not with a single synthetic mouse move: the editor only records the hovered link
 * when the pointer enters it, and the toolbar starts listening for pointer events on the link on the render that
 * follows, so it never sees that move.
 */
async function moveCaretIntoLink(editorEl: Locator, page: Page): Promise<void> {
  const linkEl = editorEl.locator("a", { hasText: "second" });
  await linkEl.waitFor({ state: "attached" });

  // Click on "First", away from the link, because clicking the link itself would make the browser follow it, then
  // move the caret inside the link ("second" spans offsets 6 to 12). Each key press is awaited until it is painted
  // (see pressKeySettled) so that sending them in quick succession doesn't outrun the editor's selection update.
  await editorEl
    .locator("p.bn-inline-content")
    .click({ position: { x: 5, y: 5 } });
  await pressKeySettled(page, "Home");
  for (let i = 0; i < 8; i++) {
    await pressKeySettled(page, "ArrowRight");
  }
}

/**
 * Selects "First", the text before the link.
 */
async function selectFirstWord(editorEl: Locator, page: Page): Promise<void> {
  await clickSettled(page, editorEl.locator("p.bn-inline-content"), {
    position: { x: 5, y: 5 },
  });
  await pressKeySettled(page, "Home");
  for (let i = 0; i < 5; i++) {
    await pressKeySettled(page, "Shift+ArrowRight");
  }
}

/**
 * Opens the link editor on the link, from the link toolbar.
 */
async function editLink(editorEl: Locator, page: Page): Promise<void> {
  await moveCaretIntoLink(editorEl, page);
  const editLinkButtonEl = page.locator('button[data-test="editLink"]');
  await editLinkButtonEl.waitFor({ state: "attached" });
  await editLinkButtonEl.click();
}

function buildParagraphWithLink(href = LINK_URL): BlockType[] {
  return [
    {
      id: Math.random().toString(),
      type: "paragraph",
      props: {
        backgroundColor: "default",
        textAlignment: "left",
        textColor: "default",
      },
      content: [
        { type: "text", text: "First ", styles: {} },
        {
          type: "link",
          href,
          content: [{ type: "text", text: "second", styles: {} }],
        },
        { type: "text", text: " third fourth", styles: {} },
      ],
      children: [],
    },
  ];
}
