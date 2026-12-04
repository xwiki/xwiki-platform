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

import type { EntityReference } from "@xwiki/platform-model-api";

/**
 * The parts of a URL that the serialized reference doesn't carry.
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
type RemoteURLOptions = {
  /**
   * The action to perform on the referenced entity, e.g. `view` or `edit`. The backend decides which actions it
   * supports and which one it serializes to when this is missing. It doesn't apply to an attachment, whose URL
   * downloads it.
   */
  action?: string;

  /**
   * The query string parameters to add to the URL, without the leading `?`.
   */
  queryString?: string | URLSearchParams;

  /**
   * The fragment identifier to add to the URL, without the leading `#`.
   */
  fragment?: string;
};

/**
 * @since 18.0.0RC1
 * @beta
 */
interface RemoteURLSerializer {
  /**
   * @param reference - the reference to serialize
   * @param options - the parts of the URL the reference doesn't carry
   *
   * @since 19.0.0RC1 for the `options` parameter
   * @since 18.10.1 for the `options` parameter
   */
  serialize(
    reference?: EntityReference,
    options?: RemoteURLOptions,
  ): string | undefined;
}

export type { RemoteURLOptions, RemoteURLSerializer };
