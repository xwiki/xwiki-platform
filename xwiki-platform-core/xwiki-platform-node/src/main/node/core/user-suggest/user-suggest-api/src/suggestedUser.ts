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

/**
 * A user returned by a user lookup, e.g. to mention them in a content or to pick them in a user picker. Not the
 * `UserDetails` of the authentication API, which describes the logged in user and holds no reference to designate
 * them with.
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
type SuggestedUser = {
  /**
   * The reference of the user, in the form the backend expects to designate them (e.g. "XWiki.Admin").
   */
  reference: string;

  /**
   * The user name to display.
   */
  name: string;

  /**
   * Additional information telling apart two users with the same name, e.g. an email address.
   */
  qualifier?: string;

  /**
   * The user avatar, or the icon standing for it when the user has no avatar.
   */
  avatar?: IconMetadata;
};

export type { SuggestedUser };
