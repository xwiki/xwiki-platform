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

import LOGGING_SOURCE from "@webapp/resources/uicomponents/logging/logging.js?raw";
import { jQueryFactory } from "jquery/factory";
import { JSDOM } from "jsdom";
import { beforeEach, describe, expect, it } from "vitest";

// JSDOM doesn't perform any layout, so the test defines the height of the log and of its items.
const LOG_HEIGHT = 100;
const ITEM_HEIGHT = 20;
const END_OF_20_ITEMS = 20 * ITEM_HEIGHT - LOG_HEIGHT;

type LoggingWindow = Window & {
  Element: typeof Element;
  Event: typeof Event;
  require: (
    dependencies: string[],
    callback: (...modules: unknown[]) => void,
  ) => void;
  eval: (source: string) => void;
};

let window: LoggingWindow;

// Whether the log is displayed or hidden (e.g. because it is in an inactive tab).
let logDisplayed = true;

// jQuery, bound to the window of the test.
let $: ReturnType<typeof jQueryFactory>;

function jobHTML(itemCount: number, loading: boolean): string {
  const items = Array.from({ length: itemCount }, (_, index) => {
    const loadingClass =
      loading && index === itemCount - 1 ? " log-item-loading" : "";
    return `<li class="log-item log-item-info${loadingClass}"><div>Item ${index}</div></li>`;
  });
  return `<div class="job"><ul class="log">${items.join("")}</ul></div>`;
}

/**
 * Gives the logs a scroll behavior similar to the one of a browser: the position is limited by the content, and it is
 * lost when the log is detached from the page.
 */
function simulateLayout(): void {
  const positions = new WeakMap<Element, number>();
  const maxScrollTop = (log: Element) =>
    Math.max(0, log.scrollHeight - log.clientHeight);
  Object.defineProperties(window.Element.prototype, {
    clientHeight: { get: () => (logDisplayed ? LOG_HEIGHT : 0) },
    scrollHeight: {
      get(this: Element) {
        return logDisplayed
          ? Math.max(LOG_HEIGHT, this.children.length * ITEM_HEIGHT)
          : 0;
      },
    },
    scrollTop: {
      get(this: Element) {
        return this.isConnected ? (positions.get(this) ?? 0) : 0;
      },
      set(this: Element, value: number) {
        positions.set(this, Math.min(Math.max(0, value), maxScrollTop(this)));
      },
    },
  });
}

function getLog(): Element {
  return window.document.querySelector(".log")!;
}

function scrollLog(position: number): void {
  getLog().scrollTop = position;
  getLog().dispatchEvent(new window.Event("scroll"));
}

/**
 * Replaces the job with an updated version, the way the extension manager does.
 */
function refreshJob(itemCount: number, loading = true): void {
  const oldJob = $(".job");
  const newJob = $(jobHTML(itemCount, loading));
  oldJob.replaceWith(newJob);
  $(window.document).trigger("xwiki:dom:updated", {
    elements: newJob.toArray(),
    previousElements: oldJob.toArray(),
  });
}

describe("The scroll position of a log", () => {
  beforeEach(() => {
    logDisplayed = true;
    window = new JSDOM(`<html><body>${jobHTML(20, true)}</body></html>`, {
      runScripts: "dangerously",
    }).window as unknown as LoggingWindow;
    simulateLayout();
    $ = jQueryFactory(window);
    window.require = (_dependencies, callback) => callback($);
    window.eval(LOGGING_SOURCE);
  });

  it("is at the end while the job is running", () => {
    expect(getLog().scrollTop).toBe(END_OF_20_ITEMS);

    refreshJob(25);

    expect(getLog().scrollTop).toBe(END_OF_20_ITEMS + 5 * ITEM_HEIGHT);
  });

  it("is preserved by all the refreshes when the user has scrolled up", () => {
    scrollLog(60);

    refreshJob(25);
    expect(getLog().scrollTop).toBe(60);

    // No scroll event was fired since the previous refresh.
    refreshJob(30);
    expect(getLog().scrollTop).toBe(60);
  });

  it("is preserved when the user has scrolled up to the very beginning", () => {
    scrollLog(0);

    refreshJob(25);

    expect(getLog().scrollTop).toBe(0);
  });

  it("is preserved when the job finishes", () => {
    scrollLog(60);

    refreshJob(25, false);

    expect(getLog().scrollTop).toBe(60);
  });

  it("follows the end again after the user has scrolled back to the end", () => {
    scrollLog(60);
    refreshJob(25);

    // The position reported by the browser can be slightly before the end.
    scrollLog(END_OF_20_ITEMS + 5 * ITEM_HEIGHT - 1);
    refreshJob(30);

    expect(getLog().scrollTop).toBe(END_OF_20_ITEMS + 10 * ITEM_HEIGHT);
  });

  it("is preserved by the refreshes performed while the log is hidden", () => {
    scrollLog(60);

    logDisplayed = false;
    refreshJob(25);
    logDisplayed = true;
    refreshJob(30);

    expect(getLog().scrollTop).toBe(60);
  });

  it("is preserved when the log is updated without being replaced", () => {
    scrollLog(60);

    $(window.document).trigger("xwiki:dom:updated", {
      elements: $(".job").toArray(),
    });

    expect(getLog().scrollTop).toBe(60);
  });
});
