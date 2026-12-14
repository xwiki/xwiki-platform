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
  DocumentReference,
  EntityType,
  SpaceReference,
} from "@xwiki/platform-model-api";
import {
  absoluteXWikiEntityReference,
  toXWikiEntityReference,
} from "@xwiki/platform-model-xwiki";
import { injectable } from "inversify";
import type { EntityReference } from "@xwiki/platform-model-api";
import type {
  RemoteURLOptions,
  RemoteURLSerializer,
} from "@xwiki/platform-model-remote-url-api";

/**
 * @param queryString - the query string parameters, as the caller passed them
 * @returns the query string parameters in the form the legacy URL computation expects
 */
function toParameters(
  queryString?: string | URLSearchParams,
): URLSearchParams | undefined {
  return typeof queryString === "string"
    ? new URLSearchParams(queryString)
    : queryString;
}

@injectable()
class XWikiRemoteURLSerializer implements RemoteURLSerializer {
  public serialize(
    reference?: EntityReference,
    options?: RemoteURLOptions,
  ): string | undefined {
    if (!reference) {
      return undefined;
    }
    switch (reference.type) {
      case EntityType.WIKI:
        // URL of the wiki home page.
        return this.serialize(new SpaceReference(reference, "Main"), options);
      case EntityType.SPACE:
        // URL of the space home page.
        return this.getDocumentURL(
          new DocumentReference("WebHome", reference),
          options,
        );
      case EntityType.DOCUMENT: {
        return this.getDocumentURL(reference, options);
      }
      case EntityType.ATTACHMENT: {
        return this.getAttachmentURL(reference, options);
      }
    }
  }

  private getDocumentURL(
    reference: EntityReference,
    options?: RemoteURLOptions,
  ): string {
    // Resolving the serialized form of a complete reference always yields a reference back.
    return new XWiki.Document(
      absoluteXWikiEntityReference(
        toXWikiEntityReference(reference),
        XWiki.currentDocument.documentReference,
      )!,
    ).getURL(
      options?.action,
      toParameters(options?.queryString),
      options?.fragment,
    );
  }

  private getAttachmentURL(
    reference: EntityReference,
    options?: RemoteURLOptions,
  ): string {
    // The attachment URL downloads it, so there is no action to perform on it.
    return new XWiki.Attachment(
      absoluteXWikiEntityReference(
        toXWikiEntityReference(reference),
        XWiki.currentDocument.documentReference,
      )!,
    ).getURL(toParameters(options?.queryString), options?.fragment);
  }
}

export { XWikiRemoteURLSerializer };
