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
import { cssColorsToPalette, paletteColorsToCSS } from "../../misc/colors";
import { COLORS_DEFAULT } from "@blocknote/core";
import { describe, expect, test } from "vitest";

describe("paletteColorsToCSS", () => {
  test("replaces the palette colors with the CSS colors of the palette entry of each property, as rgb()", () => {
    // COLORS_DEFAULT.brown is { text: "#7b5540", background: "#f1e5df" }.
    const properties = {
      textColor: "brown",
      backgroundColor: "brown",
      textAlignment: "center",
    };

    paletteColorsToCSS(properties);

    expect(properties).toEqual({
      textColor: "rgb(123, 85, 64)",
      backgroundColor: "rgb(241, 229, 223)",
      textAlignment: "center",
    });
  });

  test("keeps the colors that are not palette colors", () => {
    const properties = { textColor: "#fff", backgroundColor: "default" };

    paletteColorsToCSS(properties);

    expect(properties).toEqual({
      textColor: "#fff",
      backgroundColor: "default",
    });
  });
});

describe("cssColorsToPalette", () => {
  test("replaces the CSS colors of the palette entry of each property with the palette colors", () => {
    // COLORS_DEFAULT.blue is { text: "#006d9a", background: "#cfedff" }.
    const properties = {
      textColor: "rgb(0, 109, 154)",
      backgroundColor: "rgb(207, 237, 255)",
    };

    cssColorsToPalette(properties);

    expect(properties).toEqual({ textColor: "blue", backgroundColor: "blue" });
  });

  test("keeps the CSS color of another palette entry", () => {
    // Blue's background color, set as a text color.
    const properties = { textColor: "rgb(207, 237, 255)" };

    cssColorsToPalette(properties);

    expect(properties.textColor).toBe("rgb(207, 237, 255)");
  });

  test.each(Object.keys(COLORS_DEFAULT))(
    "replaces the CSS named color %s, which is also a palette color, with its RGB value",
    (name) => {
      const properties = { textColor: name, backgroundColor: name };

      cssColorsToPalette(properties);

      expect(properties.textColor).toMatch(/^rgb\(\d+, \d+, \d+\)$/);
      expect(properties.backgroundColor).toBe(properties.textColor);
    },
  );

  test("keeps the other colors", () => {
    const properties = {
      textColor: "Brown",
      backgroundColor: "rgba(0, 0, 0, 0.5)",
      textAlignment: "left",
    };

    cssColorsToPalette(properties);

    expect(properties).toEqual({
      textColor: "Brown",
      backgroundColor: "rgba(0, 0, 0, 0.5)",
      textAlignment: "left",
    });
  });

  test("is reversed by paletteColorsToCSS for the palette colors", () => {
    for (const name of Object.keys(COLORS_DEFAULT)) {
      const properties = { textColor: name, backgroundColor: name };

      paletteColorsToCSS(properties);
      cssColorsToPalette(properties);

      expect(properties).toEqual({ textColor: name, backgroundColor: name });
    }
  });
});
