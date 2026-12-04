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

import { XWikiRemoteURLSerializer } from "../XWikiRemoteURLSerializer";
import {
  AttachmentReference,
  DocumentReference,
  SpaceReference,
  WikiReference,
} from "@xwiki/platform-model-api";
import {
  EntityType as XWikiEntityType,
  Model,
} from "@xwiki/platform-xwiki-model-api";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { EntityReference as XWikiEntityReference } from "@xwiki/platform-xwiki-model-api";

type LegacyGetURL = (
  action?: string,
  parameters?: URLSearchParams,
  fragment?: string,
) => string;

const documentURL = vi.fn<LegacyGetURL>(() => "/xwiki/bin/view/Space/Page");
const attachmentURL = vi.fn<
  (parameters?: URLSearchParams, fragment?: string) => string
>(() => "/xwiki/bin/download/Space/Page/file.png");
const documentConstructor = vi.fn<(reference: XWikiEntityReference) => object>(
  // Vitest only lets a mock written with the "function" keyword be called with "new".
  function () {
    return { getURL: documentURL };
  },
);
const attachmentConstructor = vi.fn<
  (reference: XWikiEntityReference) => object
>(function () {
  return { getURL: attachmentURL };
});

const serializer = new XWikiRemoteURLSerializer();

function page(wiki?: string): DocumentReference {
  return new DocumentReference(
    "Page",
    new SpaceReference(wiki ? new WikiReference(wiki) : undefined, "Space"),
  );
}

beforeEach(() => {
  vi.stubGlobal("XWiki", {
    Document: documentConstructor,
    Attachment: attachmentConstructor,
    currentDocument: {
      documentReference: Model.resolve(
        "subwiki:Current.WebHome",
        XWikiEntityType.DOCUMENT,
      ),
    },
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

describe("serialize", () => {
  it("returns no URL without a reference", () => {
    expect(serializer.serialize()).toBeUndefined();
    expect(documentConstructor).not.toHaveBeenCalled();
  });

  it("serializes a document reference, resolved against the current document", () => {
    expect(serializer.serialize(page())).toBe("/xwiki/bin/view/Space/Page");
    // The reference carries no wiki, so it is the wiki of the current document.
    expect(Model.serialize(documentConstructor.mock.calls[0][0])).toBe(
      "subwiki:Space.Page",
    );
    expect(documentURL).toHaveBeenCalledWith(undefined, undefined, undefined);
  });

  it("passes the action, the query string and the fragment to the document URL", () => {
    serializer.serialize(page("xwiki"), {
      action: "get",
      queryString: "xpage=uorgsuggest&input=jo",
      fragment: "comments",
    });

    const [action, parameters, fragment] = documentURL.mock.calls[0];
    expect(action).toBe("get");
    expect(`${parameters}`).toBe("xpage=uorgsuggest&input=jo");
    expect(fragment).toBe("comments");
  });

  it("takes the query string parameters as they are built", () => {
    const parameters = new URLSearchParams({ input: "a b" });

    serializer.serialize(page(), { queryString: parameters });

    expect(documentURL).toHaveBeenCalledWith(undefined, parameters, undefined);
  });

  it("serializes a space reference to the URL of its home page", () => {
    const space = new SpaceReference(new WikiReference("xwiki"), "Space");

    serializer.serialize(space, { action: "edit" });

    expect(Model.serialize(documentConstructor.mock.calls[0][0])).toBe(
      "xwiki:Space.WebHome",
    );
    expect(documentURL).toHaveBeenCalledWith("edit", undefined, undefined);
  });

  it("serializes a wiki reference to the URL of its home page", () => {
    serializer.serialize(new WikiReference("xwiki"), { action: "edit" });

    expect(Model.serialize(documentConstructor.mock.calls[0][0])).toBe(
      "xwiki:Main.WebHome",
    );
    expect(documentURL).toHaveBeenCalledWith("edit", undefined, undefined);
  });

  it("serializes an attachment reference to its download URL, which has no action", () => {
    const file = new AttachmentReference("file.png", page("xwiki"));

    expect(
      serializer.serialize(file, {
        action: "get",
        queryString: "rev=1.1",
        fragment: "top",
      }),
    ).toBe("/xwiki/bin/download/Space/Page/file.png");
    expect(Model.serialize(attachmentConstructor.mock.calls[0][0])).toBe(
      "xwiki:Space.Page@file.png",
    );
    const [parameters, fragment] = attachmentURL.mock.calls[0];
    expect(`${parameters}`).toBe("rev=1.1");
    expect(fragment).toBe("top");
  });
});
