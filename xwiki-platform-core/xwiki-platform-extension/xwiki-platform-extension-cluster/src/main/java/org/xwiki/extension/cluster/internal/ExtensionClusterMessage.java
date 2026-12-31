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
package org.xwiki.extension.cluster.internal;

import java.io.Serializable;
import java.util.List;

import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.event.ExtensionEvent;
import org.xwiki.job.JobGroupPath;
import org.xwiki.job.Request;

/**
 * The messages exchanged by the members of the cluster to synchronize their installed extensions.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public sealed interface ExtensionClusterMessage extends Serializable
{
    /**
     * @return the operation this message is about
     */
    ClusterJobKey key();

    /**
     * A member asks to all others the right to execute a job.
     *
     * @param key the operation this message is about
     * @version $Id$
     */
    record LockRequest(ClusterJobKey key) implements ExtensionClusterMessage
    {
    }

    /**
     * The answer to a {@link LockRequest}, only meant for the member which sent it.
     *
     * @param key the operation this message is about
     * @param granted true if the member agrees, false if it has its own job to finish first (in which case a
     *     second answer is sent when it's done)
     * @version $Id$
     */
    record LockReply(ClusterJobKey key, boolean granted) implements ExtensionClusterMessage
    {
    }

    /**
     * A member starts modifying extensions.
     *
     * @param key the operation this message is about
     * @param jobType the type of the job
     * @param request the request of the job
     * @param path the group of the job
     * @version $Id$
     */
    record JobStarted(ClusterJobKey key, String jobType, Request request, JobGroupPath path)
        implements ExtensionClusterMessage
    {
    }

    /**
     * A member modified an extension, and the storage is up to date.
     *
     * @param key the operation this message is about
     * @param event the event triggered by the modification
     * @param previousExtensions the extensions which were replaced, in case of an upgrade
     * @version $Id$
     */
    record ExtensionModified(ClusterJobKey key, ExtensionEvent event, List<ExtensionId> previousExtensions)
        implements ExtensionClusterMessage
    {
    }

    /**
     * A member is done modifying extensions.
     *
     * @param key the operation this message is about
     * @version $Id$
     */
    record JobFinished(ClusterJobKey key) implements ExtensionClusterMessage
    {
    }
}
