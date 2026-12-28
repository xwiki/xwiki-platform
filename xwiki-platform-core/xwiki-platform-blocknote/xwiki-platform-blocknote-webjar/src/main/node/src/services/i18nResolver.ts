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
import { loadById } from "@xwiki/platform-xwiki-utils";
import type { I18n } from "vue-i18n";

declare global {
  // RequireJS API.
  const define: (moduleName: string, moduleDefinition: unknown) => void;
}

/**
 * The translation keys the editor needs, without the prefix that the localization module adds back.
 */
const TRANSLATION_KEYS = [
  "editor.label",
  "autoSaveSummary",
  "upload.failed",
  "officeImport.title",
  "officeImport.subtext",
  "officeImport.inProgress",
  "officeImport.done",
  "officeImport.failed",
  "officeImport.unsupportedContent",
];

type Config = {
  locale: string;
  prefix: string;
  keys: string[];
};

type Translation = {
  config: Config;
  messages: Record<string, string>;
};

async function fetchTranslation(): Promise<Translation> {
  define("xwiki-blocknote-translation-keys", {
    locale: document.documentElement.getAttribute("lang"),
    prefix: "blocknote.",
    keys: TRANSLATION_KEYS,
  });
  const [config, translatedMessages] = await loadById<
    [Config, Record<string, string>]
  >(
    "xwiki-blocknote-translation-keys",
    "xwiki-l10n!xwiki-blocknote-translation-keys",
  );
  // Add back the prefix to the keys.
  const messages: Record<string, string> = {};
  for (const [key, value] of Object.entries(translatedMessages)) {
    if (typeof value === "string") {
      messages[`${config.prefix}${key}`] = value;
    }
  }
  return { config, messages };
}

export async function i18nResolver(i18n: I18n): Promise<I18n> {
  try {
    const translation = await fetchTranslation();
    i18n.global.setLocaleMessage(
      translation.config.locale,
      translation.messages,
    );
  } catch (error) {
    console.error("Failed to load translations: ", error);
  }

  return i18n;
}
