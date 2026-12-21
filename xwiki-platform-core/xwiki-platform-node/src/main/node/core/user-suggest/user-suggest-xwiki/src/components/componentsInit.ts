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

import { userSuggesterName } from "@xwiki/platform-user-suggest-api";
import { inject, injectable } from "inversify";
import type { AuthenticationManagerProvider } from "@xwiki/platform-authentication-api";
import type { DocumentService } from "@xwiki/platform-document-api";
import type { IconMetadata } from "@xwiki/platform-icons";
import type { RemoteURLSerializerProvider } from "@xwiki/platform-model-remote-url-api";
import type {
  SuggestedUser,
  UserSuggestOptions,
  UserSuggester,
} from "@xwiki/platform-user-suggest-api";
import type { Container } from "inversify";

// As many suggestions as the CKEditor mentions show.
const DEFAULT_LIMIT = 6;

/**
 * A user suggestion as returned by the user suggestion template.
 */
type UserSuggestion = {
  value: string;
  label: string;
  hint?: string | null;
  icon?: { url?: string; cssClass?: string };
};

/**
 * @param icon - the icon metadata of a suggestion, which the template fills with the avatar of the user or with the
 *   icon standing for a user
 * @returns where the icon comes from, none when the template gave neither a URL nor a CSS class
 */
function toIconMetadata(
  icon: UserSuggestion["icon"],
): IconMetadata | undefined {
  if (icon?.url) {
    return { url: icon.url };
  }
  return icon?.cssClass ? { cssClass: icon.cssClass } : undefined;
}

/**
 * Suggests the users of an XWiki instance, using the same user suggestion template as the CKEditor mentions and the
 * user pickers, so that they all agree on which users exist and on how they are displayed. The template applies the
 * user scope of the wiki (see the `wiki=auto` mode of `uorgsuggest.vm`), which says whether the local users, the
 * users of the main wiki, or both can be suggested.
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
@injectable()
class XWikiUserSuggester implements UserSuggester {
  constructor(
    @inject("RemoteURLSerializerProvider")
    private readonly remoteURLSerializerProvider: RemoteURLSerializerProvider,
    @inject("DocumentService")
    private readonly documentService: DocumentService,
    @inject("AuthenticationManagerProvider")
    private readonly authenticationManagerProvider: AuthenticationManagerProvider,
  ) {}

  async suggestUsers(
    query: string,
    options?: UserSuggestOptions,
  ): Promise<SuggestedUser[]> {
    const response = await fetch(this.getSuggestionsURL(query, options), {
      headers: await this.getCredentials(),
    });
    if (!response.ok) {
      throw new Error(`Unexpected response status [${response.status}].`);
    }
    const suggestions: UserSuggestion[] = await response.json();

    return suggestions.map((suggestion) => ({
      // The suggestion value is the user reference serialized relative to the wiki the request was sent to, so a
      // user of another wiki carries its wiki prefix.
      reference: suggestion.value,
      name: suggestion.label,
      qualifier: suggestion.hint ?? undefined,
      avatar: toIconMetadata(suggestion.icon),
    }));
  }

  /**
   * @param query - the text the suggested users have to match
   * @param options - how to look the users up
   * @returns the URL rendering the user suggestion template against the document the users are looked up for, whose
   *   wiki is then the wiki whose users are suggested. The URL is built from the template the server rendered for the
   *   current wiki, so a document of another wiki still reaches the current one, see XWIKI-20623.
   */
  private getSuggestionsURL(
    query: string,
    options?: UserSuggestOptions,
  ): string {
    const parameters = new URLSearchParams({
      xpage: "uorgsuggest",
      media: "json",
      uorg: "user",
      // Let the wiki decide which users can be suggested, rather than applying its user scope here.
      wiki: "auto",
      input: query,
      limit: `${options?.limit ?? DEFAULT_LIMIT}`,
    });
    const url = this.remoteURLSerializerProvider
      .get()
      ?.serialize(
        options?.contextDocumentReference ??
          this.documentService.getCurrentDocumentReference().value,
        { action: "get", queryString: parameters },
      );
    if (!url) {
      throw new Error("Failed to resolve the user suggestion URL.");
    }
    return url;
  }

  private async getCredentials(): Promise<{ Authorization?: string }> {
    const authorizationHeader = await this.authenticationManagerProvider
      .get()
      ?.getAuthorizationHeader();
    return authorizationHeader ? { Authorization: authorizationHeader } : {};
  }
}

/**
 * Registers the XWiki implementation of the user suggester.
 *
 * @since 19.0.0RC1
 * @since 18.10.1
 * @beta
 */
class ComponentInit {
  /**
   * @param container - the container to register the user suggester in
   * @param name - the name to register it under, needed only by an application configured with several backends at
   *   once, which then resolves the suggester of the backend it means
   */
  constructor(container: Container, name?: string) {
    const binding = container
      .bind<UserSuggester>(userSuggesterName)
      .to(XWikiUserSuggester)
      .inSingletonScope();
    if (name) {
      binding.whenNamed(name);
    }
  }
}

export { ComponentInit };
