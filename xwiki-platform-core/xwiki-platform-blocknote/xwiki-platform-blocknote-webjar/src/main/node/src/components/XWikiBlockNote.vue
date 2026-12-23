<!--
  See the NOTICE file distributed with this work for additional
  information regarding copyright ownership.

  This is free software; you can redistribute it and/or modify it
  under the terms of the GNU Lesser General Public License as
  published by the Free Software Foundation; either version 2.1 of
  the License, or (at your option) any later version.

  This software is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
  Lesser General Public License for more details.

  You should have received a copy of the GNU Lesser General Public
  License along with this software; if not, write to the Free
  Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
  02110-1301 USA, or see the FSF site: http://www.fsf.org.
-->
<template>
  <div class="xwiki-blocknote" v-if="!isLoading">
    <!-- Shown in place of the editor when it fails, e.g. when the content uses something the editor doesn't support. -->
    <div v-if="failed" class="box errormessage" role="alert">
      {{ failureMessage }}
    </div>
    <!-- Wraps the form fields that macros output in the edited content, so that they are disabled when the form is
      submitted and skipped when looking for the fields of the edit form. -->
    <fieldset v-else class="xwiki-blocknote-content xwiki-form-ignore">
      <suspense>
        <BlocknoteEditor
          v-if="editorContent && editorOptions"
          ref="editor"
          :options="editorOptions"
          :content="editorContent"
          @instant-change="dirty = true"
          @debounced-change="updateValue"
          @local-instant-change="onLocalInstantChange"
          @error="onEditorError"
        ></BlocknoteEditor>
      </suspense>
    </fieldset>
    <input
      v-if="name"
      ref="valueInput"
      type="hidden"
      :name
      :value
      :form
      :disabled="submitDisabled"
    />
    <input
      v-if="name"
      type="hidden"
      name="RequiresConversion"
      :value="name"
      :form
      :disabled="submitDisabled"
    />
    <input
      v-if="name"
      type="hidden"
      :name="name + '_inputSyntax'"
      :value="BLOCKNOTE_SYNTAX"
      :form
      :disabled="submitDisabled"
    />
    <input
      v-if="name"
      type="hidden"
      :name="name + '_outputSyntax'"
      :value="outputSyntax"
      :form
      :disabled="submitDisabled"
    />
    <!-- Tells the server who contributed to the content edited in realtime, so that it doesn't save it with the rights
      of the current user if some of the collaborators have less rights. -->
    <input
      v-if="collaboration?.token?.value"
      type="hidden"
      name="collaboration"
      :value="collaboration.token.value"
      :form
      :disabled="submitDisabled"
    />
    <!-- The files uploaded to the temporary store, which the save request attaches to the edited document. -->
    <input
      v-for="fileName in temporaryAttachments"
      :key="fileName"
      type="hidden"
      name="uploadedFiles"
      :value="fileName"
      :form
      :disabled="submitDisabled"
    />
  </div>
</template>

<script setup lang="ts">
import { temporaryUploadsName } from "../services/attachments/temporaryUploads";
import { BLOCKNOTE_SYNTAX } from "../services/blocknote/syntax";
import { collaborationManagerProviderName } from "@xwiki/platform-collaboration-api";
import { joinFormCollaboration } from "@xwiki/platform-collaboration-xwiki";
import { XWikiDocument } from "@xwiki/platform-document-xwiki";
import { BlocknoteEditor } from "@xwiki/platform-editors-blocknote-headless";
import {
  blockNoteProcessorName,
  fileUploadListenerName,
} from "@xwiki/platform-editors-blocknote-react";
import { toCristalEntityReference } from "@xwiki/platform-model-xwiki";
import { EntityType, Model } from "@xwiki/platform-xwiki-model-api";
import { Container } from "inversify";
import {
  computed,
  inject,
  onBeforeMount,
  onUnmounted,
  ref,
  shallowRef,
  useTemplateRef,
  watch,
} from "vue";
import type { Logic } from "../services/Logic";
import type { TemporaryUploads } from "../services/attachments/temporaryUploads";
import type { CristalApp } from "@xwiki/platform-api";
import type {
  Collaboration,
  CollaborationManagerProvider,
} from "@xwiki/platform-collaboration-api";
import type { FormCollaboration } from "@xwiki/platform-collaboration-xwiki";
import type { HeadlessEditorOptions } from "@xwiki/platform-editors-blocknote-headless";
import type {
  BlockNoteDocument,
  BlockNoteProcessor,
  BlockType,
  EditorLanguage,
  FileUploadListener,
} from "@xwiki/platform-editors-blocknote-react";
import type { DocumentReference } from "@xwiki/platform-model-api";
import type { XWikiMeta } from "@xwiki/platform-xwiki-utils";
import type { Ref } from "vue";

//
// Injected
//
const container = inject<Container>("container")!;
const logic = inject<Logic>("logic")!;
const blockNoteProcessor: BlockNoteProcessor = container.get(
  blockNoteProcessorName,
  {
    name: "XWiki",
  },
);
const xwikiMeta: XWikiMeta = container.get("XWikiMeta");

//
// Props
//
const {
  name = undefined,
  initialValue = "",
  form = undefined,
  disabled = false,
  uploadDisabled = false,
  outputSyntax = "xwiki/2.1",
  collaborationURL = undefined,
  documentReference = Model.serialize(XWiki.currentDocument.documentReference),
  locale,
  startupFocus = undefined,
  restricted = false,
} = defineProps<{
  // The key used to submit the edited content.
  name?: string;

  // The initial content when the editor is created.
  initialValue?: string;

  // The ID of the form this editor is associated with.
  form?: string;

  // Prevent the edited content and the conversion metadata from being submitted.
  disabled?: boolean;

  // Prevent the user from attaching files to the edited document, set when the edited content is restricted and the
  // user doesn't have edit right on the source document (e.g. when commenting a page they can't edit).
  uploadDisabled?: boolean;

  // The syntax of the edited content, as expected by the back-end storage.
  outputSyntax?: string;

  // The URL of the collaboration server used for real-time editing. If not specified, real-time editing is disabled.
  collaborationURL?: string;

  // The reference of the XWiki document whose field is being edited using BlockNote. This is required for real-time
  // collaboration in order to join the corresponding collaboration session. It is also used to contextualize some of
  // the editor features.
  documentReference?: string;

  /**
   * The locale to use for the editor UI, and also the locale of the edited content, in case the provided document
   * reference doesn't specify a locale.
   */
  locale?: string;

  // Whether to focus the editor when it's created. It's a string when it comes from an HTML attribute.
  startupFocus?: boolean | string;

  // Whether the edited content is executed in a restricted context (e.g. a comment), where some macros are not
  // executed. It's a string when it comes from an HTML attribute.
  restricted?: boolean | string;
}>();

const actualLocale = locale || xwikiMeta.locale;
const sourceDocumentReference =
  Model.resolve(documentReference, EntityType.DOCUMENT) ?? undefined;

//
// Data
//
const value = ref(initialValue);
const dirty = ref(false);
const isLoading = ref(true);
// Whether the editor failed (e.g. it couldn't load the content), in which case the edited content is unknown and must
// not be saved.
const failed = ref(false);
const failureMessage = ref("");
// Nothing is submitted when the editor failed, so that the save keeps the content of the edited field as it is.
const submitDisabled = computed(() => disabled || failed.value);

let blockNoteDocument: BlockNoteDocument | undefined;

// This is passed to the BlockNote editor component.
const editorContent = ref();

// The configuration of the BlockNote editor instance, set once the editor is ready to be created (e.g. once the
// realtime collaboration session is joined). Shallow on purpose: the collaboration session it holds must stay raw.
const editorOptions = shallowRef<HeadlessEditorOptions>();

const defaultLabel = "Editor";

// The files uploaded to the temporary store, submitted with the edit form so that the save attaches them.
const temporaryAttachments: Ref<Set<string>> = ref(new Set<string>());

// The services specific to this editor instance are bound in a child of the shared container.
const editorContainer = new Container({ parent: container });
// The files uploaded to the temporary store, which the save request has to ask for.
editorContainer.bind<TemporaryUploads>(temporaryUploadsName).toConstantValue({
  add: (fileName) => {
    temporaryAttachments.value.add(fileName);
  },
});
// Tell the user about the files that can't be uploaded (the editor logs the error itself).
editorContainer
  .bind<FileUploadListener>(fileUploadListenerName)
  .toConstantValue({
    onUploadFailed: async (_instance, file) => {
      try {
        const message = await translate("upload.failed", undefined, file.name);
        XWiki.widgets.Notification.show(message, "error");
      } catch (notificationError) {
        // Nobody awaits this callback, so an error here would go unhandled.
        console.error("Failed to notify the user.", notificationError);
      }
    },
  });

// This is passed to the BlockNote editor component.
// Shallow on purpose: a normal ref would hide the refs inside, leaving connectionStatus.value undefined.
const collaboration = shallowRef<Collaboration | undefined>(undefined);
// Set as soon as we start joining, so that we can leave even if the editor is unmounted before the join completes.
let formCollaboration: Promise<FormCollaboration> | undefined;
// Set once the join completes, together with the collaboration passed to the BlockNote editor component.
let joinedCollaboration: FormCollaboration | undefined;

onBeforeMount(async () => {
  blockNoteDocument = blockNoteProcessor.load(initialValue);
  editorContent.value = blockNoteDocument.content;

  const label = await translate("editor.label", defaultLabel);

  if (collaborationURL && documentReference) {
    try {
      await joinCollaborationSession();
    } catch (error) {
      // Joining doesn't wait for the connection to the collaboration server (we can join disconnected) so this happens
      // only if the collaboration session can't be created at all. Let the user edit (without realtime) nevertheless.
      console.error(
        "Failed to join the realtime collaboration session. Editing without realtime collaboration.",
        error,
      );
    }
  }

  editorOptions.value = createEditorOptions(label);
  isLoading.value = false;
});

/**
 * @param label - the accessible label of the editor
 * @returns the configuration of the BlockNote editor instance
 */
function createEditorOptions(label: string): HeadlessEditorOptions {
  return {
    // The Inversify container used by the editor to get the services and components it needs.
    serviceContainer: editorContainer,
    // The name of the BlockNote field. It tells apart the BlockNote fields of the same form, and identifies the content
    // they edit within the realtime collaboration session.
    name,
    // The images and the links are saved relative to the edited document, so that they keep working when the edited
    // document is renamed or copied. The pasted and dropped files are attached to it. The macro calls are rendered for
    // the edited document translation.
    sourceDocumentReference: getEditorSourceDocumentReference(),
    // The syntax of the edited content, which is normally the syntax of the source document. The editor offers only
    // what this syntax supports, so that the edited content can be saved without losing anything.
    syntax: outputSyntax,
    // The macro calls are rendered like when the edited content is viewed.
    restricted: restricted === true || restricted === "true",
    // Translate the editor UI (menus, toolbars, placeholders) in the same language as the rest of the page.
    lang: (actualLocale || "en") as EditorLanguage,
    // The accessible name of the editing area, announced by the screen readers to tell which field is being edited.
    label,
    // Put the caret at the start of the content when the editor is focused on creation.
    autofocus: startupFocus === true || startupFocus === "true",
    appearance: {
      // BlockNote follows by default the light or dark color scheme preferred by the user (as set in the operating
      // system or the browser), but the editor UI has to match the XWiki skin, which doesn't follow that preference.
      theme: "light",
      // We want the edited content to be styled using the XWiki skin / color theme as much as possible, in order to
      // have consistency between edit and view modes.
      contentStyles: "host",
    },
    collaboration: collaboration.value,
    // Whether the user can attach files to the edited document (by pasting or dropping them, or with the upload
    // actions).
    upload: !uploadDisabled,
    features: {
      codeBlocks: {
        // Style the code blocks like the code macro output in view mode.
        className: "box code",
      },
      links: {
        // Path and UNC path links are rarely created from the editor, so the link modal doesn't offer them for new
        // links, to keep the link type selector short. Existing path and UNC path links are still edited with their
        // own link type.
        excludedTargetTypes: ["path", "unc"],
      },
      macros: {
        // The output of the macro calls, extracted from the loaded content, kept outside the edited content (which is
        // shared with the other users when editing in realtime) because it was rendered for the current user.
        outputs: blockNoteDocument!.macroOutputs,
      },
    },
  };
}

/**
 * Join the realtime collaboration session for the edited XWiki document, using the collaboration server URL.
 */
async function joinCollaborationSession(): Promise<void> {
  const cristalApp = container.get<CristalApp>("CristalApp");
  cristalApp.getWikiConfig().realtimeURL = collaborationURL;

  // Resolved before joining the collaboration session, so that starting the auto-save doesn't have to wait for it.
  const autoSaveVersionSummary = await translate("autoSaveSummary");
  formCollaboration = joinFormCollaboration({
    collaborationManager: container
      .get<CollaborationManagerProvider>(collaborationManagerProviderName)
      .get(),
    // The collaboration session is identified by the reference and the locale of the edited document.
    document: getSourceDocument(),
    formId: form,
    autoSaveVersionSummary,
  });
  joinedCollaboration = await formCollaboration;
  collaboration.value = joinedCollaboration.collaboration;
}

/**
 * @returns the reference of the edited document translation, as expected by the BlockNote editor
 */
function getEditorSourceDocumentReference(): DocumentReference | undefined {
  const reference = toCristalEntityReference(sourceDocumentReference) as
    | DocumentReference
    | undefined;
  if (reference) {
    reference.locale = actualLocale;
  }
  return reference;
}

onUnmounted(async () => {
  // The realtime toolbar is removed and the auto-saver is stopped when the last editor leaves the session.
  try {
    (await formCollaboration)?.leave();
  } catch (error) {
    console.debug("Failed to join the collaboration session.", error);
  }
});

/**
 * Called when the editor fails, e.g. when the content uses something the editor doesn't support. The editor is removed,
 * and its content must not be saved, neither by the auto-save nor when the user saves.
 *
 * @param error - the error that stopped the editor
 */
async function onEditorError(error: unknown): Promise<void> {
  console.error("The editor failed. The edited content won't be saved.", error);
  failed.value = true;
  dirty.value = false;
  // The auto-saver is stopped when the last editor leaves the realtime collaboration session.
  try {
    (await formCollaboration)?.leave();
  } catch (leaveError) {
    console.debug("Failed to leave the collaboration session.", leaveError);
  }
  failureMessage.value = await translate(
    "load.failed",
    "The content can't be edited with this editor because it uses something the editor doesn't support yet.",
  );
}

/**
 * Tell the auto-saver that the local user changed the content. The editor reports only the local changes here, so
 * neither the initial content load nor the updates received from the other collaborators are counted.
 */
function onLocalInstantChange(): void {
  collaboration.value?.saver?.contentModifiedLocally();
}

/**
 * @param key - the translation key, without the prefix the localization module adds back
 * @param fallback - what to return when the key has no translation
 * @param params - the parameters of the translation message
 * @returns the translated message
 */
async function translate(
  key: string,
  fallback?: string,
  ...params: unknown[]
): Promise<string> {
  const fullKey = `blocknote.${key}`;
  const translation = await logic.translate(fullKey, ...params);
  // vue-i18n echoes the key back when it has no translation for it.
  return translation === fullKey ? (fallback ?? translation) : translation;
}

/**
 * @returns the source document (holding the edited content), which the auto-saver keeps up to date with the versions the other clients
 *   create, so that the next save doesn't run into a merge conflict
 */
function getSourceDocument(): XWikiDocument {
  if (
    Model.serialize(xwikiMeta.documentReference) === documentReference &&
    actualLocale === xwikiMeta.locale
  ) {
    // The page displays the very document we're editing, so use the factory that also keeps the page meta data and
    // the hidden fields of the edit form in sync after each save.
    return XWikiDocument.currentDocument(xwikiMeta);
  }
  return new XWikiDocument({
    documentReference: sourceDocumentReference,
    language: actualLocale,
  });
}

//
// Computed
//
const valueInput = useTemplateRef<HTMLInputElement>("valueInput");
const editorInstance =
  useTemplateRef<InstanceType<typeof BlocknoteEditor>>("editor");
// Start the auto-save (and show the realtime toolbar) only once the editor is there, because the first client joining
// a session loads the initial content into the shared document, and that is a local Yjs change: counting it would
// make the session dirty and trigger an auto-save before anyone typed anything.
watch(editorInstance, (editor) => {
  if (editor) {
    // The auto-saver belongs to the collaboration session, shared by every editor taking part in it, so only the first
    // editor to get here starts it.
    joinedCollaboration?.startAutoSave();
  }
});

//
// Methods
//
// eslint-disable-next-line max-statements
function updateValue(editorContent?: BlockType[]): string {
  if (!dirty.value || failed.value) {
    // The value is already up-to-date, or the editor failed and the initial value is kept.
    return value.value;
  }

  const instantUpdate = !editorContent;
  editorContent = editorContent || editorInstance.value?.getContent();
  if (!editorContent) {
    throw new Error("Could not get the editor content.");
  }

  blockNoteDocument!.content = editorContent;
  const newValue = blockNoteProcessor.save(blockNoteDocument!);

  value.value = newValue;
  dirty.value = false;

  if (instantUpdate) {
    // Update the value input immediately. This is important for instance when the form containing the BlockNote
    // editor is submitted. Alternatively, we have to delay the form submission until the next tick when Vue will
    // have updated the value input, but that is more complex.
    valueInput.value!.value = newValue;
  }

  return newValue;
}

defineExpose({
  updateValue,
});
</script>

<style>
/* The field set around the editor has no layout. */
.xwiki-blocknote-content {
  display: contents;
}

.xwiki-blocknote {
  .bn-container {
    --bn-font-family: unset;
    --mantine-font-size-md: inherit;
    --mantine-font-size-xs: 80%;
  }

  .bn-editor {
    --bn-colors-editor-text: unset;
    --bn-colors-editor-background: unset;
    /* Overwrite the inline padding coming from BlockNote. Note that we don't set it to 0 because it leads to a
      horizontal scrollbar in Firefox. */
    padding-inline: 0 1px;

    h5 {
      font-size: unset; /* --font-size-h5 */
    }

    h6 {
      font-size: 13px; /* --font-size-h6 */
    }

    [data-content-type="bulletListItem"] > p.bn-inline-content,
    [data-content-type="numberedListItem"] > p.bn-inline-content {
      margin: 0;
    }

    .bn-block-content[data-content-type="codeBlock"] {
      /* The code block is styled by the XWiki skin, like the code macro output in view mode, through the CSS classes
        added to its pre element (see features.codeBlocks.className). */
      background: transparent;
      border-radius: 0;

      /* Use the same spacing as the code macro output in view mode. */
      > pre {
        padding: 19px; /* .well */
        margin: 0 0 20px; /* @line-height-computed */
      }

      /* The XWiki skin styles select elements as form fields, but the language selector should look like plain
        text. */
      > div > select {
        width: auto;
        height: auto;
        padding: 0;
        border: 0 none;
        border-radius: 0;
        background: transparent;
        box-shadow: none;
        font-size: 0.8em;
        /* Display the language selector in the top padding of the code block, aligned with the code. */
        line-height: 1;
        top: 4px;
        left: 20px; /* border width + padding */

        &:focus {
          box-shadow: none;
        }
      }
    }

    [data-content-type="table"] {
      table {
        margin-bottom: 0;
      }

      th,
      td {
        border: 0 none;
        border-top: 1px solid var(--table-border-color);
        padding: 8px 10px; /* @table-cell-padding */

        > p {
          margin-bottom: 0;
        }
      }
    }
  }

  /* Overwrite styles coming from XWiki */
  .bn-editor ~ * .container {
    width: auto;
    padding: 0;
    margin: 0;
  }

  .bn-toolbar {
    button,
    select {
      --ai-size: 30px !important;
    }
  }

  .bn-block-outer {
    line-height: unset;
  }

  .bn-block-content {
    padding: 0;
  }

  .link-editor label {
    line-height: 34px; /* @input-height-base */
    margin-bottom: 0;
  }
}

/**
 * Standalone edit mode
 */

/* There's no border around the content editor so we need to show the top border of the action toolbar. */
form#edit .bottom-editor > .sticky-buttons {
  border-top: var(--border-width) solid var(--input-border);
  border-top-left-radius: var(--border-radius-base);
  border-top-right-radius: var(--border-radius-base);
}

/* There's no border around the content editor so we need to leave some space before the action toolbar. */
#xwikieditcontent > .xwiki-blocknote-wrapper {
  margin-bottom: calc(var(--grid-gutter-width) / 2);
}

/**
 * In-place edit mode
 */

/* The editor is created inside #xwikicontent, which the skin makes a scroll container in order to handle wide content
  in view mode. The floating UI of the editor (e.g. the slash menu) is positioned and clipped based on its scroll
  containers, so on a page with little content it would be squeezed to the small height of #xwikicontent. */
#xwikicontent.xwiki-blocknote-wrapper {
  overflow: visible;
}
</style>
