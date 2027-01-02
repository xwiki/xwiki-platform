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
import {
  BlockColorsItem,
  ColorStyleButton,
  useDictionary,
} from "@blocknote/react";
import type { EditorFeature, FeatureContribution } from "../editorFeature";

/**
 * BlockNote's "Colors" item for the block handle menu, with BlockNote's own label.
 */
const BlockColorsMenuItem: React.FC = () => {
  const dictionary = useDictionary();
  return (
    <BlockColorsItem>{dictionary.drag_handle.colors_menuitem}</BlockColorsItem>
  );
};

/**
 * Lets users pick text and background colors from the formatting toolbar and the block handle menu. Off by default,
 * since styling is the skin's job. It only adds the controls: colors are always in the schema.
 *
 * @since 19.0.0RC1
 * @beta
 */
const colorsFeature: EditorFeature = {
  id: "colors",
  enabledByDefault: false,
  contribute(): FeatureContribution {
    return {
      formattingToolbar: {
        items: [<ColorStyleButton key="colorStyleButton" />],
      },
      dragHandleMenu: {
        items: [<BlockColorsMenuItem key="blockColorsMenuItem" />],
      },
    };
  },
};

export { colorsFeature };
