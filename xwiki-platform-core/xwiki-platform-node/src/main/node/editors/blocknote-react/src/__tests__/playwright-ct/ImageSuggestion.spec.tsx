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
import { ImageSuggestionForTest } from "./ImageSuggestion.story";
import { FULL_SYNTAX } from "./syntax.mock";
import { expect, test } from "@playwright/experimental-ct-react";
import type { Locator, Page } from "@playwright/test";

/**
 * Opens the image suggestion menu with the image quick action, i.e. the "Image" item of the slash menu.
 */
async function openImageQuickAction(page: Page, editorEl: Locator) {
  await editorEl.click();
  await page.keyboard.type("/image");
  await expect(
    page.locator('.bn-suggestion-menu-item[aria-selected="true"]'),
  ).toContainText("Image");
  await page.keyboard.press("Enter");

  // The slash menu is replaced by the image suggestion menu (the slash menu stays attached for a
  // moment while it closes).
  await page
    .locator(".bn-suggestion-menu-item", {
      hasText: "blocknote.imageSuggestion.browse",
    })
    .waitFor();
  await expect(page.locator(".bn-suggestion-menu")).toHaveCount(1);
}

/**
 * Expects the image edition hooks to have been told about the selection of the (single) image of the editor.
 *
 * @param reference - the expected resource reference of the selected image, undefined when it's known only by its URL
 */
async function expectSelectedImage(
  page: Page,
  editorEl: Locator,
  reference?: Record<string, unknown>,
) {
  const imageBlock = editorEl.locator(
    ".bn-block-outer:has(img.bn-visual-media)",
  );
  const blockId = await imageBlock.getAttribute("data-id");
  const url = await imageBlock
    .locator("img.bn-visual-media")
    .getAttribute("src");
  await expect(page.getByTestId("selectedImages")).toHaveText(
    JSON.stringify([{ blockId, url, reference }]),
  );
}

/**
 * @param reference - the serialized attachment reference
 * @param typed - whether the serialized reference is prefixed with its type
 * @returns the resource reference expected for the given serialized attachment reference
 */
function attachmentResourceReference(reference: string, typed = false) {
  return { type: "attach", typed, reference, parameters: {} };
}

// The images are designated by URLs on a domain reserved for examples, so that the tests never depend on a remote
// server: they are served locally, with a size, since some tests click on them.
test.beforeEach(async ({ page }) => {
  await page.route("https://example.com/images/**", (route) =>
    route.fulfill({
      contentType: "image/svg+xml",
      body: '<svg xmlns="http://www.w3.org/2000/svg" width="150" height="150"/>',
    }),
  );
});

test("The image quick action shows the browse and upload actions, then the matching images", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[
        {
          label: "Cat picture",
          url: "https://example.com/images/150",
          hint: "Animals / Cats",
        },
        {
          label: "Dog picture",
          url: "https://example.com/images/300",
          hint: "Animals / Cat",
        },
        {
          label: "Bird picture",
          url: "https://example.com/images/450",
        },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  // The menu is shown (with a loader) before its items are loaded.
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  const items = menuEl.locator(".bn-suggestion-menu-item");
  await expect(items).toHaveCount(5);

  // The first item is the "browse" action, initially selected so it stays keyboard-navigable.
  await expect(items.nth(0)).toHaveAttribute("aria-selected", "true");
  await expect(items.nth(0)).toContainText("blocknote.imageSuggestion.browse");

  // The second item is the upload action.
  await expect(items.nth(1)).toContainText("blocknote.imageSuggestion.upload");

  // A group label separates the actions from the image suggestions.
  await expect(menuEl.locator(".bn-suggestion-menu-label")).toHaveText(
    "blocknote.imageSuggestion.imagesGroup",
  );

  // The following items are the matching image suggestions, in order, each with a preview that
  // has an empty alternative text, the image's title being right next to it, and the location of
  // the page holding the image under it.
  await expect(items.nth(2).locator("img")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
  await expect(items.nth(2).locator("img")).toHaveAttribute("alt", "");
  await expect(items.nth(2)).toContainText("Cat picture");
  await expect(
    items.nth(2).locator(".bn-mt-suggestion-menu-item-subtitle"),
  ).toHaveText("Animals / Cats");

  await expect(items.nth(3).locator("img")).toHaveAttribute(
    "src",
    "https://example.com/images/300",
  );
  await expect(items.nth(3)).toContainText("Dog picture");
  await expect(
    items.nth(3).locator(".bn-mt-suggestion-menu-item-subtitle"),
  ).toHaveText("Animals / Cat");

  // An image without a location (empty hint) is shown without subtitle.
  await expect(items.nth(4)).toContainText("Bird picture");
  await expect(
    items.nth(4).locator(".bn-mt-suggestion-menu-item-subtitle"),
  ).toBeEmpty();
});

test("Only the first 5 image suggestions are shown, in addition to the browse and upload actions", async ({
  mount,
  page,
}) => {
  const images = Array.from({ length: 8 }, (_, i) => ({
    label: `Image ${i}`,
    url: `https://example.com/images/${100 + i}`,
  }));

  const component = await mount(<ImageSuggestionForTest images={images} />);

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // 1 browse action + 1 upload action + 5 suggestions max, even though 8 were available.
  await expect(menuEl.locator(".bn-suggestion-menu-item")).toHaveCount(7);
});

test("Clicking an image suggestion inserts an image block with its URL and reference", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[
        {
          label: "Cat picture",
          url: "https://example.com/images/150",
          reference: "wiki:Animals.Cats@cat.png",
        },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  await menuEl.locator(".bn-suggestion-menu-item").nth(2).click();

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
  // The reference of the suggested image is passed on, so that the image can be saved with it rather
  // than with its URL.
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("wiki:Animals.Cats@cat.png"),
  );

  // The menu is closed and no text is left behind (neither the slash menu's query nor the image
  // suggestion menu's trigger).
  await expect(menuEl).not.toBeAttached();
  await expect(editorEl).not.toContainText("image");
});

test("Keyboard navigation can select an image suggestion", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[
        { label: "Cat picture", url: "https://example.com/images/150" },
        { label: "Dog picture", url: "https://example.com/images/300" },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // Moves the selection from the browse action (index 0), past the upload action (index 1), to
  // the first image suggestion (index 2).
  await editorEl.press("ArrowDown");
  await editorEl.press("ArrowDown");
  await expect(
    menuEl.locator(".bn-suggestion-menu-item").nth(2),
  ).toHaveAttribute("aria-selected", "true");

  await editorEl.press("Enter");

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
});

test("Only shows the browse and upload actions when the backend doesn't support search", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest linkSuggestServiceUnavailable={true} />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // No message pretending to be a menu item (it would be selectable and clickable): the image
  // selector opened by the browse action is the one telling that search isn't supported.
  await expect(menuEl.locator(".bn-suggestion-menu-loader")).not.toBeAttached();
  await expect(menuEl.locator(".bn-suggestion-menu-item")).toHaveCount(2);
  await expect(menuEl.locator(".bn-suggestion-menu-label")).toHaveCount(0);
});

test("Neither the image quick action nor the image selector offer to upload when uploading is disabled", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      linkSuggestServiceUnavailable={true}
      upload={false}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  // Only the browse action is offered.
  const items = page.locator(".bn-suggestion-menu-item");
  await expect(items).toHaveText(["blocknote.imageSuggestion.browse"]);

  // The image selector it opens has no upload button either.
  await items.first().click();
  await expect(page.locator('[data-test="searchBoxInput"]')).toBeVisible();
  await expect(
    page.getByText("blocknote.imageSelector.uploadButton"),
  ).not.toBeAttached();
});

test("Still shows the browse and upload actions when searching for images fails", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest linkSuggestServiceFailing={true} />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // The menu doesn't keep loading forever: it shows the actions, without any image suggestion.
  await expect(menuEl.locator(".bn-suggestion-menu-loader")).not.toBeAttached();
  await expect(menuEl.locator(".bn-suggestion-menu-item")).toHaveCount(2);
});

test("Clicking the upload action opens a file picker offering only images", async ({
  mount,
  page,
}) => {
  const component = await mount(<ImageSuggestionForTest />);

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await menuEl.locator(".bn-suggestion-menu-item").nth(1).click();
  const fileChooser = await fileChooserPromise;

  expect(await fileChooser.element().getAttribute("accept")).toBe("image/*");
});

test("Uploading an image from the upload action inserts it with its reference", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      uploadedImageURL="https://example.com/images/600"
      uploadedImageName="uploaded.png"
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await menuEl.locator(".bn-suggestion-menu-item").nth(1).click();
  const fileChooser = await fileChooserPromise;
  await fileChooser.setFiles({
    name: "picture.png",
    mimeType: "image/png",
    buffer: Buffer.from("some content"),
  });

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/600",
  );
  // The reference of the uploaded attachment is passed on.
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("Some.Page@uploaded.png", true),
  );
});

test("Uploading an image attaches it to the edited document, when specified", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      uploadedImageURL="https://example.com/images/600"
      uploadedImageName="uploaded.png"
      documentReference="Other.Page"
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await menuEl.locator(".bn-suggestion-menu-item").nth(1).click();
  const fileChooser = await fileChooserPromise;
  await fileChooser.setFiles({
    name: "picture.png",
    mimeType: "image/png",
    buffer: Buffer.from("some content"),
  });

  // The image is attached to the edited document rather than to the current one ("Some.Page").
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("Other.Page@uploaded.png", true),
  );
});

test("A failed upload from the upload action is logged and leaves the editor unchanged", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const pageErrors: Error[] = [];
  page.on("pageerror", (error) => pageErrors.push(error));

  // No uploaded image URL: the upload fails.
  const component = await mount(<ImageSuggestionForTest />);

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await menuEl.locator(".bn-suggestion-menu-item").nth(1).click();
  const fileChooser = await fileChooserPromise;

  const errorLogPromise = page.waitForEvent("console", (message) =>
    message.text().includes("Failed to upload the selected image."),
  );
  await fileChooser.setFiles({
    name: "picture.png",
    mimeType: "image/png",
    buffer: Buffer.from("some content"),
  });
  expect((await errorLogPromise).type()).toBe("error");

  await expect(editorEl.locator("img")).toHaveCount(0);
  expect(pageErrors).toEqual([]);
});

test("Clicking the browse action opens the full image selector where the suggestion menu was", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  // The suggestion menu is gone, replaced by the full selector's own upload button and search box.
  await expect(menuEl).not.toBeAttached();
  await expect(
    page.getByText("blocknote.imageSelector.uploadButton"),
  ).toBeVisible();
  await expect(page.locator('[data-test="searchBoxInput"]')).toBeVisible();
});

test("The browse action uses the image editor, when bound, to insert an image", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const reference = attachmentResourceReference("cat.png");
  const component = await mount(
    <ImageSuggestionForTest
      imageEditor={{
        result: {
          url: "https://example.com/images/700",
          previewWidth: 120,
          reference,
        },
      }}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);
  await page.locator(".bn-suggestion-menu-item").nth(0).click();

  // The image returned by the image editor is inserted, with all its properties, instead of opening the image selector.
  const image = editorEl.locator("img.bn-visual-media");
  await expect(image).toHaveAttribute("src", "https://example.com/images/700");
  await expect(image).toHaveCSS("width", "120px");
  await expect(page.locator('[data-test="searchBoxInput"]')).not.toBeAttached();
  await expect(page.getByTestId("imageEditorCalls")).toHaveText(
    JSON.stringify([{ action: "insert" }]),
  );
  await expectSelectedImage(page, editorEl, reference);
});

test("Canceling the image editor inserts nothing", async ({ mount, page }) => {
  const component = await mount(<ImageSuggestionForTest imageEditor={{}} />);

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);
  await page.locator(".bn-suggestion-menu-item").nth(0).click();

  await expect(page.getByTestId("imageEditorCalls")).toHaveText(
    JSON.stringify([{ action: "insert" }]),
  );
  await expect(page.locator(".bn-suggestion-menu")).not.toBeAttached();
  await expect(page.locator('[data-test="searchBoxInput"]')).not.toBeAttached();
  await expect(editorEl.locator("img")).toHaveCount(0);
  await expect(page.getByTestId("selectedImages")).toHaveText("[]");
});

test("The edit action of the image toolbar uses the image editor, when bound, to edit an image", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const oldReference = attachmentResourceReference("old.png");
  const newReference = attachmentResourceReference("new.png");
  const component = await mount(
    <ImageSuggestionForTest
      content={[
        {
          id: "some-image",
          type: "image",
          props: { url: "https://example.com/images/150" },
          content: undefined,
          children: [],
        },
      ]}
      imageReferences={{ "some-image": oldReference }}
      imageEditor={{
        result: {
          url: "https://example.com/images/600",
          previewWidth: 80,
          reference: newReference,
        },
      }}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.locator("img.bn-visual-media").click();
  await page.getByLabel("blocknote.imageToolbar.buttons.edit").click();

  // The image editor gets the edited image with its reference, as provided by the image metadata handler, and the image
  // is updated with what it returns, instead of opening the image selector.
  const image = editorEl.locator("img.bn-visual-media");
  await expect(image).toHaveAttribute("src", "https://example.com/images/600");
  await expect(image).toHaveCSS("width", "80px");
  await expect(page.locator('[data-test="searchBoxInput"]')).not.toBeAttached();
  const calls = JSON.parse(
    (await page.getByTestId("imageEditorCalls").textContent())!,
  );
  expect(calls).toHaveLength(1);
  expect(calls[0].action).toBe("edit");
  expect(calls[0].image).toMatchObject({
    url: "https://example.com/images/150",
    reference: oldReference,
  });
  await expectSelectedImage(page, editorEl, newReference);
});

test("The open action of the image toolbar is disabled for an image that can't be opened", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      content={[
        {
          id: "safe-image",
          type: "image",
          props: { url: "https://example.com/images/150" },
          content: undefined,
          children: [],
        },
        {
          id: "unsafe-image",
          type: "image",
          props: { url: "javascript:alert(1)" },
          content: undefined,
          children: [],
        },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  const openButton = page.getByLabel("blocknote.imageToolbar.buttons.open");
  await editorEl.locator("img.bn-visual-media").last().click();
  await expect(openButton).toBeDisabled();
  await editorEl.locator("img.bn-visual-media").first().click();
  await expect(openButton).toBeEnabled();
});

test("Canceling the image editor leaves the edited image unchanged", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      content={[
        {
          id: "some-image",
          type: "image",
          props: { url: "https://example.com/images/150" },
          content: undefined,
          children: [],
        },
      ]}
      imageEditor={{}}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.locator("img.bn-visual-media").click();
  await page.getByLabel("blocknote.imageToolbar.buttons.edit").click();

  await expect(page.getByTestId("imageEditorCalls")).toContainText('"edit"');
  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
  await expect(page.getByTestId("selectedImages")).toHaveText("[]");
});

test("The upload button of the opened image selector opens a file picker offering only images", async ({
  mount,
  page,
}) => {
  const component = await mount(<ImageSuggestionForTest />);

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();
  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await page.getByText("blocknote.imageSelector.uploadButton").click();
  const fileChooser = await fileChooserPromise;

  expect(await fileChooser.element().getAttribute("accept")).toBe("image/*");
});

test("Uploading an image from the opened image selector inserts it and closes the selector", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      uploadedImageURL="https://example.com/images/600"
      uploadedImageName="uploaded.png"
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();
  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await page.getByText("blocknote.imageSelector.uploadButton").click();
  const fileChooser = await fileChooserPromise;
  await fileChooser.setFiles({
    name: "picture.png",
    mimeType: "image/png",
    buffer: Buffer.from("some content"),
  });

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/600",
  );
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("Some.Page@uploaded.png", true),
  );
  await expect(page.locator('[data-test="searchBoxInput"]')).not.toBeAttached();
});

test("Uploading an image from the edit panel of an image replaces that image", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      uploadedImageURL="https://example.com/images/600"
      content={[
        {
          id: "some-image",
          type: "image",
          props: {
            url: "https://example.com/images/150",
          },
          content: undefined,
          children: [],
        },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.locator("img.bn-visual-media").click();
  await page.getByLabel("blocknote.imageToolbar.buttons.edit").click();

  const fileChooserPromise = page.waitForEvent("filechooser");
  await page.getByText("blocknote.imageSelector.uploadButton").click();
  const fileChooser = await fileChooserPromise;
  await fileChooser.setFiles({
    name: "picture.png",
    mimeType: "image/png",
    buffer: Buffer.from("some content"),
  });

  // The image is replaced, rather than a new one being inserted.
  await expect(editorEl.locator("img.bn-visual-media")).toHaveCount(1);
  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/600",
  );
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("Some.Page@picture.png", true),
  );
});

test("Entering an image URL in the edit panel of an image replaces that image, known only by its URL", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      content={[
        {
          id: "some-image",
          type: "image",
          props: {
            url: "https://example.com/images/150",
          },
          content: undefined,
          children: [],
        },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.locator("img.bn-visual-media").click();
  await page.getByLabel("blocknote.imageToolbar.buttons.edit").click();

  const searchInput = page.locator('[data-test="searchBoxInput"]');
  await searchInput.fill("https://example.com/images/600");
  await searchInput.press("Enter");

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/600",
  );
  // Without a reference, the integration knows the image must be saved with its URL, rather than
  // with the reference of the replaced image.
  await expectSelectedImage(page, editorEl);
});

test("Selecting the browse action with the keyboard also opens the full image selector", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // The browse action is selected by default (index 0), so <Enter> selects it directly.
  await editorEl.press("Enter");

  await expect(menuEl).not.toBeAttached();
  await expect(page.locator('[data-test="searchBoxInput"]')).toBeVisible();
});

test("Selecting a search result in the opened image selector inserts the image block", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  const searchInput = page.locator('[data-test="searchBoxInput"]');
  await searchInput.click();
  await searchInput.fill("Cat");

  await page.getByText("Cat picture").click();

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
  await expectSelectedImage(
    page,
    editorEl,
    attachmentResourceReference("Some.Page@image-0.png"),
  );
});

test("The opened image selector shows the location of the found images", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[
        {
          label: "Cat picture",
          url: "https://example.com/images/150",
          hint: "Animals / Cats",
        },
        { label: "Bird picture", url: "https://example.com/images/450" },
      ]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);
  await page.locator(".bn-suggestion-menu-item").nth(0).click();

  const searchInput = page.locator('[data-test="searchBoxInput"]');
  await searchInput.click();
  await searchInput.fill("picture");

  const options = page.getByRole("option");
  await expect(options).toHaveCount(2);
  await expect(options.nth(0)).toHaveText("Cat pictureAnimals / Cats");
  // An image without a location is shown with its name only.
  await expect(options.nth(1)).toHaveText("Bird picture");
});

test("Keyboard navigation can select a search result in the opened image selector", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  // Selects the browse action with the keyboard, same as the dedicated test above.
  await editorEl.press("Enter");

  const searchInput = page.locator('[data-test="searchBoxInput"]');
  await expect(searchInput).toBeVisible();

  // Navigates to, and selects, the only search result without ever using the mouse.
  await searchInput.press("ArrowDown");
  await searchInput.press("Enter");

  await expect(editorEl.locator("img.bn-visual-media")).toHaveAttribute(
    "src",
    "https://example.com/images/150",
  );
});

test("Pressing Escape closes the opened image selector without inserting anything", async ({
  mount,
  page,
  // eslint-disable-next-line max-statements
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await openImageQuickAction(page, editorEl);

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  const searchInput = page.locator('[data-test="searchBoxInput"]');
  await expect(searchInput).toBeVisible();

  await page.keyboard.press("Escape");

  await expect(searchInput).not.toBeAttached();
  await expect(editorEl.locator("img.bn-visual-media")).toHaveCount(0);
});

test("Opening the full image selector clears the typed trigger text from the editor", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.click();
  await page.keyboard.type("image:some query");

  const menuEl = page.locator(".bn-suggestion-menu");
  await menuEl.locator(".bn-suggestion-menu-item").first().waitFor();

  await menuEl.locator(".bn-suggestion-menu-item").nth(0).click();

  await expect(page.locator('[data-test="searchBoxInput"]')).toBeVisible();

  // The trigger and any typed query are removed from the document once the full selector opens,
  // instead of being left behind as stray text.
  await expect(editorEl).not.toContainText("image:");
  await expect(editorEl).not.toContainText("some query");
});

test("Typing the trigger shows the image suggestions only once followed by a query", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  const menuEl = page.locator(".bn-suggestion-menu");
  await editorEl.click();

  // Writing the trigger in a sentence doesn't get in the way: Enter breaks the line, instead of
  // selecting an action of a hidden menu.
  await page.keyboard.type("The image: a cat");
  await page.keyboard.press("Enter");
  await expect(editorEl.locator(".bn-block-content")).toHaveCount(2);
  await expect(menuEl).not.toBeAttached();

  await page.keyboard.type("image:cat");
  await expect(
    menuEl.locator(".bn-suggestion-menu-item", { hasText: "Cat picture" }),
  ).toBeVisible();
});

test("The image suggestions aren't available when the syntax doesn't support images", async ({
  mount,
  page,
}) => {
  const component = await mount(
    <ImageSuggestionForTest
      images={[{ label: "Cat picture", url: "https://example.com/images/150" }]}
      syntax={{
        ...FULL_SYNTAX,
        features: {
          ...FULL_SYNTAX.features,
          blocks: {
            ...FULL_SYNTAX.features.blocks,
            images: {
              ...FULL_SYNTAX.features.blocks.images,
              basicImages: false,
            },
          },
        },
      }}
    />,
  );

  const editorEl = component.locator(".bn-editor");
  await editorEl.click();
  await page.keyboard.type("image:cat");

  // The text stays plain text: the suggestion menu doesn't open.
  await expect(editorEl).toContainText("image:cat");
  await expect(page.locator(".bn-suggestion-menu")).not.toBeAttached();
});
