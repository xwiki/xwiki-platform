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

import DOMPurify from "dompurify";

// Guards against setAttribute throwing on an invalid attribute name; it is not an escaping mechanism (the DOM escapes
// attribute values when the element is serialized).
const ATTRIBUTE_NAME = /^[a-zA-Z_:][-a-zA-Z0-9_:.]*$/;

// The prefix under which the server-side HTML rendering keeps the attributes that the HTML sanitizer doesn't allow.
const TRANSLATED_ATTRIBUTE_PREFIX = "data-xwiki-translated-attribute-";

/**
 * @param params - the parameters as an object or a JSON-serialized object
 * @returns the parameters as an object, or undefined when they are neither
 */
function parseParameters(params: unknown): object | undefined {
  let map = params;
  if (typeof map === "string") {
    try {
      map = JSON.parse(map);
    } catch {
      return undefined;
    }
  }
  return map && typeof map === "object" ? map : undefined;
}

/**
 * Sets an attribute on the given element, checked with the HTML sanitizer: an attribute it doesn't allow on the
 * element is set with the `data-xwiki-translated-attribute-` prefix instead, and dropped when even the prefixed name
 * isn't allowed.
 *
 * @param element - the element to set the attribute on
 * @param name - the attribute name
 * @param value - the attribute value
 */
function setSanitizedAttribute(
  element: HTMLElement,
  name: string,
  value: string,
): void {
  const tagName = element.tagName.toLowerCase();
  const attributeName = DOMPurify.isValidAttribute(tagName, name, value)
    ? name
    : TRANSLATED_ATTRIBUTE_PREFIX + name;
  if (
    attributeName === name ||
    DOMPurify.isValidAttribute(tagName, attributeName, value)
  ) {
    element.setAttribute(attributeName, value);
  }
}

/**
 * Copies XWiki parameters (`class`, `style` and any other attributes) onto the given element as HTML attributes. The
 * parameters come from the server renderer, either as a plain object (e.g. inside macro output, where they are kept
 * verbatim) or as a JSON string (e.g. a text style value in the top-level document, which the processor serializes so
 * BlockNote can store it as a primitive). Both forms are accepted. Each attribute goes through the HTML sanitizer, like
 * in the server-side HTML rendering (see {@link setSanitizedAttribute}).
 *
 * @param element - the element to apply the parameters to
 * @param params - the parameters as an object or a JSON-serialized object; anything else is ignored
 */
function applyXWikiParameters(element: HTMLElement, params: unknown): void {
  for (const [name, value] of Object.entries(parseParameters(params) ?? {})) {
    if (value != null && ATTRIBUTE_NAME.test(name)) {
      setSanitizedAttribute(element, name, String(value));
    }
  }
}

export { applyXWikiParameters };
