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

import { ComponentInit } from "../componentsInit";
import {
  DocumentReference,
  SpaceReference,
  WikiReference,
} from "@xwiki/platform-model-api";
import { userSuggesterName } from "@xwiki/platform-user-suggest-api";
import { Container } from "inversify";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { UserSuggester } from "@xwiki/platform-user-suggest-api";

const SUGGESTIONS_URL = "http://localhost/xwiki/wiki/subwiki/get/Main/WebHome";

/**
 * @param wiki - the wiki the page belongs to
 * @returns the reference of the home page of the given wiki
 */
function homePage(wiki: string): DocumentReference {
  return new DocumentReference(
    "WebHome",
    new SpaceReference(new WikiReference(wiki), "Main"),
  );
}

const currentDocument = homePage("subwiki");

const serialize = vi.fn(() => SUGGESTIONS_URL);

/**
 * @param authorizationHeader - the credentials of the current user, none when they are a guest
 * @param serializer - whether the backend can serialize a reference to a URL
 * @returns the user suggester resolved from a container holding just what it needs
 */
function userSuggester({
  authorizationHeader,
  serializer = true,
}: { authorizationHeader?: string; serializer?: boolean } = {}): UserSuggester {
  const container = new Container();
  container.bind("RemoteURLSerializerProvider").toConstantValue({
    get: () => (serializer ? { serialize } : undefined),
  });
  container.bind("DocumentService").toConstantValue({
    getCurrentDocumentReference: () => ({ value: currentDocument }),
  });
  container.bind("AuthenticationManagerProvider").toConstantValue({
    get: () => ({ getAuthorizationHeader: async () => authorizationHeader }),
  });
  new ComponentInit(container);
  return container.get<UserSuggester>(userSuggesterName, { name: "XWiki" });
}

function mockSuggestions(suggestions: unknown[]): void {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue({ ok: true, json: async () => suggestions }),
  );
}

/**
 * @returns the reference and the URL parts the suggestion URL was built from
 */
function suggestionRequest() {
  const [reference, options] = serialize.mock.calls[0] as unknown as [
    DocumentReference,
    { action?: string; queryString?: URLSearchParams },
  ];
  return {
    reference,
    action: options?.action,
    parameters: Object.fromEntries(options?.queryString ?? []),
  };
}

describe("XWikiUserSuggester", () => {
  beforeEach(() => {
    vi.unstubAllGlobals();
    vi.clearAllMocks();
  });

  it("maps the suggestions of the user suggestion template", async () => {
    mockSuggestions([
      {
        value: "XWiki.Admin",
        label: "Administrator",
        hint: "admin@example.com",
        icon: { url: "/avatar.png" },
        url: "/bin/view/XWiki/Admin",
      },
    ]);

    expect(await userSuggester().suggestUsers("admin")).toEqual([
      {
        reference: "XWiki.Admin",
        name: "Administrator",
        qualifier: "admin@example.com",
        avatar: { url: "/avatar.png" },
      },
    ]);
  });

  it("takes the icon of a user who has no avatar from its CSS class", async () => {
    mockSuggestions([
      {
        value: "XWiki.Admin",
        label: "Administrator",
        icon: { iconSetType: "FONT", cssClass: "fa fa-user" },
      },
    ]);

    expect((await userSuggester().suggestUsers("admin"))[0].avatar).toEqual({
      cssClass: "fa fa-user",
    });
  });

  it("drops the qualifier and the avatar of a user that has neither", async () => {
    mockSuggestions([{ value: "XWiki.Admin", label: "Administrator" }]);

    const [user] = await userSuggester().suggestUsers("admin");
    expect(user.qualifier).toBe(undefined);
    expect(user.avatar).toBe(undefined);
  });

  describe("the suggestion URL", () => {
    it("asks the wiki to apply its own user scope", async () => {
      mockSuggestions([]);

      await userSuggester().suggestUsers("admin");

      const { action, parameters } = suggestionRequest();
      expect(action).toBe("get");
      expect(parameters).toEqual({
        xpage: "uorgsuggest",
        media: "json",
        uorg: "user",
        wiki: "auto",
        input: "admin",
        limit: "6",
      });
      expect(vi.mocked(fetch).mock.calls[0][0]).toBe(SUGGESTIONS_URL);
    });

    it("looks the users up for the document the caller works on", async () => {
      mockSuggestions([]);
      // The wiki of that document is the wiki whose users are suggested, which is why the request targets it.
      const edited = homePage("another");

      await userSuggester().suggestUsers("admin", {
        contextDocumentReference: edited,
      });

      expect(suggestionRequest().reference).toBe(edited);
    });

    it("falls back on the current document", async () => {
      mockSuggestions([]);

      await userSuggester().suggestUsers("admin");

      expect(suggestionRequest().reference).toBe(currentDocument);
    });

    it("asks for as many users as the caller wants", async () => {
      mockSuggestions([]);

      await userSuggester().suggestUsers("admin", { limit: 20 });

      expect(suggestionRequest().parameters.limit).toBe("20");
    });
  });

  it("sends the credentials of the current user", async () => {
    mockSuggestions([]);

    await userSuggester({ authorizationHeader: "Bearer token" }).suggestUsers(
      "admin",
    );

    expect(vi.mocked(fetch).mock.calls[0][1]).toEqual({
      headers: { Authorization: "Bearer token" },
    });
  });

  it("sends no credentials for a guest", async () => {
    mockSuggestions([]);

    await userSuggester().suggestUsers("admin");

    expect(vi.mocked(fetch).mock.calls[0][1]).toEqual({ headers: {} });
  });

  it("fails when the backend can't serialize a reference to a URL", async () => {
    mockSuggestions([]);

    await expect(
      userSuggester({ serializer: false }).suggestUsers("admin"),
    ).rejects.toThrow("Failed to resolve the user suggestion URL.");
  });

  it("fails when the request is rejected", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({ ok: false, status: 401 }),
    );

    await expect(userSuggester().suggestUsers("admin")).rejects.toThrow(
      "Unexpected response status [401].",
    );
  });
});
