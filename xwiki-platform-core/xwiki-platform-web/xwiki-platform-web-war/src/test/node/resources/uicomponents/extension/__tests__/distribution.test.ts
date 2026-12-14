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
import DISTRIBUTION_SOURCE from "@webapp/resources/uicomponents/extension/distribution.js?raw";
import { jQueryFactory } from "jquery/factory";
import { JSDOM } from "jsdom";
import { describe, expect, it } from "vitest";
// distribution.js uses Prototype.js, which isn't published on npm, so the Maven build extracts it from its WebJar. See
// the unpack-prototype-for-javascript-tests execution in the pom.xml of this module.

/**
 * The flavor step of the Distribution Wizard, as extension.flavor.wiki renders it once the flavor picker has received
 * the flavors: the install button is enabled and the flavor picker lists one flavor.
 *
 * @param checked - whether the flavor is selected
 */
function flavorStepHTML(checked: boolean): string {
  return `
    <div id="extension.flavor">
      <form>
        <input class="button" type="submit" value="Install this flavor" name="installFlavor" />
        <div class="xwiki-flavor-picker">
          <ul>
            <li class="xwiki-flavor-picker-option">
              <input type="radio" name="flavor" value="org.xwiki.platform:flavor:::1.0" ${checked ? "checked" : ""}/>
            </li>
          </ul>
        </div>
      </form>
    </div>
  `;
}

/**
 * The part of the window that the code under test uses or that the test replaces.
 */
/**
 * The default UI step of the Distribution Wizard, which has no flavor picker.
 */
const DEFAULT_UI_STEP_HTML =
  '<div id="extension.defaultui"><form></form></div>';

type DistributionWindow = Window & {
  XWiki: { domIsLoaded: boolean };
  require: (
    dependencies: string[],
    callback: (...modules: unknown[]) => void,
  ) => void;
  eval: (source: string) => void;
};

let window: DistributionWindow;

// jQuery, bound to the window of the test.
let $: ReturnType<typeof jQueryFactory>;

// The RequireJS callbacks that haven't been called yet: the test decides when the modules are loaded.
let pendingRequires: (() => void)[] = [];

/**
 * Loads a step, the way the browser does: Prototype.js first, then distribution.js, which enhances the step right away
 * since the DOM is already loaded. jQuery is loaded through RequireJS.
 *
 * @param stepHTML - the HTML of the step
 */
function loadStep(stepHTML: string): void {
  pendingRequires = [];
  window = new JSDOM(`<html><body id="body">${stepHTML}</body></html>`, {
    runScripts: "dangerously",
  }).window as unknown as DistributionWindow;
  window.eval(PROTOTYPE_SOURCE);
  $ = jQueryFactory(window);
  window.XWiki = { domIsLoaded: true };
  window.require = (_dependencies, callback) => {
    pendingRequires.push(() => callback($));
  };
  window.eval(DISTRIBUTION_SOURCE);
}

/**
 * @param checked - whether the flavor is selected when the step is loaded
 */
function loadFlavorStep(checked: boolean): void {
  loadStep(flavorStepHTML(checked));
}

function loadRequiredModules(): void {
  pendingRequires.splice(0).forEach((callback) => callback());
}

function isInstallFlavorEnabled(): boolean {
  return !window.document.querySelector<HTMLInputElement>(
    'input[name="installFlavor"]',
  )!.disabled;
}

/**
 * Selects or unselects the flavor, then sends the event that the flavor picker sends when its selection changes.
 *
 * @param checked - whether the flavor is selected
 */
function selectFlavor(checked: boolean): void {
  window.document.querySelector<HTMLInputElement>(
    'input[name="flavor"]',
  )!.checked = checked;
  $(".xwiki-flavor-picker").trigger("xwiki:flavorpicker:updated");
}

describe("XWiki.FlavorOrDefaultUIStep", () => {
  it("disables the install button when no flavor is selected, before jQuery is loaded", () => {
    // The install button must be disabled as soon as the step is enhanced, before the flavor picker sends any update
    // event.
    loadFlavorStep(false);

    expect(isInstallFlavorEnabled()).toBe(false);
  });

  it("keeps the install button enabled when a flavor is already selected", () => {
    loadFlavorStep(true);

    expect(isInstallFlavorEnabled()).toBe(true);
  });

  it("enables the install button once a flavor is selected", () => {
    loadFlavorStep(false);
    loadRequiredModules();

    selectFlavor(true);

    expect(isInstallFlavorEnabled()).toBe(true);
  });

  it("disables the install button again when the flavor is unselected", () => {
    loadFlavorStep(false);
    loadRequiredModules();
    selectFlavor(true);

    selectFlavor(false);

    expect(isInstallFlavorEnabled()).toBe(false);
  });

  it("enhances the default UI step, which has no flavor picker", () => {
    expect(() => {
      loadStep(DEFAULT_UI_STEP_HTML);
      loadRequiredModules();
    }).not.toThrow();
  });
});
