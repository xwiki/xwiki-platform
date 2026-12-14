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
import type { IconMetadata } from "@xwiki/platform-icons";
import type { ReactElement } from "react";

type IconMetadataViewProps = {
  /**
   * Where the icon comes from, none when the thing it stands for has no icon.
   */
  icon?: IconMetadata;

  /**
   * The class set on the rendered element, e.g. to size it.
   */
  className?: string;
};

/**
 * Shows an icon given where it comes from: the image at its URL, or an element carrying its CSS class. The icon
 * repeats what the text next to it already says, so the image gets no alternative text. An element is rendered even
 * without an icon, so that what lays the icon out keeps its slot.
 */
export const IconMetadataView: React.FC<IconMetadataViewProps> = ({
  icon,
  className,
}): ReactElement =>
  icon && "url" in icon ? (
    <img src={icon.url} alt="" className={className} />
  ) : (
    <span className={[icon?.cssClass, className].filter(Boolean).join(" ")} />
  );
