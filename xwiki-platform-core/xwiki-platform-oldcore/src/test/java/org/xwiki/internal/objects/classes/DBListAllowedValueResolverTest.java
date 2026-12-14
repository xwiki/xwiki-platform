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
package org.xwiki.internal.objects.classes;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

import jakarta.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryBuilder;
import org.xwiki.query.QueryFilter;
import org.xwiki.query.QueryParameter;
import org.xwiki.security.SecurityConfiguration;
import org.xwiki.security.authorization.AuthorExecutor;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.classes.DBListClass;
import com.xpn.xwiki.objects.classes.ListItem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DBListAllowedValueResolver}.
 *
 * @version $Id$
 */
@ComponentTest
class DBListAllowedValueResolverTest
{
    private static final DocumentReference CLASS_REFERENCE = new DocumentReference("wiki", "Space", "MyClass");

    private static final DocumentReference AUTHOR_REFERENCE = new DocumentReference("wiki", "XWiki", "Alice");

    @InjectMockComponents
    private DBListAllowedValueResolver resolver;

    @MockComponent
    private QueryBuilder<DBListClass> allowedValuesQueryBuilder;

    @MockComponent
    @Named("text")
    private QueryFilter textFilter;

    @MockComponent
    private AuthorExecutor authorExecutor;

    @MockComponent
    private SecurityConfiguration securityConfiguration;

    private final DBListClass dbListClass = new DBListClass();

    private final Query query = mock();

    private final QueryParameter queryParameter = mock();

    @BeforeEach
    void beforeEach() throws Exception
    {
        XWikiDocument classDocument = mock();
        when(classDocument.getAuthorReference()).thenReturn(AUTHOR_REFERENCE);
        this.dbListClass.setOwnerDocument(classDocument);
        this.dbListClass.setDocumentReference(CLASS_REFERENCE);

        when(this.authorExecutor.call(any(), eq(AUTHOR_REFERENCE), eq(CLASS_REFERENCE)))
            .then(invocation -> invocation.<Callable<?>>getArgument(0).call());
        when(this.allowedValuesQueryBuilder.build(this.dbListClass)).thenReturn(this.query);
        when(this.query.bindValue("text")).thenReturn(this.queryParameter);
        when(this.securityConfiguration.getQueryItemsLimit()).thenReturn(100);
    }

    @Test
    void resolveItemExactMatch() throws Exception
    {
        // The text filter also matches the label and ignores the case.
        when(this.query.execute()).thenReturn(List.of(new Object[] { "Red", "Dark red" },
            new Object[] { "blue", "red" }, new Object[] { "red", "Red" }, new Object[] { "redish", "Pink" }));

        assertItem("red", "Red", this.resolver.resolveItem(this.dbListClass, "red"));
        verify(this.query).addFilter(this.textFilter);
        verify(this.queryParameter).literal("red");
        verify(this.query).setLimit(100);
    }

    @ParameterizedTest
    @CsvSource({
        ", Alpha",
        "none, Alpha",
        "id, Alpha",
        "value, Gamma"
    })
    void resolveItemWithSeveralRows(String sort, String expectedLabel) throws Exception
    {
        if (sort != null) {
            this.dbListClass.setSort(sort);
        }
        // Same order as the allowed values query of a property using the document title as label, which returns one
        // row per document translation. Like DBListClass#getMap, the last item wins, after sorting the labels
        // case-insensitively when the property is sorted by value.
        when(this.query.execute()).thenReturn(List.of(new Object[] { "red", "Gamma" },
            new Object[] { "red", "beta" }, new Object[] { "red", "Alpha" }));

        assertItem("red", expectedLabel, this.resolver.resolveItem(this.dbListClass, "red"));
    }

    @Test
    void resolveItemSingleColumn() throws Exception
    {
        when(this.securityConfiguration.getQueryItemsLimit()).thenReturn(-1);
        when(this.query.execute()).thenReturn(List.of("RED", "red"));

        assertItem("red", "red", this.resolver.resolveItem(this.dbListClass, "red"));
        verify(this.query).addFilter(this.textFilter);
        verify(this.query, never()).setLimit(anyInt());
    }

    @Test
    void resolveItemNonStringValue() throws Exception
    {
        when(this.query.execute()).thenReturn(Collections.singletonList(new Object[] { 42L, "Answer" }));

        assertItem("42", "Answer", this.resolver.resolveItem(this.dbListClass, "42"));
    }

    @Test
    void resolveItemMissingValue() throws Exception
    {
        when(this.query.execute()).thenReturn(List.of(new Object[] { "other", "red" }, new Object[] { null, null }));

        assertNull(this.resolver.resolveItem(this.dbListClass, "red"));
    }

    @Test
    void resolveItemEmptyValue() throws Exception
    {
        assertNull(this.resolver.resolveItem(this.dbListClass, ""));
        assertNull(this.resolver.resolveItem(this.dbListClass, null));

        verifyNoInteractions(this.allowedValuesQueryBuilder);
    }

    private static void assertItem(String expectedId, String expectedLabel, ListItem item)
    {
        assertEquals(expectedId, item.getId());
        assertEquals(expectedLabel, item.getValue());
    }
}
