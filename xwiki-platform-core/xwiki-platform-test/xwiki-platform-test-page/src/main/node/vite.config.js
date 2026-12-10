/*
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

/*
 * Builds the axe-core bridge of the WCAG validation of the page tests (see src/axe-bridge.js and
 * org.xwiki.test.page.accessibility.AxeBridge).
 *
 * The bridge runs in a plain Node.js process, started from the jar of xwiki-platform-test-page by the tests of any
 * module: there is no node_modules next to it. So Vite bundles the bridge with all its dependencies (jsdom,
 * axe-core) into a single script, written into target/classes to be packaged in the jar, under
 * org/xwiki/test/page/accessibility/bridge. AxeBridgeEnvironment extracts that directory before starting Node.js.
 *
 * The tests of this module run against the bundle, so they catch a dependency upgrade breaking it.
 */
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";

// The directory of the jsdom sources, inside node_modules.
const jsdomLib = join(dirname(createRequire(import.meta.url).resolve("jsdom")), "jsdom");

/*
 * jsdom reads two files relative to its own sources at runtime, which the bundle cannot inline:
 * - browser/default-stylesheet.css, read with fs when jsdom computes styles: the path is rewritten to the copy
 *   placed next to the bundle;
 * - living/xhr/xhr-sync-worker.js, only resolved when jsdom loads (the bridge makes no synchronous request): the
 *   copy placed next to the bundle makes the resolution succeed.
 */
const jsdomRuntimeFiles = {
  name: "jsdom-runtime-files",
  transform: (code, id) =>
    id.endsWith("/jsdom/living/css/helpers/computed-style.js")
      ? code.replace('"../../../browser/default-stylesheet.css"', '"default-stylesheet.css"')
      : null,
  generateBundle() {
    for (const file of ["browser/default-stylesheet.css", "living/xhr/xhr-sync-worker.js"]) {
      this.emitFile({ type: "asset", fileName: file.split("/").pop(), source: readFileSync(join(jsdomLib, file)) });
    }
  },
};

// Resolves the jsdom dependencies that vite 7 cannot bundle as they are.
const jsdomDependencies = {
  name: "jsdom-dependencies",
  enforce: "pre",
  async resolveId(source, importer) {
    // The optional canvas peer dependency of jsdom stays out of the bundle: its require fails and jsdom runs without
    // it, instead of finding the placeholder module vite bundles for a missing optional peer dependency.
    if (source === "canvas") {
      return { id: source, external: true };
    }
    // The ES module build of css-tree loads its data with createRequire, which the bundle cannot resolve once it
    // runs outside of node_modules. Its CommonJS build uses plain require calls, which get bundled.
    if (source === "css-tree") {
      const resolved = await this.resolve(source, importer, { skipSelf: true });
      return resolved?.id.replace(/\/lib\/index\.js$/, "/cjs/index.cjs");
    }
    return null;
  },
};

export default defineConfig({
  plugins: [jsdomDependencies, jsdomRuntimeFiles],
  // A server-side (SSR) build targets Node.js instead of browsers.
  ssr: {
    // Bundle every dependency: the jar has no node_modules.
    noExternal: true,
    target: "node",
  },
  build: {
    ssr: "src/axe-bridge.js",
    outDir: fileURLToPath(new URL("../../../target/classes/org/xwiki/test/page/accessibility/bridge", import.meta.url)),
    emptyOutDir: true,
    rollupOptions: {
      // CommonJS keeps __dirname, which jsdom uses to locate the files above.
      output: { format: "cjs", entryFileNames: "axe-bridge.cjs" },
    },
  },
});
