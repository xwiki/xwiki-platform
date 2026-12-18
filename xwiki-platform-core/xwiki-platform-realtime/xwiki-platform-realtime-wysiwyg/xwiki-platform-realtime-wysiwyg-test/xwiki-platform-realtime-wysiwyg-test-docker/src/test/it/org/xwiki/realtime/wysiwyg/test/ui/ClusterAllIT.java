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
package org.xwiki.realtime.wysiwyg.test.ui;

import org.junit.jupiter.api.Nested;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.XWikiInstances;

/**
 * All UI tests for the CKEditor-based real-time WYSIWYG editor, executed against a cluster of two XWiki instances. The
 * users editing the same page together are connected to different cluster members, which verifies that the real-time
 * sessions are shared by all the cluster members.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.2
 */
@UITest(xwikiInstances = @XWikiInstances(2))
class ClusterAllIT
{
    @Nested
    class NestedRealtimeWYSIWYGEditorIT extends RealtimeWYSIWYGEditorIT
    {
    }
}
