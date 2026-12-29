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
package org.xwiki.search.solr.internal.job;

import java.util.Comparator;
import java.util.NoSuchElementException;

import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;

/**
 * Compares the list of document references from two document iterators.
 * 
 * @version $Id$
 * @since 5.4.5
 */
public class DiffDocumentIterator extends AbstractDocumentIterator<DiffDocumentIterator.Action>
{
    /**
     * The action that must be taken in order to move from the previous version to the next version.
     */
    public enum Action
    {
        /**
         * This document hasn't changed so you can skip it.
         */
        SKIP,

        /**
         * This document is new so you must add it.
         */
        ADD,

        /**
         * This document doesn't exist anymore so you must delete it.
         */
        DELETE,

        /**
         * This document has been modified so you must update it.
         */
        UPDATE
    }

    /**
     * The document iterator that corresponds to the previous state (the store that needs to be updated).
     */
    private final DocumentIterator<DocumentIteratorEntry> previous;

    /**
     * The document iterator that corresponds to the next state (the store that is used as a reference point).
     */
    private final DocumentIterator<DocumentIteratorEntry> next;

    /**
     * Used to compare document references.
     */
    private final Comparator<DocumentIteratorEntry> entryComparator = getComparator();

    /**
     * The entry taken from the {@link #previous} iterator and not handled yet, {@code null} if there is none.
     */
    private Pair<DocumentReference, DocumentIteratorEntry> previousEntry;

    /**
     * The entry taken from the {@link #next} iterator and not handled yet, {@code null} if there is none.
     */
    private Pair<DocumentReference, DocumentIteratorEntry> nextEntry;

    /**
     * Initializes this iterator with the two iterators to compare.
     * 
     * @param previous the document iterator that corresponds to the previous state (the store that needs to be updated)
     * @param next the document iterator that corresponds to the next state (the store that is used as a reference
     *            point)
     */
    public DiffDocumentIterator(DocumentIterator<DocumentIteratorEntry> previous,
        DocumentIterator<DocumentIteratorEntry> next)
    {
        this.previous = previous;
        this.next = next;
    }

    @Override
    public void setRootReference(EntityReference rootReference)
    {
        previous.setRootReference(rootReference);
        next.setRootReference(rootReference);
    }

    @Override
    public boolean hasNext()
    {
        return previousEntry != null || nextEntry != null || previous.hasNext() || next.hasNext();
    }

    @Override
    public Pair<DocumentReference, Action> next()
    {
        fetchEntries();

        int diff = compareEntries();
        DocumentReference documentReference;
        Action action;
        if (diff == 0) {
            documentReference = nextEntry.getKey();
            action = isUpToDate() ? Action.SKIP : Action.UPDATE;
        } else if (diff > 0) {
            documentReference = nextEntry.getKey();
            action = Action.ADD;
        } else {
            documentReference = previousEntry.getKey();
            action = Action.DELETE;
        }

        // Forget only what was handled: the other entry still has to be compared with what follows.
        if (diff >= 0) {
            nextEntry = null;
        }
        if (diff <= 0) {
            previousEntry = null;
        }

        // Nothing can be done with a document which does not have a valid reference.
        return new ImmutablePair<>(documentReference, documentReference != null ? action : Action.SKIP);
    }

    private boolean isUpToDate()
    {
        // Compare the document version. An entry without a valid reference always needs to be replaced.
        return previousEntry.getKey() != null && nextEntry.getValue().equals(previousEntry.getValue());
    }

    private void fetchEntries()
    {
        if (previousEntry == null && previous.hasNext()) {
            previousEntry = previous.next();
        }
        if (nextEntry == null && next.hasNext()) {
            nextEntry = next.next();
        }
    }

    /**
     * @return a negative value if only {@link #previousEntry} must be handled, a positive value if only
     *         {@link #nextEntry} must be handled, 0 if they are about the same document
     */
    private int compareEntries()
    {
        if (previousEntry == null && nextEntry == null) {
            throw new NoSuchElementException("No more element");
        }

        int diff;
        if (previousEntry == null) {
            diff = 1;
        } else if (nextEntry == null) {
            diff = -1;
        } else {
            diff = entryComparator.compare(previousEntry.getValue(), nextEntry.getValue());
        }

        return diff;
    }

    /**
     * Get the comparator used for comparing document references. This method is public for testing purposes.
     *
     * @return the comparator for comparing document references
     */
    public static Comparator<DocumentIteratorEntry> getComparator()
    {
        return Comparator.comparing(DocumentIteratorEntry::getWiki).thenComparing(DocumentIteratorEntry::getDocId);
    }

    @Override
    public long size()
    {
        return Math.max(previous.size(), next.size());
    }
}
