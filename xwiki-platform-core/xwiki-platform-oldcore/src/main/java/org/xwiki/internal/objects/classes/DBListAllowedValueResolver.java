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

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.query.Query;
import org.xwiki.query.QueryBuilder;
import org.xwiki.query.QueryFilter;
import org.xwiki.security.SecurityConfiguration;
import org.xwiki.security.authorization.AuthorExecutor;

import com.xpn.xwiki.objects.classes.DBListClass;
import com.xpn.xwiki.objects.classes.ListItem;

/**
 * Looks up a single allowed value of a Database List property, e.g., to get the label of a stored value. Unlike loading
 * all allowed values, this doesn't depend on the value being among the first results that are returned when the query
 * is limited to the configured {@link SecurityConfiguration#getQueryItemsLimit() query items limit}.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @since 18.4.9
 * @since 17.10.16
 * @since 16.10.20
 */
@Component(roles = DBListAllowedValueResolver.class)
@Singleton
public class DBListAllowedValueResolver
{
    private static final String TEXT_PARAMETER = "text";

    private static final String SORT_VALUE = "value";

    /**
     * Orders the items on their labels like {@link DBListClass#getMap(com.xpn.xwiki.XWikiContext)} does when the
     * property is sorted by value. The items created by {@link DBListClass#makeList(List)} never have a {@code null}
     * label.
     */
    private static final Comparator<ListItem> VALUE_COMPARATOR =
        Comparator.comparing(ListItem::getValue, String::compareToIgnoreCase);

    @Inject
    private QueryBuilder<DBListClass> allowedValuesQueryBuilder;

    @Inject
    @Named(TEXT_PARAMETER)
    private QueryFilter textFilter;

    @Inject
    private AuthorExecutor authorExecutor;

    @Inject
    private SecurityConfiguration securityConfiguration;

    /**
     * Looks up the allowed value of the given property that matches the given stored value.
     * <p>
     * There can be several rows for the same value, e.g., one per document translation when the label is the document
     * title (see XWIKI-14804: DBList properties on document with translation are not properly displayed/edited). The
     * returned item is the one that {@link DBListClass#getMap(com.xpn.xwiki.XWikiContext)} keeps when the value is
     * among the first allowed values: the last one, after sorting the items by label if the property is sorted by
     * value, because later items replace earlier ones with the same id.
     *
     * @param dbListClass the Database List property whose allowed values query is executed; its owner document must
     *     be set
     * @param value the stored value to look up
     * @return the allowed value matching the given value, {@code null} if the given value isn't an allowed value
     * @throws Exception if building or executing the query fails
     */
    public ListItem resolveItem(DBListClass dbListClass, String value) throws Exception
    {
        List<ListItem> items = dbListClass.makeList(resolve(dbListClass, value));
        if (SORT_VALUE.equals(dbListClass.getSort())) {
            items.sort(VALUE_COMPARATOR);
        }
        return items.isEmpty() ? null : items.get(items.size() - 1);
    }

    private List<Object> resolve(DBListClass dbListClass, String value) throws Exception
    {
        if (StringUtils.isEmpty(value)) {
            return List.of();
        }

        // Execute the query with the rights of the class author because the query may not be safe.
        List<Object> results = this.authorExecutor.call(() -> {
            Query query = this.allowedValuesQueryBuilder.build(dbListClass);
            int configuredLimit = this.securityConfiguration.getQueryItemsLimit();
            if (configuredLimit > 0 && (query.getLimit() <= 0 || query.getLimit() > configuredLimit)) {
                query.setLimit(configuredLimit);
            }
            // The text filter matches the value in any of the filterable columns, case-insensitively.
            query.addFilter(this.textFilter);
            query.bindValue(TEXT_PARAMETER).literal(value);
            return query.execute();
        }, dbListClass.getOwnerDocument().getAuthorReference(), dbListClass.getDocumentReference());

        // Keep only the rows whose first column is exactly the value, because the text filter also matches the other
        // columns (like the label) and ignores the case.
        return results.stream().filter(result -> value.equals(getFirstColumn(result))).toList();
    }

    private String getFirstColumn(Object result)
    {
        Object firstColumn = result;
        if (result instanceof Object[] row) {
            firstColumn = row.length > 0 ? row[0] : null;
        }
        return Objects.toString(firstColumn, null);
    }
}
