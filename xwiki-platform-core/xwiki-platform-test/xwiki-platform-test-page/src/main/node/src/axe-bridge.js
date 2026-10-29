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
 * Bridge between the page test framework (JVM side) and axe-core (Node.js side).
 *
 * The bridge is started once per JVM and kept alive: it reads one JSON request per line
 * on stdin and answers with one JSON response per line on stdout, which keeps the Node.js
 * startup cost out of the per-page validation time.
 *
 * Vite bundles this script with jsdom and axe-core into a single file shipped in the jar of
 * xwiki-platform-test-page (see vite.config.js), so that it runs with no node_modules around.
 *
 * Request: {"id": <number>, "html": <string>, "label": <string>, "tags": [<string>, ...],
 *           "disabledRules": [<string>, ...]}
 * Response: {"id": <number>, "ok": true, "violationCount": <number>, "violations": <report>,
 *            "incomplete": <report>}
 * or:       {"id": <number>, "ok": false, "error": <string>}
 * The reports are readable text, following the format of the docker based tests
 * (org.xwiki.test.ui.AbstractXWikiCustomAxeReporter); they are empty when there is nothing to report.
 */
import { createInterface } from "node:readline";
import axeSource from "axe-core/axe.min.js?raw";
import { JSDOM, VirtualConsole } from "jsdom";

function formatViolations(label, rules)
{
    if (rules.length === 0) {
        return "";
    }
    const lines = [`Check for page [${label}].`, `Found [${rules.length}] failing rule(s).`, ""];
    rules.forEach((rule, index) => {
        lines.push(`${index + 1}: ${rule.help}`, `Rule ID: ${rule.id}`, `Description: ${rule.description}`,
            `Help URL: ${rule.helpUrl}`, `Help: ${rule.help}`, `Impact: ${rule.impact}`,
            `Tags: ${rule.tags.join(", ")}`);
        for (const node of rule.nodes) {
            lines.push("", "HTML element: ", ...node.html.split(/\r?\n/).map((line) => `\t${line.trim()}`),
                `Selector: ${node.target.flat(Infinity).join(" ")}`, node.failureSummary ?? "");
        }
        lines.push("");
    });
    return lines.join("\n");
}

function formatIncomplete(label, rules)
{
    return rules.map((rule) => `[${rule.id}] (${rule.impact}) - ${label} - ${rule.helpUrl}\n`).join("");
}

async function analyze(request)
{
    const isolatedConsole = new VirtualConsole();
    // The rendered HTML usually comes as a content fragment. jsdom provides neither the page context
    // (title, language, landmarks) nor a style/layout engine around it: full-page and CSS-dependent
    // rules never produce meaningful results there and are expected to be disabled through the
    // default disabled rules of the java side (org.xwiki.test.page.accessibility.WCAGCustomizer).
    const dom = new JSDOM(request.html, { runScripts: "outside-only", virtualConsole: isolatedConsole });
    try {
        dom.window.eval(axeSource);
        const options = {
            runOnly: { type: "tags", values: request.tags },
            rules: {},
            resultTypes: ["violations", "incomplete"]
        };
        for (const rule of request.disabledRules ?? []) {
            options.rules[rule] = { enabled: false };
        }
        const results = await dom.window.axe.run(dom.window.document, options);
        return {
            violationCount: results.violations.length,
            violations: formatViolations(request.label, results.violations),
            incomplete: formatIncomplete(request.label, results.incomplete)
        };
    } finally {
        dom.window.close();
    }
}

function write(response)
{
    process.stdout.write(JSON.stringify(response) + "\n");
}

async function handle(line)
{
    if (!line.trim()) {
        return;
    }
    let request;
    try {
        request = JSON.parse(line);
        write({ id: request.id, ok: true, ...await analyze(request) });
    } catch (error) {
        // Errors thrown by axe come from the jsdom realm: they are not instances of this realm's Error.
        write({ id: request?.id ?? null, ok: false, error: String(error?.message ?? error) });
    }
}

// Requests are handled one at a time, and the process only exits once the last one is answered. A failing
// request never breaks the chain of the next ones.
let pending = Promise.resolve();
const input = createInterface({ input: process.stdin, terminal: false });
input.on("line", (line) => {
    pending = pending.then(() => handle(line)).catch((error) => process.stderr.write(`${error}\n`));
});
input.on("close", () => pending.then(() => process.exit(0)));
