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
import { officeImporterName } from "./XWikiOfficeImporter";
import type { XWikiOfficeImporter } from "./XWikiOfficeImporter";
import type { EditorFeature } from "@xwiki/platform-editors-blocknote-react";

/**
 * The translated texts of the office import feature. They are needed synchronously, when the slash menu is built.
 */
type OfficeImportLabels = {
  // The title of the slash menu item.
  title: string;
  // The description of the slash menu item.
  subtext: string;
  // The notification shown while the office file is uploaded and converted.
  inProgress: string;
  // The notification shown once the content is imported.
  done: string;
  // The notification shown when the import fails.
  failed: string;
};

/**
 * @param labels - the translated texts of the feature
 * @returns the editor feature adding the "Import Office File" item to the slash menu, which imports the content of an
 *   office file with the {@link XWikiOfficeImporter}; it contributes nothing when the user can't attach files, since
 *   the office file has to be attached to the source document to be converted
 * @since 19.0.0RC1
 * @since 18.10.2
 */
function createOfficeImportFeature(labels: OfficeImportLabels): EditorFeature {
  return {
    id: "officeImport",
    contribute({ options, serviceContainer, getInstance }) {
      if (options.upload === false) {
        return undefined;
      }
      return {
        slashMenuItems: () => [
          {
            title: labels.title,
            subtext: labels.subtext,
            // BlockNote's "Others" group, named after the emoji item, the only default item in it, so it's translated.
            group: getInstance().editor.dictionary.slash_menu.emoji.group,
            aliases: ["office", "import", "word", "docx", "odt"],
            onItemClick: () => {
              void importOfficeFile(
                serviceContainer.get<XWikiOfficeImporter>(officeImporterName),
                getInstance(),
                labels,
              );
            },
          },
        ],
      };
    },
  };
}

async function importOfficeFile(
  importer: XWikiOfficeImporter,
  instance: Parameters<XWikiOfficeImporter["import"]>[0],
  labels: OfficeImportLabels,
): Promise<void> {
  let progress: ReturnType<typeof XWiki.widgets.Notification.show> | undefined;
  try {
    const fileName = await importer.import(instance, () => {
      progress = XWiki.widgets.Notification.show(
        labels.inProgress,
        "inprogress",
      );
    });
    if (fileName !== undefined) {
      progress?.replace(new XWiki.widgets.Notification(labels.done, "done"));
    }
  } catch (error) {
    // Nobody awaits this function, so the error is reported here.
    console.error("Failed to import the office file.", error);
    // The new notification shows itself, so it's shown even when the import failed before it started.
    const failure = new XWiki.widgets.Notification(labels.failed, "error");
    progress?.replace(failure);
  }
}

export { createOfficeImportFeature };
export type { OfficeImportLabels };
