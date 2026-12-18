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
import { XWikiFileUploader } from "./attachments/XWikiFileUploader";
import { DefaultLinkMetadataHandler } from "./blocknote/DefaultLinkMetadataHandler";
import { XWikiBlockNoteIterator } from "./blocknote/XWikiBlockNoteIterator";
import { XWikiBlockNoteProcessor } from "./blocknote/XWikiBlockNoteProcessor";
import { MinimalApp } from "./cristal/MinimalApp";
import { DefaultImageEditor } from "./image/DefaultImageEditor";
import { DefaultImageMetadataHandler } from "./image/DefaultImageMetadataHandler";
import { DefaultMacroEditor } from "./macros/DefaultMacroEditor";
import { DefaultMacroWizard } from "./macros/DefaultMacroWizard";
import { XWikiMacroRenderer } from "./macros/XWikiMacroRenderer";
import { DefaultMentionFactory } from "./mentions/DefaultMentionFactory";
import { XWikiOfficeImporter } from "./office/XWikiOfficeImporter";
import { officeImportFeature } from "./office/officeImportFeature";
import { DefaultSkinManager } from "./skin/DefaultSkinManager";
import { DefaultLogger } from "@xwiki/platform-api";
import { ComponentInit as DefaultAttachmentsComponentInit } from "@xwiki/platform-attachments-default";
import { ComponentInit as AuthenticationComponentList } from "@xwiki/platform-authentication-default";
import { ComponentInit as AuthenticationXWikiComponentList } from "@xwiki/platform-authentication-xwiki";
import { ComponentInit as BackendComponentList } from "@xwiki/platform-backend-api";
import { ComponentInit as BackendXWikiComponentList } from "@xwiki/platform-backend-xwiki";
import { ComponentInit as CollaborationComponentList } from "@xwiki/platform-collaboration-api";
import { ComponentInit as XWikiCollaborationComponentList } from "@xwiki/platform-collaboration-xwiki";
import { ComponentInit as DocumentXWikiComponentList } from "@xwiki/platform-document-xwiki";
import {
  ComponentInit as BlockNoteReactComponentInit,
  XWIKI_METADATA_KEYS,
  blockMetadataKeyName,
  editorFeatureName,
  xwikiRenderingFeature,
} from "@xwiki/platform-editors-blocknote-react";
import { ComponentInit as LinkSuggestComponentList } from "@xwiki/platform-link-suggest-api";
import { ComponentInit as LinkSuggestXWikiComponentList } from "@xwiki/platform-link-suggest-xwiki";
import { ComponentInit as LinkTypeComponentInit } from "@xwiki/platform-link-type-api";
import { ComponentInit as LinkTypeDefaultComponentInit } from "@xwiki/platform-link-type-default";
import { ComponentInit as LinkTypeUIComponentInit } from "@xwiki/platform-link-type-ui";
import { ComponentInit as MarkdownSyntaxConfig } from "@xwiki/platform-markdown-syntax-config";
import { ComponentInit as MinimalSyntaxConfig } from "@xwiki/platform-minimal-syntax-config";
import { ComponentInit as ModelReferenceComponentList } from "@xwiki/platform-model-reference-api";
import { ComponentInit as ModelReferenceXWikiComponentList } from "@xwiki/platform-model-reference-xwiki";
import { ComponentInit as ModelRemoteURLComponentList } from "@xwiki/platform-model-remote-url-api";
import { ComponentInit as ModelRemoteURLXWikiComponentList } from "@xwiki/platform-model-remote-url-xwiki";
import { DefaultResourceReferenceParser } from "@xwiki/platform-rendering-api";
import { ComponentInit as UserSuggestXWikiComponentList } from "@xwiki/platform-user-suggest-xwiki";
import { ComponentInit as XWikiSyntaxConfig } from "@xwiki/platform-xwiki-syntax-config";
import { Container } from "inversify";
import type {
  BlockMetadataKey,
  EditorFeature,
} from "@xwiki/platform-editors-blocknote-react";

const container: Container = new Container();
container.bind("Container").toConstantValue(container);
container.bind("Logger").to(DefaultLogger).inSingletonScope();

new DocumentXWikiComponentList(container);

new ModelReferenceComponentList(container);
new ModelReferenceXWikiComponentList(container);

DefaultResourceReferenceParser.bind(container);

new ModelRemoteURLComponentList(container);
new ModelRemoteURLXWikiComponentList(container);

new AuthenticationComponentList(container);
new AuthenticationXWikiComponentList(container);

DefaultSkinManager.bind(container);

new BackendComponentList(container);
new BackendXWikiComponentList(container);
new DefaultAttachmentsComponentInit(container);

new CollaborationComponentList(container);
new XWikiCollaborationComponentList(container);
new LinkSuggestComponentList(container);
new LinkSuggestXWikiComponentList(container);
new LinkTypeComponentInit(container);
new LinkTypeDefaultComponentInit(container);
new LinkTypeUIComponentInit(container);
new UserSuggestXWikiComponentList(container);

// The generic editing features of the BlockNote editor, then the block types and text styles of the content converted
// by the XWiki rendering, with the keys of the metadata it keeps in the content (so that their pasted values are
// filtered rather than dropped).
new BlockNoteReactComponentInit(container);
container
  .bind<EditorFeature>(editorFeatureName)
  .toConstantValue(xwikiRenderingFeature);
container
  .bind<EditorFeature>(editorFeatureName)
  .toConstantValue(officeImportFeature);
XWIKI_METADATA_KEYS.forEach((key) =>
  container.bind<BlockMetadataKey>(blockMetadataKeyName).toConstantValue(key),
);

// The XWiki rendering produces macro calls whose parameters and content can hold other macro calls.
XWikiBlockNoteIterator.bind(container);
XWikiBlockNoteProcessor.bind(container);

XWikiFileUploader.bind(container);
DefaultImageEditor.bind(container);
DefaultImageMetadataHandler.bind(container);
DefaultLinkMetadataHandler.bind(container);
DefaultMacroWizard.bind(container);
DefaultMacroEditor.bind(container);
DefaultMentionFactory.bind(container);
XWikiOfficeImporter.bind(container);
XWikiMacroRenderer.bind(container);

MinimalApp.bind(container);

new MarkdownSyntaxConfig(container);
new XWikiSyntaxConfig(container);
new MinimalSyntaxConfig(container);

export { container };
