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
  DragHandleMenu,
  RemoveBlockItem,
  SideMenu,
  TableColumnHeaderItem,
  TableRowHeaderItem,
  useDictionary,
} from "@blocknote/react";
import { createContext, useContext } from "react";
import type { SideMenuProps } from "@blocknote/react";
import type { ReactElement } from "react";

/**
 * The block handle menu items added by the editing features. They go through a context because BlockNote takes the
 * menu as a component type, so we can't pass it props.
 */
const DragHandleMenuItemsContext = createContext<ReactElement[]>([]);

/**
 * BlockNote's default block handle menu, minus "Colors", with the items of the editing features after "Delete".
 */
const CustomDragHandleMenu: React.FC = () => {
  const dictionary = useDictionary();
  const featureItems = useContext(DragHandleMenuItemsContext);
  // NOTE: Keep this in sync with BlockNote's default block handle menu (minus "Colors") when upgrading BlockNote.
  return (
    <DragHandleMenu>
      <RemoveBlockItem>
        {dictionary.drag_handle.delete_menuitem}
      </RemoveBlockItem>
      {featureItems}
      <TableRowHeaderItem>
        {dictionary.drag_handle.header_row_menuitem}
      </TableRowHeaderItem>
      <TableColumnHeaderItem>
        {dictionary.drag_handle.header_column_menuitem}
      </TableColumnHeaderItem>
    </DragHandleMenu>
  );
};

/**
 * BlockNote's default side menu, using {@link CustomDragHandleMenu}.
 */
const CustomSideMenu: React.FC<SideMenuProps> = (props) => (
  <SideMenu {...props} dragHandleMenu={CustomDragHandleMenu} />
);

export { CustomSideMenu, DragHandleMenuItemsContext };
