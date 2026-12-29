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

import PROTOTYPE_SOURCE from "@test-webjars/prototype.js?raw";
import COMMENTS_SOURCE from "@webapp/resources/uicomponents/viewers/comments.js?raw";
import NOTIFICATION_SOURCE from "@webapp/resources/uicomponents/widgets/notification.js?raw";
import { jQueryFactory } from "jquery/factory";
import { JSDOM } from "jsdom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// The parts of commentsinline.vm that comments.js needs to add a comment.
const COMMENTS_HTML = `
  <div id="commentscontent">
    <div id="_comments"></div>
    <button type="button" id="openCommentForm">Comment</button>
    <div id="commentFormPlaceholder" class="hidden">
      <form action="/xwiki/bin/commentadd/Space/Page?xpage=view" method="post" id="AddComment">
        <fieldset id="commentform">
          <input type="hidden" name="XWiki.XWikiComments_replyto" value=""/>
          <div class="commentcontainer"><div class="commenteditor"></div></div>
          <input type="submit" value="Add comment"/>
          <a class="cancel" href="/xwiki/bin/view/Space/Page">Cancel</a>
        </fieldset>
      </form>
    </div>
  </div>
`;

// What commentfield.vm renders when the default editor is the plain text one.
const COMMENT_FIELD_HTML = `
  <input type="hidden" name="defaultEditorId" value="text"/>
  <textarea name="XWiki.XWikiComments_comment"></textarea>
`;

let window;

// What the server answers when a comment is posted.
let answer;

/**
 * Answers the requests in place of the server: the comment field is always returned, and the posted comment gets the
 * answer chosen by the test.
 */
class FakeXMLHttpRequest {
  readyState = 0;

  open(method, url) {
    this.url = url;
  }

  setRequestHeader() {}

  send() {
    const { status, statusText, contentType, body } = this.url.includes(
      "/commentadd/",
    )
      ? answer
      : {
          status: 200,
          statusText: "OK",
          contentType: "text/html",
          body: COMMENT_FIELD_HTML,
        };
    Object.assign(this, {
      readyState: 4,
      status,
      statusText,
      contentType,
      responseText: body,
    });
    this.onreadystatechange?.();
    this.onload?.();
  }

  getResponseHeader(name) {
    return name.toLowerCase() === "content-type" ? this.contentType : null;
  }

  getAllResponseHeaders() {
    return `Content-Type: ${this.contentType}`;
  }

  abort() {}
}

/**
 * Gives access to the fields of a form from their name (form[name]), as browsers do but not jsdom.
 */
function exposeFormFields() {
  for (const name of [
    "XWiki.XWikiComments_comment",
    "XWiki.XWikiComments_replyto",
  ]) {
    Object.defineProperty(window.HTMLFormElement.prototype, name, {
      get() {
        return this.elements.namedItem(name) ?? undefined;
      },
    });
  }
}

/**
 * Creates the part of the XWiki object that comments.js expects on the page.
 */
function createXWiki() {
  return {
    domIsLoaded: true,
    skin: "flamingo",
    Document: class {
      getURL(action) {
        return `/xwiki/bin/${action}/Space/Page`;
      }
    },
  };
}

async function postComment(text) {
  window.document.getElementById("openCommentForm").click();
  await vi.waitFor(() => expect(getCommentField()).not.toBeNull());
  getCommentField().value = text;
  window.document.querySelector("#AddComment input[type=submit]").click();
  await vi.waitFor(() =>
    expect(
      window.document.querySelector(".xnotification-inprogress"),
    ).toBeNull(),
  );
}

function getCommentField() {
  return window.document.querySelector("#AddComment textarea");
}

function getErrorNotification() {
  return window.document.querySelector(".xnotification-error").textContent;
}

describe("XWiki.viewers.Comments", () => {
  beforeEach(() => {
    window = new JSDOM(`<html><body>${COMMENTS_HTML}</body></html>`, {
      runScripts: "dangerously",
      url: "http://localhost/xwiki/bin/view/Space/Page",
    }).window;
    window.XMLHttpRequest = FakeXMLHttpRequest;
    exposeFormFields();
    window.eval(PROTOTYPE_SOURCE);
    const jQuery = jQueryFactory(window);
    window.require = (dependencies, callback) => callback(jQuery);
    window.XWiki = createXWiki();
    window.eval(NOTIFICATION_SOURCE);
    window.eval(COMMENTS_SOURCE);
  });

  afterEach(() => {
    window.close();
  });

  it("displays the reason why the comment is not saved", async () => {
    answer = {
      status: 500,
      statusText: "Internal Server Error",
      contentType: "text/plain;charset=UTF-8",
      // The server escapes the message for HTML.
      body: "Reason: [Your change hasn&#39;t been saved &#60;b>]",
    };

    await postComment("buy spamword now");

    expect(getErrorNotification()).toContain(
      "Reason: [Your change hasn't been saved <b>]",
    );
  });

  it("keeps the text of the comment when it is not saved", async () => {
    answer = {
      status: 500,
      statusText: "Internal Server Error",
      contentType: "text/plain;charset=UTF-8",
      body: "Reason: [spam]",
    };

    await postComment("buy spamword now");

    expect(getCommentField()?.value).toBe("buy spamword now");
    expect(getCommentField().disabled).toBe(false);
  });

  it("reloads the CAPTCHA when the comment is not saved", async () => {
    // The parts of the CAPTCHA that XWiki.Captcha.JCaptcha.Displayer adds to the form.
    window.document
      .querySelector("#AddComment .commentcontainer")
      .insertAdjacentHTML(
        "afterend",
        `<div id="commentCaptcha">
          <a class="captcha-refresh" href="#refreshCaptcha">Reload</a>
          <input type="text" class="captcha-answer" name="captchaAnswer" value="old answer"/>
        </div>`,
      );
    const reload = vi.fn();
    window.require(["jquery"], ($) =>
      $(".captcha-refresh").on("click", reload),
    );
    answer = {
      status: 500,
      statusText: "Internal Server Error",
      contentType: "text/plain;charset=UTF-8",
      body: "Reason: [spam]",
    };

    await postComment("buy spamword now");

    expect(reload).toHaveBeenCalledTimes(1);
    expect(window.document.querySelector(".captcha-answer").value).toBe("");
    expect(getCommentField()?.value).toBe("buy spamword now");
  });

  it("displays the HTTP status when the server answers with an error page", async () => {
    answer = {
      status: 502,
      statusText: "Bad Gateway",
      contentType: "text/html",
      body: "<html><body>Proxy error page</body></html>",
    };

    await postComment("some comment");

    expect(getErrorNotification()).toContain("Bad Gateway");
    expect(getErrorNotification()).not.toContain("Proxy error page");
  });

  it("displays the updated list of comments when the comment is saved", async () => {
    answer = {
      status: 200,
      statusText: "OK",
      contentType: "text/html",
      body: `<div class="xwikicomment" id="xwikicomment_0">some comment</div>${COMMENTS_HTML}`,
    };

    await postComment("some comment");

    expect(window.document.querySelector(".xnotification-error")).toBeNull();
    expect(window.document.getElementById("xwikicomment_0").textContent).toBe(
      "some comment",
    );
    expect(getCommentField()).toBeNull();
  });
});
