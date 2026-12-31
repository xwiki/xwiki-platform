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

/**
 * Identifies, in the whole cluster, an operation modifying the installed extensions. Keys are totally ordered, and
 * every member of the cluster agrees on that order, which is what decides who goes first when several members want to
 * modify extensions.
 *
 * @param clock the value of the logical clock of the member when the operation was created
 * @param memberId the identifier of the member of the cluster in charge of the operation
 * @version $Id$
 * @since 19.0.0RC1
 */
public record ClusterJobKey(long clock, String memberId) implements Comparable<ClusterJobKey>, Serializable
{
    @Override
    public int compareTo(ClusterJobKey other)
    {
        int result = Long.compare(this.clock, other.clock);

        return result == 0 ? this.memberId.compareTo(other.memberId) : result;
    }
}
