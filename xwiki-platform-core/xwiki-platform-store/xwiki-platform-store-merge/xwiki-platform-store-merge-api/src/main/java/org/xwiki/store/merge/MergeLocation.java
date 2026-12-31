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

import org.xwiki.model.reference.EntityReference;
import org.xwiki.stability.Unstable;

/**
 * Identifies the part of a document that is merged.
 *
 * @param part the part of the document
 * @param reference the entity that is merged inside that part (e.g. an object or an object property), or {@code null}
 *            when the part is merged as a whole (e.g. the content)
 * @version $Id$
 * @since 19.0.0RC1
 */
@Unstable
public record MergeLocation(MergeDocumentResult.DocumentPart part, EntityReference reference)
{
    /**
     * @param part the part of the document that is merged as a whole
     */
    public MergeLocation(MergeDocumentResult.DocumentPart part)
    {
        this(part, null);
    }
}
