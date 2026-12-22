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
import { COLORS_DEFAULT } from "@blocknote/core";

/**
 * The color properties of blocks and text, with the BlockNote palette entry each one uses.
 */
const COLOR_PROPERTIES = Object.entries({
  textColor: "text",
  backgroundColor: "background",
} as const);

/**
 * @param hex - a color like `#f1e5df`
 * @returns the same color like `rgb(241, 229, 223)`
 */
function toRGB(hex: string): string {
  const channels = hex
    .slice(1)
    .match(/../g)!
    .map((channel) => parseInt(channel, 16));
  return `rgb(${channels.join(", ")})`;
}

/**
 * BlockNote's palette with its colors as `rgb(r, g, b)`, the format the server sends colors in. This way a saved
 * palette color is found again on load with a plain string comparison.
 */
const PALETTE = Object.entries(COLORS_DEFAULT).map(([name, colors]) => ({
  name,
  text: toRGB(colors.text),
  background: toRGB(colors.background),
}));

/**
 * CSS color names that are also BlockNote palette names, as `rgb()`. Without this, a `brown` from the page source
 * would show up, and get saved, as the lighter palette brown.
 */
const CSS_COLORS_NAMED_LIKE_PALETTE = new Map([
  ["gray", "rgb(128, 128, 128)"],
  ["brown", "rgb(165, 42, 42)"],
  ["red", "rgb(255, 0, 0)"],
  ["orange", "rgb(255, 165, 0)"],
  ["yellow", "rgb(255, 255, 0)"],
  ["green", "rgb(0, 128, 0)"],
  ["blue", "rgb(0, 0, 255)"],
  ["purple", "rgb(128, 0, 128)"],
  ["pink", "rgb(255, 192, 203)"],
]);

/**
 * Replaces palette color names (e.g. `brown`) with the colors BlockNote uses for them in its HTML export, so the saved
 * page looks like the editor. {@link cssColorsToPalette} does the reverse.
 *
 * @param properties - the props of a block or the styles of a text, changed in place
 * @since 19.0.0RC1
 * @since 18.10.2
 * @beta
 */
function paletteColorsToCSS(properties: Record<string, unknown>): void {
  for (const [property, entry] of COLOR_PROPERTIES) {
    const paletteColor = PALETTE.find(
      ({ name }) => name === properties[property],
    );
    if (paletteColor) {
      properties[property] = paletteColor[entry];
    }
  }
}

/**
 * Replaces palette colors coming from the server with their palette names, so the editor shows them. CSS color names
 * that clash with palette names (e.g. `brown`) become `rgb()`, so a palette name in the editor always means a palette
 * color.
 *
 * @param properties - the props of a block or the styles of a text, as sent by the server, changed in place
 * @since 19.0.0RC1
 * @since 18.10.2
 * @beta
 */
function cssColorsToPalette(properties: Record<string, unknown>): void {
  for (const [property, entry] of COLOR_PROPERTIES) {
    const color = properties[property];
    if (typeof color === "string") {
      properties[property] =
        CSS_COLORS_NAMED_LIKE_PALETTE.get(color) ??
        PALETTE.find((paletteColor) => paletteColor[entry] === color)?.name ??
        color;
    }
  }
}

export { cssColorsToPalette, paletteColorsToCSS };
