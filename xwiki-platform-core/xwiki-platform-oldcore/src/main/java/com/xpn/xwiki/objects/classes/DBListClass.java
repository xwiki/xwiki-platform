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
package com.xpn.xwiki.objects.classes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringTokenizer;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.ecs.xhtml.input;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.internal.objects.classes.DBListAllowedValueResolver;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryBuilder;
import org.xwiki.security.SecurityConfiguration;
import org.xwiki.security.authorization.AuthorExecutor;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.internal.xml.XMLAttributeValueFilter;
import com.xpn.xwiki.objects.BaseCollection;
import com.xpn.xwiki.objects.BaseProperty;
import com.xpn.xwiki.objects.meta.PropertyMetaClass;
import com.xpn.xwiki.web.Utils;

public class DBListClass extends ListClass
{
    /**
     * The type used as a hint to find the class.
     * @since 18.2.0RC1
     */
    @Unstable
    public static final String PROPERTY_TYPE = "DBList";

    /**
     * Serialization identifier.
     */
    private static final long serialVersionUID = 1L;

    private static final String XCLASSNAME = "dblist";

    /**
     * Logging helper object.
     */
    private static final Logger LOGGER = LoggerFactory.getLogger(DBListClass.class);

    protected static final String DEFAULT_QUERY = "select doc.name from XWikiDocument doc where 1 = 0";

    private static final String SORT_ID = "id";

    private static final String SORT_VALUE = "value";

    private List<ListItem> cachedDBList;

    public DBListClass(String name, String prettyname, PropertyMetaClass wclass)
    {
        super(name, prettyname, wclass);
    }

    public DBListClass(PropertyMetaClass wclass)
    {
        super(XCLASSNAME, "DB List", wclass);
    }

    public DBListClass()
    {
        this(null);
    }

    public List<ListItem> makeList(List<Object> list)
    {
        List<ListItem> result = new ArrayList<>();
        for (Object item : list) {
            // Oracle databases treat NULL and empty strings similarly. Thus the list passed
            // as parameter can have some elements being NULL (for XWiki string properties which
            // were empty strings). This means we need to check for NULL and ignore NULL entries
            // from the list.
            if (item != null) {
                if (item instanceof String string) {
                    result.add(new ListItem(string));
                } else {
                    Object[] res = (Object[]) item;
                    if (res.length == 1) {
                        result.add(new ListItem(toStringButEmptyIfNull(res[0])));
                    } else if (res.length == 2) {
                        result.add(new ListItem(toStringButEmptyIfNull(res[0]), toStringButEmptyIfNull(res[1])));
                    } else {
                        result.add(new ListItem(toStringButEmptyIfNull(res[0]), toStringButEmptyIfNull(res[1]),
                            toStringButEmptyIfNull(res[2])));
                    }
                }
            }
        }
        return result;
    }

    private String toStringButEmptyIfNull(Object object)
    {
        if (object == null) {
            return "";
        } else {
            return object.toString();
        }
    }

    public List<ListItem> getDBList(XWikiContext context)
    {
        List<ListItem> list = getCachedDBList(context);
        if (list == null) {
            if (getOwnerDocument() == null && !loadOwnerDocument()) {
                String objectIdentifier = (this.getObject() != null) ?
                    getLocalEntityReferenceSerializer().serialize(this.getObject().getReference()) : "";
                LOGGER.warn("Cannot load the owner document of property [{}] from object [{}] and from doc with "
                        + "reference [{}]. Falling back on empty database list values.",
                    this.getName(), objectIdentifier, getDocumentReference());
                list = new ArrayList<>();
            } else {
                try {
                    SecurityConfiguration securityConfiguration = Utils.getComponent(SecurityConfiguration.class);
                    DefaultParameterizedType dbListQueryBuilderType =
                        new DefaultParameterizedType(null, QueryBuilder.class, DBListClass.class);
                    QueryBuilder<DBListClass> dbListQueryBuilder = Utils.getComponent(dbListQueryBuilderType);
                    // Execute the query with the rights of the class last author.
                    AuthorExecutor authorExecutor = Utils.getComponent(AuthorExecutor.class);

                    list = makeList(authorExecutor.call(() -> {
                        Query query = dbListQueryBuilder.build(this);
                        int configuredLimit = securityConfiguration.getQueryItemsLimit();
                        // Limit unlimited queries or queries with a high limit to the configured limit.
                        if (configuredLimit > 0 && (query.getLimit() <= 0 || query.getLimit() > configuredLimit)) {
                            query.setLimit(configuredLimit);
                        }
                        return query.execute();
                    }, getOwnerDocument().getAuthorReference(), getDocumentReference()));
                } catch(Exception e){
                    LOGGER.warn("Failed to get the Database List values. Root cause is [{}].",
                        ExceptionUtils.getRootCauseMessage(e));
                    list = new ArrayList<>();
                }
            }
            setCachedDBList(list, context);
        }
        return list;
    }

    @Override
    public List<String> getList(XWikiContext context)
    {
        List<ListItem> dblist = getDBList(context);

        String sort = getSort();

        if (SORT_ID.equals(sort)) {
            Collections.sort(dblist, ListItem.ID_COMPARATOR);
        } else if (SORT_VALUE.equals(sort)) {
            Collections.sort(dblist, ListItem.VALUE_COMPARATOR);
        }

        List<String> result = new ArrayList<>(dblist.size());
        for (ListItem value : dblist) {
            result.add(value.getId());
        }
        return result;
    }

    @Override
    public Map<String, ListItem> getMap(XWikiContext context)
    {
        List<ListItem> list = getDBList(context);
        Map<String, ListItem> result = new LinkedHashMap<>();
        if ((list == null) || (list.isEmpty())) {
            return result;
        }

        String sort = getSort();
        if (SORT_ID.equals(sort)) {
            Collections.sort(list, ListItem.ID_COMPARATOR);
        } else if (SORT_VALUE.equals(sort)) {
            Collections.sort(list, ListItem.VALUE_COMPARATOR);
        }

        for (ListItem item : list) {
            result.put(item.getId(), item);
        }
        return result;
    }

    @Override
    public String getDisplayValue(String value, String name, Map<String, ListItem> map, XWikiContext context)
    {
        Map<String, ListItem> knownValues = map;
        if (!map.containsKey(value)) {
            // The allowed values are limited to the configured query items limit, so the value might be missing only
            // because it isn't among the first allowed values.
            ListItem item = getAllowedValue(value, context);
            if (item != null) {
                knownValues = Map.of(value, item);
            }
        }
        return super.getDisplayValue(value, name, knownValues, context);
    }

    private ListItem getAllowedValue(String value, XWikiContext context)
    {
        // When the allowed values aren't limited, they're all known already.
        if (StringUtils.isEmpty(value) || getOwnerDocument() == null
            || Utils.getComponent(SecurityConfiguration.class).getQueryItemsLimit() <= 0)
        {
            return null;
        }

        // Cache the looked up values for the current request as the same value is often displayed many times, e.g.,
        // in a list of objects. Cache them per user (the reference is null for guest users) because the allowed values
        // are filtered based on the current user's view right and the current user can change while the same context
        // is used, e.g., when the notification emails of several recipients are generated.
        String cacheKey = getContextCacheKey(context) + ":allowedValues";
        @SuppressWarnings("unchecked")
        Map<DocumentReference, Map<String, Optional<ListItem>>> userCaches =
            (Map<DocumentReference, Map<String, Optional<ListItem>>>) context.computeIfAbsent(cacheKey,
                key -> new HashMap<>());
        Map<String, Optional<ListItem>> cache =
            userCaches.computeIfAbsent(context.getUserReference(), user -> new HashMap<>());

        return cache.computeIfAbsent(value, this::lookUpAllowedValue).orElse(null);
    }

    private Optional<ListItem> lookUpAllowedValue(String value)
    {
        try {
            List<ListItem> items =
                makeList(Utils.getComponent(DBListAllowedValueResolver.class).resolve(this, value));
            // Pick the item that #getMap would keep if the value was among the first allowed values: the last one
            // after sorting, as later items replace earlier ones with the same id. There can be several items for the
            // same value, e.g., one per document translation when the label is the document title (see XWIKI-14804:
            // DBList properties on document with translation are not properly displayed/edited).
            if (SORT_VALUE.equals(getSort())) {
                items.sort(ListItem.VALUE_COMPARATOR);
            }
            return items.isEmpty() ? Optional.empty() : Optional.of(items.get(items.size() - 1));
        } catch (Exception e) {
            LOGGER.warn("Failed to look up the Database List value [{}]. Root cause is [{}].", value,
                ExceptionUtils.getRootCauseMessage(e));
            return Optional.empty();
        }
    }

    /**
     * <p>
     * Computes the query corresponding to the current XProperty. The query is either manually specified by the XClass
     * creator in the {@code sql} field, or, if the query field is blank, constructed using the {@code classname},
     * {@code idField} and {@code valueField} properties. The query is constructed according to the following rules:
     * </p>
     * <ul>
     * <li>If no classname, id or value fields are selected, return a query that return no rows.</li>
     * <li>If only the classname is provided, select all document names which have an object of that type.</li>
     * <li>If only one of id and value is provided, select just one column.</li>
     * <li>If id = value, select just one column.</li>
     * <li>If no classname is provided, assume the fields are document properties.</li>
     * <li>If the document is not used at all, don't put it in the query.</li>
     * <li>If the object is not used at all, don't put it in the query.</li>
     * </ul>
     * <p>
     * If there are two columns selected, use the first one as the stored value and the second one as the displayed
     * value.
     * </p>
     *
     * @param context The current {@link XWikiContext context}.
     * @return The HQL query corresponding to this property.
     * @deprecated use the {@code QueryBuilder<DBListClass>} component instead
     */
    @Deprecated(since = "9.8RC1")
    public String getQuery(XWikiContext context)
    {
        // First, get the hql query entered by the user.
        String sql = getSql();
        // If the query field is blank, construct a query using the classname, idField and
        // valueField properties.
        if (StringUtils.isBlank(sql)) {
            if (context.getWiki().getHibernateStore() != null) {
                // Extract the 3 properties in non-null variables.
                String classname = StringUtils.defaultString(getClassname());
                String idField = StringUtils.defaultString(getIdField());
                String valueField = StringUtils.defaultString(getValueField());

                // Check if the properties are specified or not.
                boolean hasClassname = !StringUtils.isBlank(classname);
                boolean hasIdField = !StringUtils.isBlank(idField);
                boolean hasValueField = !StringUtils.isBlank(valueField);

                if (!(hasIdField || hasValueField)) {
                    // If only the classname is specified, return a query that selects all the
                    // document names which have an object of that type.
                    if (hasClassname) {
                        sql = "select distinct doc.fullName from XWikiDocument as doc, BaseObject as obj"
                            + " where doc.fullName=obj.name and obj.className='" + classname + "'";
                    } else {
                        // If none of the 3 properties is specified, return a query that always
                        // returns no rows.
                        sql = DEFAULT_QUERY;
                    }
                    return sql;
                }

                // If the value field is specified, but the id isn't, swap them.
                if (!hasIdField && hasValueField) {
                    idField = valueField;
                    valueField = "";
                    hasValueField = false;
                } else if (idField.equals(valueField)) {
                    // If the value field is the same as the id field, ignore it.
                    hasValueField = false;
                }

                // Check if the document and object are needed or not.
                // The object is needed if there is a classname, or if at least one of the selected
                // columns is an object property.
                boolean usesObj = hasClassname || idField.startsWith("obj.") || valueField.startsWith("obj.");
                // The document is needed if one of the selected columns is a document property, or
                // if there is no classname specified and at least one of the selected columns is
                // not an object property.
                boolean usesDoc = idField.startsWith("doc.") || valueField.startsWith("doc.");
                if ((!idField.startsWith("obj.") || (hasValueField && !valueField.startsWith("obj.")))
                    && !hasClassname) {
                    usesDoc = true;
                }

                // Build the query in this variable.
                StringBuffer select = new StringBuffer("select distinct ");
                // These will hold the components of the from and where parts of the query.
                List<String> fromStatements = new ArrayList<>();
                List<String> whereStatements = new ArrayList<>();

                // Add the document to the query only if it is needed.
                if (usesDoc) {
                    fromStatements.add("XWikiDocument as doc");
                    if (usesObj) {
                        whereStatements.add("doc.fullName=obj.name");
                    }
                }
                // Add the object to the query only if it is needed.
                if (usesObj) {
                    fromStatements.add("BaseObject as obj");
                    if (hasClassname) {
                        whereStatements.add("obj.className='" + classname + "'");
                    }
                }

                // Add the first column to the query.
                if (idField.startsWith("doc.") || idField.startsWith("obj.")) {
                    select.append(idField);
                } else if (!hasClassname) {
                    select.append("doc." + idField);
                } else {
                    select.append("idprop.value");
                    fromStatements.add("StringProperty as idprop");
                    whereStatements.add("obj.id=idprop.id.id and idprop.id.name='" + idField + "'");
                }

                // If specified, add the second column to the query.
                if (hasValueField) {
                    if (valueField.startsWith("doc.") || valueField.startsWith("obj.")) {
                        select.append(", ").append(valueField);
                    } else if (!hasClassname) {
                        select.append(", doc." + valueField);
                    } else {
                        select.append(", valueprop.value");
                        fromStatements.add("StringProperty as valueprop");
                        whereStatements.add("obj.id=valueprop.id.id and valueprop.id.name='" + valueField + "'");
                    }
                }
                // Let's create the complete query
                select.append(" from ");
                select.append(StringUtils.join(fromStatements.iterator(), ", "));
                if (!whereStatements.isEmpty()) {
                    select.append(" where ");
                    select.append(StringUtils.join(whereStatements.iterator(), " and "));
                }
                sql = select.toString();
            } else {
                // TODO: query plugin impl.
                // We need to generate the right query for the query plugin
            }
        }
        // Parse the query, so that it can contain velocity scripts, for example to use the
        // current document name, or the current username.
        try {
            sql = context.getWiki().parseContent(sql, context);
        } catch (Exception e) {
            LOGGER.error("Failed to parse SQL script [{}]. Continuing with non-rendered script.", sql, e);
        }

        return sql;
    }

    public String getSql()
    {
        return getLargeStringValue("sql");
    }

    public void setSql(String sql)
    {
        setLargeStringValue("sql", sql);
    }

    public String getClassname()
    {
        return getStringValue("classname");
    }

    public void setClassname(String classname)
    {
        setStringValue("classname", classname);
    }

    public String getIdField()
    {
        return getStringValue("idField");
    }

    public void setIdField(String idField)
    {
        setStringValue("idField", idField);
    }

    public String getValueField()
    {
        return getStringValue("valueField");
    }

    public void setValueField(String valueField)
    {
        setStringValue("valueField", valueField);
    }

    public List<ListItem> getCachedDBList(XWikiContext context)
    {
        if (isCache()) {
            return this.cachedDBList;
        } else {
            return (List<ListItem>) context.get(getContextCacheKey(context));
        }
    }

    public void setCachedDBList(List<ListItem> cachedDBList, XWikiContext context)
    {
        if (isCache()) {
            this.cachedDBList = cachedDBList;
        } else {
            context.put(getContextCacheKey(context), cachedDBList);
        }
    }

    private String getContextCacheKey(XWikiContext context)
    {
        return context.getWikiId() + ":" + getFieldFullName();
    }

    @Override
    public void flushCache()
    {
        this.cachedDBList = null;
        super.flushCache();
    }

    @Override
    public String getPropertyType()
    {
        return PROPERTY_TYPE;
    }

    // return first or second column from user query
    public String returnCol(String hqlQuery, boolean first)
    {
        String firstCol = "-";
        String secondCol = "-";
        if (StringUtils.isEmpty(hqlQuery)) {
            return firstCol;
        }

        int fromIndx = hqlQuery.toLowerCase().indexOf("from");

        if (fromIndx > 0) {
            String beforeFrom = hqlQuery.substring(0, fromIndx).replaceAll("\\s+", " ");
            int commaIndex = beforeFrom.indexOf(",");

            // There are two columns selected
            if (commaIndex > 0) {
                StringTokenizer st = new StringTokenizer(beforeFrom, " ,()", true);
                ArrayList<String> words = new ArrayList<>();

                while (st.hasMoreTokens()) {
                    words.add(st.nextToken());
                }

                int comma = words.indexOf(",") - 1;
                while (words.get(comma).compareTo(" ") == 0) {
                    comma--;
                }
                firstCol = words.get(comma).trim();

                comma = words.indexOf(",") + 1;
                while (words.get(comma).compareTo(" ") == 0) {
                    comma++;
                }

                if (words.get(comma).compareTo("(") == 0) {
                    int i = comma + 1;
                    StringBuilder secondColBuilder = new StringBuilder(secondCol);
                    while (words.get(i).compareTo(")") != 0) {
                        secondColBuilder.append(words.get(i));
                        i++;
                    }
                    secondColBuilder.append(")");
                    secondCol = secondColBuilder.toString();
                } else {
                    secondCol = words.get(comma).trim();
                }
            }
            // Only one column selected
            else {
                firstCol = StringUtils.substringAfterLast(beforeFrom.trim(), " ");
            }
        }
        if (first) {
            return firstCol;
        } else {
            return secondCol;
        }
    }

    // the result of the second query, to retrieve the value
    public String getValue(String val, String sql, XWikiContext context)
    {
        String lowerCaseSQL = sql.toLowerCase();

        // Make sure the query does not contain ORDER BY, as it will fail in certain databases.
        // TODO: dangerous: "order by" could be inside a string in the query
        int orderByPos = lowerCaseSQL.lastIndexOf("order by ");
        if (orderByPos >= 0) {
            sql = sql.substring(0, orderByPos);
        }
        String firstCol = returnCol(sql, true);
        String secondCol = returnCol(sql, false);

        String newsql = sql.substring(0, sql.indexOf(firstCol));
        newsql += secondCol + " ";
        // TODO: dangerous: "from" could be inside a string in the query
        newsql += sql.substring(lowerCaseSQL.indexOf("from "));
        newsql += "and " + firstCol + "='" + val + "'";

        Object[] list = null;
        XWiki xwiki = context.getWiki();
        String res = "";
        try {
            list = xwiki.search(newsql, context).toArray();
            if (list.length > 0) {
                res = list[0].toString();
            }
        } catch (Exception e) {
            LOGGER.error("Failed to execute SQL query", e);
        }
        return res;
    }

    // override the method from parent ListClass
    @Override
    public void displayEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        // input display
        if (getDisplayType().equals(DISPLAYTYPE_INPUT)) {
            input input = new input();
            input.setAttributeFilter(new XMLAttributeValueFilter());
            input.setType("text");
            input.setSize(getSize());
            boolean changeInputName = false;
            boolean setInpVal = true;

            BaseProperty prop = (BaseProperty) object.safeget(name);
            String value = "";
            String databaseValue = "";
            if (prop != null) {
                value = this.toFormString(prop);
                databaseValue = prop.toText();
            }

            if (isPicker()) {
                input.setClass("suggested");
                String path = "";
                XWiki xwiki = context.getWiki();
                path = xwiki.getURL("Main.WebHome", "view", context);
                String classname = this.getObject().getName();
                String fieldname = this.getName();
                String hibquery = this.getSql();
                String secondCol = "-";
                String firstCol = "-";

                if (hibquery != null && !hibquery.isEmpty()) {
                    firstCol = returnCol(hibquery, true);
                    secondCol = returnCol(hibquery, false);

                    if (secondCol.compareTo("-") != 0) {
                        changeInputName = true;
                        input hidden = new input();
                        hidden.setAttributeFilter(new XMLAttributeValueFilter());
                        hidden.setID(prefix + name);
                        hidden.setName(prefix + name);
                        hidden.setType("hidden");
                        hidden.setDisabled(isDisabled());
                        if (StringUtils.isNotEmpty(value)) {
                            hidden.setValue(value);
                        }
                        buffer.append(hidden.toString());

                        input.setValue(getValue(databaseValue, hibquery, context));
                        setInpVal = false;
                    }
                }

                String script = "\"" + path + "?xpage=suggest&classname=" + classname + "&fieldname=" + fieldname
                    + "&firCol=" + firstCol + "&secCol=" + secondCol + "&\"";
                String varname = "\"input\"";
                String seps = "\"" + this.getSeparators() + "\"";
                if (isMultiSelect()) {
                    input.setOnFocus(
                        "new ajaxSuggest(this, {script:" + script + ", varname:" + varname + ", seps:" + seps + "} )");
                } else {
                    input.setOnFocus("new ajaxSuggest(this, {script:" + script + ", varname:" + varname + "} )");
                }
            }

            if (changeInputName) {
                input.setName(prefix + name + "_suggest");
                input.setID(prefix + name + "_suggest");
            } else {
                input.setName(prefix + name);
                input.setID(prefix + name);
            }
            if (setInpVal) {
                input.setValue(value);
            }

            input.setDisabled(isDisabled());
            setAriaLabelFallback(input, context);
            buffer.append(input.toString());
        } else if (getDisplayType().equals(DISPLAYTYPE_RADIO) || getDisplayType().equals(DISPLAYTYPE_CHECKBOX)) {
            displayRadioEdit(buffer, name, prefix, object, context);
        } else {
            displaySelectEdit(buffer, name, prefix, object, context);
        }

        if (!"input".equals(getDisplayType())) {
            org.apache.ecs.xhtml.input hidden = new input(input.hidden, prefix + name, "");
            hidden.setAttributeFilter(new XMLAttributeValueFilter());
            buffer.append(hidden);
        }
    }
}
