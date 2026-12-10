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
 * The provider event emitted when the room was replaced, while we were disconnected, by a new collaboration session
 * that doesn't share its history with our document. The provider is disconnected and our document is left untouched.
 */
const SESSION_REPLACED_EVENT = "session-replaced";

/**
 * The provider event emitted when the script author token held by the provider changes, with the new token as
 * argument. The token, issued by the server, names the user with the least script rights among those who contributed
 * to the content of the document. It must be sent along with that content when saving or rendering it.
 */
const SCRIPT_AUTHOR_TOKEN_EVENT = "script-author-token";

/**
 * The provider event emitted when the server closed the connection because it rejected the script author token we
 * sent. The provider doesn't reconnect, and our document is left untouched.
 */
const SCRIPT_AUTHOR_TOKEN_REJECTED_EVENT = "script-author-token-rejected";

export {
  SCRIPT_AUTHOR_TOKEN_EVENT,
  SCRIPT_AUTHOR_TOKEN_REJECTED_EVENT,
  SESSION_REPLACED_EVENT,
};
