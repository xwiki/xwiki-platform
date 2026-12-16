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

/**
 * Translates the messages of the editor synchronously, e.g. while the slash menu is built. The messages are loaded
 * before the editor is created.
 *
 * @since 19.0.0RC1
 * @since 18.10.2
 */
interface Translator {
  /**
   * @param key - the translation key, without the prefix the localization module adds back
   * @param params - the parameters of the translation message
   * @returns the translated message, or the full key when it has no translation
   */
  translate(key: string, ...params: unknown[]): string;
}

const translatorName = "Translator";

export { translatorName };
export type { Translator };
