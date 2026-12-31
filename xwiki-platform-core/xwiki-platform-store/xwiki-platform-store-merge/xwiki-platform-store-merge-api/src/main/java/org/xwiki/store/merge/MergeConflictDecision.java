/*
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
package org.xwiki.store.merge;

import java.util.List;

import org.xwiki.diff.ConflictDecision.DecisionType;
import org.xwiki.stability.Unstable;

/**
 * The decision taken to solve a {@link MergeConflict}.
 *
 * @param conflict the conflict to solve
 * @param type the version to use
 * @param custom the elements to use when the type is {@link DecisionType#CUSTOM}, {@code null} otherwise. It's supported
 *            only for the conflicts that have a {@link MergeConflict#getDetail() detail}.
 * @version $Id$
 * @since 19.0.0RC1
 */
@Unstable
public record MergeConflictDecision(MergeConflict<?> conflict, DecisionType type, List<?> custom)
{
}
