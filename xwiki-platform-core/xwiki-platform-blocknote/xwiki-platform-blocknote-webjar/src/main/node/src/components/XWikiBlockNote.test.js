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
import XWikiBlockNote from "./XWikiBlockNote.vue";
import { flushPromises, mount } from "@vue/test-utils";
import { joinFormCollaboration } from "@xwiki/platform-collaboration-xwiki";
import { Container } from "inversify";
import { beforeEach, describe, expect, it, vi } from "vitest";

// The editor fails as soon as it's mounted, as it does when the content uses something it doesn't support.
vi.mock("@xwiki/platform-editors-blocknote-headless", async () => {
  const { defineComponent, h } = await import("vue");
  return {
    BlocknoteEditor: defineComponent({
      emits: ["error"],
      mounted() {
        this.$emit("error", new Error("Invalid content for node paragraph"));
      },
      render: () => h("div", { class: "editor" }),
    }),
  };
});

vi.mock("@xwiki/platform-editors-blocknote-react", () => ({
  blockNoteProcessorName: "BlockNoteProcessor",
  fileUploadListenerName: "FileUploadListener",
}));

vi.mock("@xwiki/platform-collaboration-api", () => ({
  collaborationManagerProviderName: "CollaborationManagerProvider",
}));

vi.mock("@xwiki/platform-collaboration-xwiki", () => ({
  joinFormCollaboration: vi.fn(),
}));

vi.mock("@xwiki/platform-document-xwiki", () => ({
  XWikiDocument: { currentDocument: vi.fn(() => ({})) },
}));

vi.mock("@xwiki/platform-model-xwiki", () => ({
  toCristalEntityReference: vi.fn(() => ({})),
}));

vi.mock("@xwiki/platform-xwiki-model-api", () => ({
  EntityType: { DOCUMENT: "DOCUMENT" },
  Model: {
    resolve: vi.fn(() => ({})),
    serialize: vi.fn(() => "Space.Page"),
  },
}));

const INITIAL_VALUE =
  '[{"type":"paragraph","content":["before ",{"type":"image"}," after"]}]';

describe("XWikiBlockNote", () => {
  let wrapper;
  let leave;

  beforeEach(async () => {
    globalThis.XWiki = { widgets: { Notification: vi.fn() } };

    leave = vi.fn();
    joinFormCollaboration.mockResolvedValue({
      collaboration: {},
      startAutoSave: vi.fn(),
      leave,
    });

    const container = new Container();
    container
      .bind("BlockNoteProcessor")
      .toConstantValue({
        load: (value) => ({ content: JSON.parse(value), macroOutputs: {} }),
        save: () => "[]",
      })
      .whenNamed("XWiki");
    container.bind("XWikiMeta").toConstantValue({ locale: "en" });
    container.bind("CristalApp").toConstantValue({ getWikiConfig: () => ({}) });
    container
      .bind("CollaborationManagerProvider")
      .toConstantValue({ get: () => ({}) });

    wrapper = mount(XWikiBlockNote, {
      props: {
        name: "content",
        initialValue: INITIAL_VALUE,
        collaborationURL: "ws://localhost/collaboration",
        documentReference: "Space.Page",
        locale: "en",
      },
      global: {
        provide: {
          container,
          logic: {
            translate: async (key) =>
              key === "blocknote.load.failed"
                ? "Can't edit this content."
                : key,
          },
        },
      },
    });
    await flushPromises();
  });

  it("doesn't submit the content when the editor fails", () => {
    // The save then leaves the edited content as it is, instead of writing over it what the failed editor shows.
    expect(wrapper.find('input[name="content"]').element.disabled).toBe(true);
    expect(
      wrapper.find('input[name="RequiresConversion"]').element.disabled,
    ).toBe(true);
    expect(wrapper.vm.updateValue()).toBe(INITIAL_VALUE);
  });

  it("leaves the realtime collaboration session when the editor fails", () => {
    // Leaving the session stops the auto-save, which would otherwise save the content of the failed editor.
    expect(leave).toHaveBeenCalled();
  });

  it("tells the user why the content can't be edited, in place of the editor", () => {
    expect(wrapper.find('[role="alert"]').text()).toBe(
      "Can't edit this content.",
    );
    expect(wrapper.find(".editor").exists()).toBe(false);
  });
});
