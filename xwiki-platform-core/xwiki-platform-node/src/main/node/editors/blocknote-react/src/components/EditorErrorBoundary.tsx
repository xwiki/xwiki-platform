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

import { Component } from "react";
import type { ErrorInfo, ReactNode } from "react";

type EditorErrorBoundaryProps = {
  /**
   * Called once, with the error that stopped the editor.
   */
  onError?: (error: unknown) => void;

  children: ReactNode;
};

type EditorErrorBoundaryState = {
  failed: boolean;
};

/**
 * Removes the editor when rendering it fails, e.g. when its content doesn't fit the schema of the editor, instead of
 * leaving an editor whose content is unknown (React renders an empty tree when an error isn't caught), and tells the
 * integration, which must then prevent the edited content from being saved.
 */
class EditorErrorBoundary extends Component<
  EditorErrorBoundaryProps,
  EditorErrorBoundaryState
> {
  override state: EditorErrorBoundaryState = { failed: false };

  static getDerivedStateFromError(): EditorErrorBoundaryState {
    return { failed: true };
  }

  override componentDidCatch(error: unknown, errorInfo: ErrorInfo): void {
    console.error(
      "The editor failed and was removed.",
      error,
      errorInfo.componentStack,
    );
    this.props.onError?.(error);
  }

  override render(): ReactNode {
    return this.state.failed ? null : this.props.children;
  }
}

export { EditorErrorBoundary };
