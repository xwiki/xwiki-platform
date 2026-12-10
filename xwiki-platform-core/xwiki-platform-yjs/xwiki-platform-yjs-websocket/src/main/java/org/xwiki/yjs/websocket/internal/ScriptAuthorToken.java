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
package org.xwiki.yjs.websocket.internal;

import org.xwiki.model.reference.DocumentReference;
import org.xwiki.text.XWikiToStringBuilder;

/**
 * A verified script author token: the collaboration room it was issued for and the script author it names.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
public class ScriptAuthorToken
{
    private final DocumentReference roomReference;

    private final ScriptAuthorChange scriptAuthorChange;

    /**
     * Creates a new verified token.
     *
     * @param roomReference the collaboration room the token was issued for
     * @param scriptAuthorChange the script author named by the token, with its script level and the time the token was
     *            issued
     */
    public ScriptAuthorToken(DocumentReference roomReference, ScriptAuthorChange scriptAuthorChange)
    {
        this.roomReference = roomReference;
        this.scriptAuthorChange = scriptAuthorChange;
    }

    /**
     * @return the collaboration room the token was issued for (the document reference, with the locale)
     */
    public DocumentReference getRoomReference()
    {
        return this.roomReference;
    }

    /**
     * @return the script author named by the token, with its script level and the time the token was issued
     */
    public ScriptAuthorChange getScriptAuthorChange()
    {
        return this.scriptAuthorChange;
    }

    @Override
    public String toString()
    {
        return new XWikiToStringBuilder(this).append("roomReference", this.roomReference)
            .append("scriptAuthorChange", this.scriptAuthorChange).toString();
    }
}
