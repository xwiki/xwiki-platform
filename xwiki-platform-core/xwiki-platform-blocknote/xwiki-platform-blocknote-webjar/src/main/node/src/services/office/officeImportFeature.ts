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
  UnsupportedContentError,
  officeImporterName,
} from "./XWikiOfficeImporter";
import { localizationName } from "@xwiki/platform-localization-api";
import type { XWikiOfficeImporter } from "./XWikiOfficeImporter";
import type {
  EditorFeature,
  EditorInstance,
} from "@xwiki/platform-editors-blocknote-react";
import type { Localization } from "@xwiki/platform-localization-api";

declare module "@xwiki/platform-editors-blocknote-react" {
  interface EditorFeatures {
    /**
     * The office import is enabled when this is missing. Set it to `false` when the office server is not connected.
     */
    officeImport?: false;
  }
}

/**
 * Adds the "Import Office File" item to the slash menu, which imports the content of an office file with the
 * {@link XWikiOfficeImporter}. It contributes nothing when the user can't attach files, since the office file has to be
 * attached to the source document to be converted.
 *
 * @since 19.0.0RC1
 * @since 18.10.2
 */
const officeImportFeature: EditorFeature = {
  id: "officeImport",
  contribute({ options, serviceContainer, getInstance }) {
    if (options.upload === false) {
      return undefined;
    }
    const localization = serviceContainer.get<Localization>(localizationName);
    const t = (key: string) => localization.get(`officeImport.${key}`);
    return {
      slashMenuItems: () => [
        {
          title: t("title"),
          subtext: t("subtext"),
          // BlockNote's "Others" group, named after the emoji item, the only default item in it, so it's translated.
          group: getInstance().editor.dictionary.slash_menu.emoji.group,
          aliases: ["office", "import", "word", "docx", "odt"],
          onItemClick: () => {
            void importOfficeFile(
              serviceContainer.get<XWikiOfficeImporter>(officeImporterName),
              getInstance(),
              t,
            );
          },
        },
      ],
    };
  },
};

async function importOfficeFile(
  importer: XWikiOfficeImporter,
  instance: EditorInstance,
  t: (key: string) => string,
): Promise<void> {
  let progress: ReturnType<typeof XWiki.widgets.Notification.show> | undefined;
  try {
    const fileName = await importer.import(instance, () => {
      progress = XWiki.widgets.Notification.show(t("inProgress"), "inprogress");
    });
    if (fileName !== undefined) {
      const done = XWiki.widgets.Notification.show(t("done"), "done");
      progress?.replace(done);
    }
  } catch (error) {
    // Nobody awaits this function, so the error is reported here.
    console.error("Failed to import the office file.", error);
    const message =
      error instanceof UnsupportedContentError
        ? t("unsupportedContent")
        : t("failed");
    // Shown even when the import failed before it started, when there is no progress notification to replace.
    const failure = XWiki.widgets.Notification.show(message, "error");
    progress?.replace(failure);
  }
}

export { officeImportFeature };
