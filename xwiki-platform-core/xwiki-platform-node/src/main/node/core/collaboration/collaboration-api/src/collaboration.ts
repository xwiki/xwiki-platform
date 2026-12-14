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
import type { Collaborator } from "./collaborator";
import type { ConnectionStatus } from "./connectionStatus";
import type { Saver } from "@xwiki/platform-autosave-api";
import type { Ref } from "vue";
import type { Doc } from "yjs";

/**
 * A problem with the collaboration session that the user should be warned about:
 *
 * - `sessionReplaced`: the collaboration session was replaced, while we were disconnected, by a new session that doesn't
 *   share its history with ours (e.g. all the other participants left and someone started a new session from the saved
 *   document). The synchronization is stopped, in order to avoid duplicating the content, so the local changes are kept
 *   but not shared anymore.
 * - `scriptAuthorTokenRejected`: the collaboration server rejected the token, held by the collaboration provider, that
 *   names who contributed to the edited content. The synchronization is stopped, so the local changes are kept but not
 *   shared anymore.
 *
 * @since 18.9.0
 * @beta
 */
type CollaborationWarning = "sessionReplaced" | "scriptAuthorTokenRejected";

/**
 * Holds information about a collaboration session.
 *
 * @since 18.4.0RC1
 * @beta
 */
type Collaboration = {
  /**
   * The token, issued by the collaboration server, that names the user with the least script rights among those who
   * contributed to the content edited in this session. It must be sent to the server where the content is saved (or
   * rendered) along with the content, so that the server doesn't execute the scripts added by the other collaborators
   * with the rights of the current user. The token is reactive: its value is undefined until the server issues the
   * first token, and it is updated when the server issues a new one. Undefined when the collaboration provider doesn't
   * issue tokens.
   *
   * @since 19.0.0RC1
   * @since 18.10.1
   */
  token?: Ref<string | undefined>;

  /**
   * Specifies whether the current user is connected, connecting or disconnected from this collaboration. The connection
   * status is reactive and will be updated when the connection status changes. Note that the collaboration provider
   * will automatically try to reconnect when the connection is lost.
   */
  connectionStatus: Ref<ConnectionStatus>;

  /**
   * The list of users that have joined this collaboration. The list is reactive and will be updated when users join or
   * leave the collaboration.
   */
  collaborators: Ref<Collaborator[]>;

  /**
   * The problems the user should be warned about. The list is reactive and will be updated when problems occur or are
   * resolved. Undefined when the collaboration provider doesn't report any problems.
   *
   * @since 18.9.0
   */
  warnings?: Ref<CollaborationWarning[]>;

  /**
   * Information on how the current user has presented itself to the other collaborators. This information doesn't
   * change during the collaboration session.
   */
  collaborator: Collaborator;

  /**
   * The collaboration provider used to synchronize the shared document between the collaborators (e.g. hocuspocus,
   * y-websocket).
   */
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  provider: any;

  /**
   * The shared Yjs document that is synchronized by the collaboration provider between the collaborators.
   */
  doc: Doc;

  /**
   * The auto-saver shared by every editor taking part in this collaboration session. Building one requires knowing
   * how the edited content is saved, which the collaboration manager has no way of telling, so the first editor
   * that joins creates it and the manager only stops it when the session is left.
   */
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  saver?: Saver<any>;
};

export type { Collaboration, CollaborationWarning };
