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
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.ecs.xhtml.input;
import org.apache.ecs.xhtml.option;
import org.apache.ecs.xhtml.select;
import org.dom4j.Element;
import org.hibernate.collection.spi.PersistentCollection;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.xar.internal.property.ListXarObjectPropertySerializer;
import org.xwiki.xml.XMLUtils;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.merge.MergeConfiguration;
import com.xpn.xwiki.doc.merge.MergeResult;
import com.xpn.xwiki.internal.xml.XMLAttributeValueFilter;
import com.xpn.xwiki.objects.BaseCollection;
import com.xpn.xwiki.objects.BaseProperty;
import com.xpn.xwiki.objects.DBStringListProperty;
import com.xpn.xwiki.objects.LargeStringProperty;
import com.xpn.xwiki.objects.ListProperty;
import com.xpn.xwiki.objects.StringListProperty;
import com.xpn.xwiki.objects.StringProperty;
import com.xpn.xwiki.objects.meta.PropertyMetaClass;

public abstract class ListClass extends PropertyClass
{
    /**
     * @since 6.2RC1
     */
    public static final String DISPLAYTYPE_INPUT = "input";

    /**
     * @since 6.2RC1
     */
    public static final String DISPLAYTYPE_RADIO = "radio";

    /**
     * @since 6.2RC1
     */
    public static final String DISPLAYTYPE_CHECKBOX = "checkbox";

    /**
     * @since 6.2RC1
     */
    public static final String DISPLAYTYPE_SELECT = "select";

    /**
     * Default separator/delimiter to use to split or join a list stored as a string. Not to be confused with
     * {@link #getSeparator()} and {@link #getSeparator()} which are used only for UI view and edit operations.
     *
     * @since 7.0M2
     */
    public static final String DEFAULT_SEPARATOR = "|";

    /**
     * Used to escape a separator character inside a string serialized list item.
     *
     * @since 7.0M2
     */
    public static final char SEPARATOR_ESCAPE = '\\';

    /**
     * @since 10.11RC1
     */
    public static final String FREE_TEXT_DISCOURAGED = "discouraged";

    /**
     * @since 10.11RC1
     */
    public static final String FREE_TEXT_FORBIDDEN = "forbidden";

    /**
     * @since 10.11RC1
     */
    public static final String FREE_TEXT_ALLOWED = "allowed";

    private static final long serialVersionUID = 1L;

    private static final String XCLASSNAME = "list";

    protected ListClass(String name, String prettyname, PropertyMetaClass wclass)
    {
        super(name, prettyname, wclass);
        setRelationalStorage(false);
        setDisplayType(DISPLAYTYPE_SELECT);
        setMultiSelect(false);
        setSize(1);
        setSeparator(" ");
        setCache(false);
    }

    protected ListClass(PropertyMetaClass wclass)
    {
        this(XCLASSNAME, "List", wclass);
    }

    protected ListClass()
    {
        this(null);
    }

    /**
     * @return a string of separator characters used to split/deserialize an input string coming from the UI (filled by
     *         the user) that represents a serialized list
     * @see #displayEdit(StringBuffer, String, String, BaseCollection, XWikiContext)
     * @see #fromString(String)
     */
    public String getSeparators()
    {
        String separators = getStringValue("separators");
        if (separators == null || separators.isEmpty()) {
            separators = "|,";
        }
        return separators;
    }

    /**
     * @param separators a string of characters used to split/deserialize an input string coming from the UI (filled by
     *            the user) that represents a serialized list
     */
    public void setSeparators(String separators)
    {
        setStringValue("separators", separators);
    }

    public String getDisplayType()
    {
        return getStringValue("displayType");
    }

    public void setDisplayType(String type)
    {
        setStringValue("displayType", type);
    }

    public String getSort()
    {
        return getStringValue("sort");
    }

    public void setSort(String sort)
    {
        setStringValue("sort", sort);
    }

    public int getSize()
    {
        return getIntValue("size");
    }

    public void setSize(int size)
    {
        setIntValue("size", size);
    }

    public boolean isCache()
    {
        return (getIntValue("cache") == 1);
    }

    public void setCache(boolean cache)
    {
        setIntValue("cache", cache ? 1 : 0);
    }

    /**
     * @return {@code true} if the property can hold several values, {@code false} (the default) if it holds a single
     *         one
     * @see #newProperty()
     */
    public boolean isMultiSelect()
    {
        return (getIntValue("multiSelect") == 1);
    }

    /**
     * Sets whether the property can hold several values. This also impacts the way the values are stored, see
     * {@link #newProperty()}.
     *
     * @param multiSelect {@code true} to allow several values, {@code false} to allow a single one
     */
    public void setMultiSelect(boolean multiSelect)
    {
        setIntValue("multiSelect", multiSelect ? 1 : 0);
    }

    /**
     * @return {@code true} if each selected value should be stored in its own database row, {@code false} (the default)
     *         otherwise; only taken into account when {@link #isMultiSelect()} is {@code true}
     * @see #newProperty()
     */
    public boolean isRelationalStorage()
    {
        return (getIntValue("relationalStorage") == 1);
    }

    /**
     * Sets whether each selected value should be stored in its own database row. This has no effect when
     * {@link #isMultiSelect()} is {@code false}.
     *
     * @param relationalStorage if {@code false}, the list items are concatenated and stored in a large text column, on
     *            a single row. Otherwise, each item is stored in its own row, in a column of limited size. In most
     *            cases, this property should have the same value as the {@code multiSelect} property
     * @see #newProperty()
     */
    public void setRelationalStorage(boolean relationalStorage)
    {
        setIntValue("relationalStorage", relationalStorage ? 1 : 0);
    }

    public boolean isPicker()
    {
        return (getIntValue("picker") == 1);
    }

    public void setPicker(boolean picker)
    {
        setIntValue("picker", picker ? 1 : 0);
    }

    /**
     * @return {@code true} if the value of a single select list should be stored in a large text column, {@code false}
     *         (the default) if it should be stored in a column of limited size; ignored when {@link #isMultiSelect()}
     *         is {@code true}
     * @see #newProperty()
     * @since 11.5RC1
     */
    public boolean isLargeStorage()
    {
        return (getIntValue("largeStorage") == 1);
    }

    /**
     * Sets whether the value of a single select list should be stored in a large text column. This has no effect when
     * {@link #isMultiSelect()} is {@code true}: without relational storage the values are already stored in a large
     * text column, and with relational storage the size of each value remains limited.
     *
     * @param largeStorage {@code true} to store the value in a large text column, {@code false} to store it in a column
     *            of limited size
     * @see #newProperty()
     * @since 11.5RC1
     */
    public void setLargeStorage(boolean largeStorage)
    {
        setIntValue("largeStorage", largeStorage ? 1 : 0);
    }

    /**
     * @return a string (usually just 1 character long) used to join this list's items when displaying it in the UI in
     *         view mode.
     * @see #displayView(StringBuffer, String, String, BaseCollection, XWikiContext)
     */
    public String getSeparator()
    {
        return getStringValue("separator");
    }

    /**
     * @param separator a string (usually just 1 character long) used to join this list's items when displaying it in
     *            the UI in view mode.
     */
    public void setSeparator(String separator)
    {
        setStringValue("separator", separator);
    }

    /**
     * @return the default value used in the select editor
     * @since 10.9
     * @since 10.8.1
     */
    public String getDefaultValue()
    {
        return getStringValue("defaultValue");
    }

    /**
     * @param separator the default value used in the select editor
     * @since 10.9
     * @since 10.8.1
     */
    public void setDefaultValue(String separator)
    {
        setStringValue("defaultValue", separator);
    }


    /**
     * @return the value of freeText (forbidden, discouraged or allowed)
     * @since 10.11RC1
     */
    public String getFreeText()
    {
        return getStringValue("freeText");
    }

    /**
     * @param type the value of freeText (forbidden, discouraged or allowed)
     * @since 10.11RC1
     */
    public void setFreeText(String type)
    {
        setStringValue("freeText", type);
    }

    /**
     * Convenience method, using {@value #DEFAULT_SEPARATOR} as separator and parsing key=value items.
     * <p>
     * Since only the keys are kept, this method should only be used to parse the possible values defined in a class
     * property. To parse the value of an object property, use {@link #getListFromString(String, String, boolean)} with
     * {@code withMap} set to {@code false}, otherwise everything located after a {@code =} is lost.
     *
     * @param value the string holding a serialized list
     * @return the list that was stored in the input string
     * @see #getListFromString(String, String, boolean)
     */
    public static List<String> getListFromString(String value)
    {
        return getListFromString(value, null, true);
    }

    /**
     * @return the first separator of the list of separators, or fallback on {@link #DEFAULT_SEPARATOR}.
     * @since 14.2RC1
     */
    protected String getFirstSeparator()
    {
        String separator;
        if (!StringUtils.isEmpty(getSeparators())) {
            separator = String.valueOf(getSeparators().charAt(0));
        } else {
            separator = DEFAULT_SEPARATOR;
        }
        return separator;
    }

    /**
     * @param value the string holding a serialized list
     * @param separators the separator characters (given as a string) used to delimit the list's items inside the input
     *            string. These separators can also be present, in escaped ({@value #SEPARATOR_ESCAPE}) form, inside
     *            list items
     * @param withMap set to true if the list's values contain map entries (key=value pairs) that should also be parsed.
     *            Only the keys are extracted from such list items
     * @return the list that was stored in the input string
     */
    public static List<String> getListFromString(String value, String separators, boolean withMap)
    {
        return ListClass.getListFromString(value, separators, withMap, false);
    }

    /**
     * @param value the string holding a serialized list
     * @param separators the separator characters (given as a string) used to delimit the list's items inside the input
     *            string. These separators can also be present, in escaped ({@value #SEPARATOR_ESCAPE}) form, inside
     *            list items
     * @param withMap set to true if the list's values contain map entries (key=value pairs) that should also be parsed.
     *            Only the keys are extracted from such list items
     * @param filterEmptyValues {@code true} if the result should not contain any empty values.
     * @return the list that was stored in the input string
     */
    protected static List<String> getListFromString(String value, String separators, boolean withMap,
        boolean filterEmptyValues)
    {
        List<String> list = new ArrayList<>();
        if (StringUtils.isEmpty(value)) {
            return list;
        }
        if (separators == null) {
            separators = DEFAULT_SEPARATOR;
        }

        // flag to know if we are in an escape
        boolean inEscape = false;

        // flag to know if we are parsing a map value
        boolean inMapValue = false;

        // flag to know if previous character was a separator, since we skip values when separators are concatenated:
        // e.g. a|b <=> a||b <=> a|||b
        boolean previousWasSeparator = false;

        Character previousSeparator = null;
        StringBuilder currentValue = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char currentChar = value.charAt(i);

            // if we are parsing an = not in escape mode and we are parsing with map
            // then we are starting a map value mode
            if (currentChar == '=' && withMap && !inEscape) {
                inMapValue = true;
            // all time of the map value mode, we are skipping the characters, except if it's a separator
            } else if (withMap && inMapValue && !StringUtils.containsAny(separators, currentChar)) {
                continue;
            // if we are finding an escape and we are not yet in escape mode, then we entering the escape mode
            } else if (currentChar == SEPARATOR_ESCAPE && !inEscape) {
                inEscape = true;
                previousWasSeparator = false;
            // if we were already in escape mode, then we are escaping an escape: we output the escape
            // and leave the escape mode
            } else if (currentChar == SEPARATOR_ESCAPE) {
                currentValue.append(SEPARATOR_ESCAPE);
                inEscape = false;
                previousWasSeparator = false;
            // if the current character is a separator and previous value was already a separator then we are in a case
            // of separator concatenation: we just skip them.
            } else if (StringUtils.containsAny(separators, currentChar) && previousWasSeparator) {
                // in case of two consecutive identical characters different than a whitespace, then it means
                // we want to record an empty value.
                if (!inEscape && currentChar == previousSeparator && !StringUtils.isWhitespace(currentChar + "")) {
                    if (!filterEmptyValues) {
                        list.add("");
                    }
                    previousWasSeparator = false;
                }
                previousSeparator = currentChar;
            // if we are finding a separator and we are not in escape mode, then we finished to parse one value
            // we are adding the value to the result, and start a new value to parse
            } else if (StringUtils.containsAny(separators, currentChar) && !inEscape) {
                if (!filterEmptyValues || !StringUtils.isEmpty(currentValue.toString())) {
                    list.add(currentValue.toString());
                }
                currentValue = new StringBuilder();
                inMapValue = false;
                previousWasSeparator = true;
                previousSeparator = currentChar;
            // then if we are finding a separator we need to output the separator and leave the escape mode
            } else if (StringUtils.containsAny(separators, currentChar)) {
                currentValue.append(currentChar);
                inEscape = false;
                previousWasSeparator = false;
                previousSeparator = currentChar;
            // finally if we are still in escape mode: we are actually escaping a normal character,
            // we still output the escape for backward compatibility reason, and leave the escape mode
            } else if (inEscape) {
                currentValue.append(SEPARATOR_ESCAPE);
                currentValue.append(currentChar);
                inEscape = false;
                previousWasSeparator = false;
            // else we just output the current character
            } else {
                currentValue.append(currentChar);
                previousWasSeparator = false;
            }
        }
        // don't forget to add the latest value in the result.
        if (!filterEmptyValues || !StringUtils.isEmpty(currentValue.toString())) {
            list.add(currentValue.toString());
        }

        return list;
    }

    /**
     * Convenience method, using {@value #DEFAULT_SEPARATOR} as separator.
     *
     * @param list the list to serialize
     * @return a string representing a serialized list, delimited by the first separator character (from the ones inside
     *         the separators string). Separators inside list items are safely escaped ({@value #SEPARATOR_ESCAPE}).
     * @see #getStringFromList(List, String)
     */
    public static String getStringFromList(List<String> list)
    {
        return getStringFromList(list, null);
    }

    /**
     * @param list the list to serialize
     * @param separators the separator characters (given as a string) used when the list was populated with values. The
     *            list's items can contain these separators in plain/unescaped form. The first separator character will
     *            be used to join the list in the output.
     * @return a string representing a serialized list, delimited by the first separator character (from the ones inside
     *         the separators string). Separators inside list items are safely escaped ({@value #SEPARATOR_ESCAPE}).
     */
    public static String getStringFromList(List<String> list, String separators)
    {
        if ((list instanceof PersistentCollection persistentCollection) && (!persistentCollection.wasInitialized())) {
            return "";
        }

        if (separators == null) {
            separators = DEFAULT_SEPARATOR;
        }

        List<String> escapedValues = new ArrayList<>();

        for (String valueElement : list) {
            // flag to know if we are in escape mode or not
            boolean inEscape = false;
            StringBuilder newValue = new StringBuilder();

            if (valueElement != null) {
                for (int i = 0; i < valueElement.length(); i++) {
                    char currentChar = valueElement.charAt(i);

                    // if the current char represents an escape, and we're not yet in escape mode, we enter in escape mode
                    if (currentChar == SEPARATOR_ESCAPE && !inEscape) {
                        inEscape = true;
                        newValue.append(SEPARATOR_ESCAPE);
                        // if we are already in escape mode: we were escaping the escape character
                        // so we output it and leave the escape mode
                    } else if (currentChar == SEPARATOR_ESCAPE) {
                        inEscape = false;
                        newValue.append(SEPARATOR_ESCAPE);
                        // if the current character represents a separator, we need to escape it no matter what
                    } else if (StringUtils.containsAny(separators, currentChar)) {
                        // if we were in escape mode, it means that the separator was escaped even if it wasn't needed
                        // so we escape the escape to be able to output it.
                        // Note that we don't do that generically since we don't want to escape the escape for a normal
                        // character: List[a\b] is serialized in a\b not in a\\b.
                        if (inEscape) {
                            newValue.append(SEPARATOR_ESCAPE);
                        }
                        newValue.append(SEPARATOR_ESCAPE);
                        newValue.append(currentChar);
                        inEscape = false;
                    } else {
                        newValue.append(currentChar);
                        inEscape = false;
                    }
                }
                // if we are still in escape mode, it means the final character is an escape and we should escape it.
                if (inEscape) {
                    newValue.append(SEPARATOR_ESCAPE);
                }
                escapedValues.add(newValue.toString());
            }
        }

        // Use the first separator to join the list.
        return StringUtils.join(escapedValues, separators.charAt(0));
    }

    public static Map<String, ListItem> getMapFromString(String value)
    {
        Map<String, ListItem> map = new LinkedHashMap<>();
        if (value == null) {
            return map;
        }

        String val = StringUtils.replace(value, SEPARATOR_ESCAPE + DEFAULT_SEPARATOR, "%PIPE%");
        String[] result = val.split("\\|");
        for (String element2 : result) {
            String element = StringUtils.replace(element2, "%PIPE%", DEFAULT_SEPARATOR);
            if (element.indexOf('=') != -1) {
                String[] data = element.split("=", 2);
                map.put(data[0], new ListItem(data[0], data[1]));
            } else {
                map.put(element, new ListItem(element, element));
            }
        }
        return map;
    }

    /**
     * Used in {@link #displayEdit(StringBuffer, String, String, BaseCollection, XWikiContext)}.
     *
     * @param property a property to be used in an form input
     * @return the text value to be used in an form input. If a {@link ListProperty} is passed, the list's separators
     *         defined by {@link #getSeparators()} are escaped for each list item and the items are joined by the first
     *         separator
     * @see #getStringFromList(List, String)
     */
    public String toFormString(BaseProperty property)
    {
        String result;
        if (property instanceof ListProperty listProperty) {
            result = ListClass.getStringFromList(listProperty.getList(), getSeparators());
        } else {
            result = property.toText();
        }
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Unless a subclass overrides this method, the type of the created property, and thus the way the value is stored,
     * depends on the configuration of this class:
     * <ul>
     * <li>multiple select with relational storage: {@link DBStringListProperty}, each item is stored in its own row, in
     * a column of limited size</li>
     * <li>multiple select without relational storage: {@link StringListProperty}, all the items are concatenated in a
     * large text column, the same as the one used by {@link LargeStringProperty}</li>
     * <li>single select with large storage: {@link LargeStringProperty}, the value is stored in a large text
     * column</li>
     * <li>single select without large storage: {@link StringProperty}, the value is stored in a column of limited
     * size</li>
     * </ul>
     * In other words, {@link #isLargeStorage()} is ignored for multiple select, and {@link #isRelationalStorage()} is
     * ignored for single select. The limited size depends on the database: it is 768 characters in the default
     * Hibernate mapping, but it can be lower (for example 255 characters on Microsoft SQL Server).
     */
    @Override
    public BaseProperty newProperty()
    {
        BaseProperty lprop;

        // The large storage setting is not checked for multiselect because StringListProperty is already stored in the
        // same large text column as LargeStringProperty.
        // Any change of this logic might need to be mirrored in UsedValuesListQueryBuilder and LiveTableResultsMacros.
        if (isRelationalStorage() && isMultiSelect()) {
            lprop = new DBStringListProperty();
        } else if (isMultiSelect()) {
            lprop = new StringListProperty();
        } else if (isLargeStorage()) {
            lprop = new LargeStringProperty();
        } else {
            lprop = new StringProperty();
        }

        lprop.setName(getName());
        return lprop;
    }

    @Override
    public BaseProperty fromString(String value) throws XWikiException
    {
        BaseProperty prop = newProperty();
        if (isMultiSelect()) {
            ((ListProperty) prop).setList(getListFromString(value, getSeparators(), false));
        } else {
            prop.setValue(value);
        }
        return prop;
    }

    @Override
    public BaseProperty fromStringArray(String[] strings) throws XWikiException
    {
        if (!isMultiSelect()) {
            return fromString(strings[0]);
        }
        BaseProperty prop = newProperty();
        // FIXME: this should be probably removed since we can never reach it.
        if (prop instanceof StringProperty) {
            return fromString(strings[0]);
        }

        List<String> list = new ArrayList<>();

        if (strings.length == 0) {
            return prop;
        }

        if ((strings.length == 1) && (getDisplayType().equals(DISPLAYTYPE_INPUT) || isMultiSelect())) {
            ((ListProperty) prop).setList(getListFromString(strings[0], getSeparators(), false));
            return prop;
        }

        // If Multiselect and multiple results
        for (String item : strings) {
            if (!item.trim().isEmpty()) {
                list.add(item);
            }
        }

        // setList will copy the list, so this call must be made last.
        ((ListProperty) prop).setList(list);

        return prop;
    }

    @Override
    public BaseProperty newPropertyfromXML(Element ppcel) throws XWikiException
    {
        if (!isMultiSelect()) {
            return super.newPropertyfromXML(ppcel);
        }

        @SuppressWarnings("unchecked")
        List<Element> elist = ppcel.elements(ListXarObjectPropertySerializer.ELEMENT_VALUE);
        BaseProperty lprop = newProperty();

        if (lprop instanceof ListProperty listProperty) {
            List<String> llist = listProperty.getList();
            for (int i = 0; i < elist.size(); i++) {
                Element el = elist.get(i);
                llist.add(el.getText());
            }
        } else {
            for (int i = 0; i < elist.size(); i++) {
                Element el = elist.get(i);
                ((StringProperty) lprop).setValue(el.getText());
            }
        }
        return lprop;
    }

    /**
     * Search for an internationalizable display text for the current value. The search process is:
     * <ol>
     * <li>let V = the internal value of the option, used as the "value" attribute of the {@code <option>} element, and
     * D = the displayed value</li>
     * <li>if a message with the key {@code <fieldFullName>_<V>} exists, return it as D</li>
     * <li>else, if a message with the key {@code option_<fieldName>_<V>} exists, return it as D</li>
     * <li>else, if a message with the key {@code option_<V>} exists, return it as D</li>
     * <li>else, D can be specified in the values parameter of the property by using V=D</li>
     * <li>else return V</li>
     * </ol>
     *
     * @param value The internal value.
     * @param name The name of the ListProperty.
     * @param map The value=name mapping specified in the "values" parameter of the property.
     * @param context The request context.
     * @return The text that should be displayed, representing a human-understandable name for the internal value.
     * @since 13.10RC1
     */
    public String getDisplayValue(String value, String name, Map<String, ListItem> map, XWikiContext context)
    {
        return getDisplayValue(value, name, map, value, context);
    }

    private String getDisplayValue(String value, String name, Map<String, ListItem> map, String def,
        XWikiContext context)
    {
        ListItem item = map.get(value);
        String displayValue;
        if (item == null) {
            displayValue = def;
        } else {
            displayValue = item.getValue();
        }
        if ((context == null) || (context.getWiki() == null)) {
            return displayValue;
        }
        String msgname = getFieldFullName() + "_" + value;
        String newresult = localizePlain(msgname);
        if (newresult == null) {
            msgname = "option_" + name + "_" + value;
            newresult = localizePlain(msgname);
            if (newresult == null) {
                msgname = "option_" + value;
                newresult = localizePlain(msgname);
                if (newresult == null) {
                    newresult = displayValue;
                }
            }
        }
        return newresult;
    }

    /**
     * Search for an internationalizable display text for the current value. The value can be either a simple string, or
     * a value=name pair selected from the database.
     *
     * @see #getDisplayValue(String, String, Map, XWikiContext)
     * @param rawvalue The internal value, or a value=name pair.
     * @param name The name of the ListProperty.
     * @param map The value=name mapping specified in the "values" parameter of the property.
     * @param context The request context.
     * @return The text that should be displayed, representing a human-understandable name for the internal value.
     */
    protected String getDisplayValue(Object rawvalue, String name, Map<String, ListItem> map, XWikiContext context)
    {
        if (rawvalue == null) {
            return "";
        }
        if (rawvalue instanceof Object[] objectArray) {
            return objectArray[1].toString();
        }
        return getDisplayValue(rawvalue.toString(), name, map, context);
    }

    /**
     * If the list is populated with value=name pairs selected from the database, then return only the value. Otherwise,
     * it is a simple value.
     *
     * @param rawvalue
     * @return The list value
     */
    protected String getElementValue(Object rawvalue)
    {
        if (rawvalue == null) {
            return "";
        }
        if (rawvalue instanceof Object[] objectArray) {
            return objectArray[0].toString();
        }
        return rawvalue.toString();
    }

    @Override
    public void displayHidden(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        input input = new input();
        input.setAttributeFilter(new XMLAttributeValueFilter());
        BaseProperty prop = (BaseProperty) object.safeget(name);
        if (prop != null) {
            input.setValue(prop.toText());
        }

        input.setType("hidden");
        input.setName(prefix + name);
        input.setID(prefix + name);
        buffer.append(input.toString());
    }

    @Override
    public void displayView(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        BaseProperty prop = (BaseProperty) object.safeget(name);

        // Skip unset values.
        if (prop == null) {
            return;
        }

        Map<String, ListItem> map = getMap(context);
        if (prop instanceof ListProperty listProperty) {
            String separator = getSeparator();
            List<String> selectlist = listProperty.getList();
            List<String> newlist = new ArrayList<>();
            for (String value : selectlist) {
                newlist.add(XMLUtils.escapeElementText(getDisplayValue(value, name, map, context)));
            }
            buffer.append(StringUtils.join(newlist, separator));
        } else {
            buffer.append(XMLUtils.escapeElementText(getDisplayValue(prop.getValue(), name, map, context)));
        }
    }

    @Override
    public void displayEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        if (getDisplayType().equals(DISPLAYTYPE_INPUT)) {
            input input = new input();
            input.setAttributeFilter(new XMLAttributeValueFilter());
            BaseProperty prop = (BaseProperty) object.safeget(name);
            if (prop != null) {
                input.setValue(this.toFormString(prop));
            }
            input.setType("text");
            input.setSize(getSize());
            input.setName(prefix + name);
            input.setID(prefix + name);
            input.setDisabled(isDisabled());
            // This is a text alternative fallback to explain what the input is about. If the input has already been
            // labelled in another way, this fallback will be ignored by Assistive Techs.
            input.addAttribute("aria-label", localizePlainOrKey("core.model.xclass.editClassProperty.textAlternative",
                getTranslatedPrettyName(context)));
            buffer.append(input.toString());
        } else if (getDisplayType().equals(DISPLAYTYPE_RADIO) || getDisplayType().equals(DISPLAYTYPE_CHECKBOX)) {
            displayRadioEdit(buffer, name, prefix, object, context);
        } else {
            displaySelectEdit(buffer, name, prefix, object, context);
        }

        if (!getDisplayType().equals(DISPLAYTYPE_INPUT)) {
            org.apache.ecs.xhtml.input hidden = new input(input.hidden, prefix + name, "");
            hidden.setAttributeFilter(new XMLAttributeValueFilter());
            buffer.append(hidden);
        }
    }

    protected void displayRadioEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        List<String> list = getList(context);
        Map<String, ListItem> map = getMap(context);

        BaseProperty prop = (BaseProperty) object.safeget(name);
        List<String> selectlist = toList(prop);

        // Add the selected values that are not in the predefined list.
        for (String item : selectlist) {
            // The empty value means no selection when it's not in the predefined list. Both the radio and the checkbox
            // input support empty selection (unlike the select input which automatically selects the first value when
            // single selection is on) so we don't have to generate a radio/checkbox for the empty value.
            if (!StringUtils.isEmpty(item) && !list.contains(item)) {
                list.add(item);
            }
        }

        // Add options from Set
        int count = 0;
        for (Object rawvalue : list) {
            String value = getElementValue(rawvalue);
            String display = XMLUtils.escape(getDisplayValue(rawvalue, name, map, context));
            input radio = new input(
                (getDisplayType().equals(DISPLAYTYPE_RADIO) && !isMultiSelect()) ? input.radio : input.checkbox,
                prefix + name, value);
            radio.setAttributeFilter(new XMLAttributeValueFilter());
            radio.setID("xwiki-form-" + name + "-" + object.getNumber() + "-" + count);
            radio.setDisabled(isDisabled());

            if (selectlist.contains(value)) {
                radio.setChecked(true);
            }
            radio.addElement(display);

            buffer.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-")
                .append(XMLUtils.escape(name)).append('-').append(object.getNumber()).append('-')
                .append(count++).append("\">");
            buffer.append(radio.toString());
            buffer.append("</label>");
        }

        // We need a hidden input with an empty value to be able to clear the selected values when no value is selected
        // from the above radio/checkbox buttons.
        org.apache.ecs.xhtml.input hidden = new input(input.hidden, prefix + name, "");
        hidden.setAttributeFilter(new XMLAttributeValueFilter());
        hidden.setDisabled(isDisabled());
        buffer.append(hidden);
    }

    protected class MapComparator implements Comparator<String>
    {
        protected Map<String, ListItem> map;

        public MapComparator(Map<String, ListItem> map)
        {
            this.map = map;
        }

        @Override
        public int compare(String o1, String o2)
        {
            ListItem s1 = this.map.get(o1);
            ListItem s2 = this.map.get(o2);

            if ((s1 == null) && (s2 == null)) {
                return 0;
            }

            if (s1 == null) {
                return -1;
            }

            if (s2 == null) {
                return 1;
            }

            return s1.getValue().compareTo(s2.getValue());
        }
    }

    protected void displaySelectEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        select select = new select(prefix + name, 1);
        select.setAttributeFilter(new XMLAttributeValueFilter());
        select.setMultiple(isMultiSelect());
        select.setSize(getSize());
        select.setName(prefix + name);
        select.setID(prefix + name);
        select.setDisabled(isDisabled());
        // This is a text alternative fallback to explain what the select is about. If the select has already been
        // labelled in another way, this fallback will be ignored by Assistive Techs.
        select.addAttribute("aria-label", localizePlainOrKey("core.model.xclass.editClassProperty.textAlternative",
            getTranslatedPrettyName(context)));

        List<String> list = getList(context);
        Map<String, ListItem> map = getMap(context);

        String sort = getSort();
        if (!"none".equals(sort)) {
            if ("id".equals(sort)) {
                Collections.sort(list);
            }
            if ("value".equals(sort)) {
                Collections.sort(list, new MapComparator(map));
            }
        }

        List<String> selectlist = toList((BaseProperty) object.safeget(name));

        String defaultValue = getDefaultValue();

        // Add the selected values that are not in the predefined list.
        for (String item : selectlist) {
            if (!StringUtils.isEmpty(item) && !defaultValue.equals(item) && !list.contains(item)) {
                list.add(item);
            }
        }

        // Add default if not already part of the list
        if (!isMultiSelect() && !list.contains(defaultValue)) {
            String display =
                getDisplayValue(defaultValue, name, map, defaultValue.isEmpty() ? "---" : defaultValue, context);

            select.addElement(createOption("", display, selectlist));
        }

        // Add options from Set
        for (String rawvalue : list) {
            String value = getElementValue(rawvalue);
            String display = getDisplayValue(rawvalue, name, map, context);

            select.addElement(createOption(value, display, selectlist));
        }

        buffer.append(select.toString());
    }

    private option createOption(String value, String display, List<String> selectlist)
    {
        option option = new option(display, value);
        option.setAttributeFilter(new XMLAttributeValueFilter());
        option.addElement(XMLUtils.escape(display));
        if (selectlist.contains(value)) {
            option.setSelected(true);
        }

        return option;
    }

    public abstract List<String> getList(XWikiContext context);

    public abstract Map<String, ListItem> getMap(XWikiContext context);

    /**
     * {@link ListClass} does not produce only {@link ListProperty}s and this method allows to access the value as
     * {@link List} whatever property is actually storing it.
     * <p>
     * There is no guarantees the returned {@link List} will be modifiable.
     *
     * @param property the property created by this class
     * @return the {@link List} representation of this property
     * @since 6.2M1
     */
    public List<String> toList(BaseProperty<?> property)
    {
        List<String> list;

        if (property == null) {
            list = Collections.emptyList();
        } else if (property instanceof ListProperty listProperty) {
            list = listProperty.getList();
        } else {
            list = Arrays.asList(String.valueOf(property.getValue()));
        }

        return list;
    }

    /**
     * Set the passed {@link List} into the passed property.
     *
     * @param property the property to modify
     * @param list the list to set
     * @since 6.2M1
     */
    public void fromList(BaseProperty<?> property, List<String> list)
    {
        fromList(property, list, false);
    }

    /**
     * Set the passed {@link List} into the passed property.
     *
     * @param property the property to modify
     * @param list the list to set
     * @param filterEmptyValues if {@code true} filter out the empty values from the list.
     * @since 14.2RC1
     */
    protected void fromList(BaseProperty<?> property, List<String> list, boolean filterEmptyValues)
    {
        if (list == null && !(property instanceof ListProperty)) {
            property.setValue(null);
        } else {
            List<String> actualList;
            if (filterEmptyValues && list != null) {
                actualList = list.stream().filter(item -> !StringUtils.isEmpty(item)).toList();
            } else {
                actualList = list;
            }

            if (property instanceof ListProperty listProperty) {
                listProperty.setList(actualList);
            } else if (isMultiSelect()) {
                property.setValue(getStringFromList(actualList, getFirstSeparator()));
            } else {
                property.setValue(actualList.isEmpty() ? null : actualList.get(0));
            }
        }
    }

    @Override
    public <T extends EntityReference> void mergeProperty(BaseProperty<T> currentProperty,
        BaseProperty<T> previousProperty, BaseProperty<T> newProperty, MergeConfiguration configuration,
        XWikiContext context, MergeResult mergeResult)
    {
        // If it's not a multiselect then we don't have any special merge to do. We keep default StringProperty behavior
        // If not a free input assume it's not an ordered list
        if (isMultiSelect() && !DISPLAYTYPE_INPUT.equals(getDisplayType())
            && currentProperty instanceof ListProperty) {
            mergeNotOrderedListProperty(currentProperty, previousProperty, newProperty, configuration, context,
                mergeResult);

            return;
        }

        // Fallback on default ListProperty merging
        super.mergeProperty(currentProperty, previousProperty, newProperty, configuration, context, mergeResult);
    }

    protected <T extends EntityReference> void mergeNotOrderedListProperty(BaseProperty<T> currentProperty,
        BaseProperty<T> previousProperty, BaseProperty<T> newProperty, MergeConfiguration configuration,
        XWikiContext context, MergeResult mergeResult)
    {
        List<String> currentList = new LinkedList<>(toList(currentProperty));
        List<String> previousList = toList(previousProperty);
        List<String> newList = toList(newProperty);

        // Remove elements to remove
        if (previousList != null) {
            for (String element : previousList) {
                if (newList == null || !newList.contains(element)) {
                    currentList.remove(element);
                    mergeResult.setModified(true);
                }
            }
        }

        // Add missing elements
        if (newList != null) {
            for (String element : newList) {
                if ((previousList == null || !previousList.contains(element)) && !currentList.contains(element)) {
                    currentList.add(element);
                    mergeResult.setModified(true);
                }
            }
        }

        fromList(currentProperty, currentList);
    }
}
