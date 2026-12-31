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

import java.util.Objects;
import java.util.Optional;

import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.xwiki.diff.Chunk;
import org.xwiki.diff.Conflict;
import org.xwiki.diff.Delta;
import org.xwiki.stability.Unstable;
import org.xwiki.text.XWikiToStringBuilder;

/**
 * A conflict that occurred at a known location of a document during a merge.
 *
 * @param <E> the type of the elements compared to find the conflict
 * @version $Id$
 * @since 19.0.0RC1
 */
@Unstable
public class MergeConflict<E>
{
    /**
     * What is conflicting.
     *
     * @version $Id$
     */
    public enum Type
    {
        /**
         * Some lines of a text.
         */
        LINES,

        /**
         * Some items of a list.
         */
        ITEMS,

        /**
         * A value that cannot be merged partially.
         */
        VALUE,

        /**
         * The existence of an entity, e.g. an object modified on one side and removed on the other side.
         */
        ENTITY
    }

    private final String id;

    private final MergeLocation location;

    private final Type type;

    private final Conflict<E> detail;

    /**
     * Creates a conflict that concerns everything found at the given location.
     *
     * @param location where the conflict occurred
     * @param type what is conflicting
     */
    public MergeConflict(MergeLocation location, Type type)
    {
        this(location, type, null);
    }

    /**
     * @param location where the conflict occurred
     * @param type what is conflicting
     * @param detail the conflicting changes inside the given location, or {@code null} if the conflict concerns
     *            everything found at that location
     */
    public MergeConflict(MergeLocation location, Type type, Conflict<E> detail)
    {
        this.location = Objects.requireNonNull(location);
        this.type = type;
        // The identifier has to be the same each time the same documents are merged, because the decisions are taken on
        // the result of a merge and applied on another one.
        this.id = Integer.toHexString(location.part().name().hashCode())
            + '-' + Integer.toHexString(Objects.toString(location.reference(), "").hashCode())
            + (detail == null ? "" : '-' + detail.getReference());
        this.detail = detail == null ? null : new IdentifiedConflict<>(this.id, detail);
    }

    /**
     * @return the identifier of this conflict, unique among the conflicts of a document
     */
    public String getId()
    {
        return this.id;
    }

    /**
     * @return where the conflict occurred
     */
    public MergeLocation getLocation()
    {
        return this.location;
    }

    /**
     * @return what is conflicting
     */
    public Type getType()
    {
        return this.type;
    }

    /**
     * @return the conflicting changes inside the location, empty if the conflict concerns everything found at that
     *         location. {@link Conflict#getReference()} returns the same value as {@link #getId()}.
     */
    public Optional<Conflict<E>> getDetail()
    {
        return Optional.ofNullable(this.detail);
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj) {
            return true;
        }
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        MergeConflict<?> other = (MergeConflict<?>) obj;
        return new EqualsBuilder()
            .append(this.id, other.id)
            .append(this.location, other.location)
            .append(this.type, other.type)
            .isEquals();
    }

    @Override
    public int hashCode()
    {
        return new HashCodeBuilder(11, 37).append(this.id).append(this.location).append(this.type).toHashCode();
    }

    @Override
    public String toString()
    {
        return new XWikiToStringBuilder(this)
            .append("id", this.id)
            .append("location", this.location)
            .append("type", this.type)
            .toString();
    }

    /**
     * Exposes the identifier of the conflict to the code that only knows the diff API.
     */
    private record IdentifiedConflict<E>(String id, Conflict<E> conflict) implements Conflict<E>
    {
        @Override
        public int getIndex()
        {
            return this.conflict.getIndex();
        }

        @Override
        public Delta<E> getDeltaCurrent()
        {
            return this.conflict.getDeltaCurrent();
        }

        @Override
        public Delta<E> getDeltaNext()
        {
            return this.conflict.getDeltaNext();
        }

        @Override
        public boolean concerns(Delta<E> delta)
        {
            return this.conflict.concerns(delta);
        }

        @Override
        public boolean concerns(Chunk<E> chunk)
        {
            return this.conflict.concerns(chunk);
        }

        @Override
        public String getReference()
        {
            return this.id;
        }
    }
}
