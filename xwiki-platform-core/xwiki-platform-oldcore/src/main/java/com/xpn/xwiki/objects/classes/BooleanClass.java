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

import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.ecs.xhtml.div;
import org.apache.ecs.xhtml.input;
import org.apache.ecs.xhtml.label;
import org.apache.ecs.xhtml.option;
import org.apache.ecs.xhtml.select;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.stability.Unstable;
import org.xwiki.xml.XMLUtils;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.internal.xml.XMLAttributeValueFilter;
import com.xpn.xwiki.objects.BaseCollection;
import com.xpn.xwiki.objects.BaseProperty;
import com.xpn.xwiki.objects.IntegerProperty;
import com.xpn.xwiki.objects.meta.PropertyMetaClass;

public class BooleanClass extends PropertyClass
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BooleanClass.class);

    /**
     * The type used as a hint to find the class.
     * @since 18.2.0RC1
     */
    @Unstable
    public static final String PROPERTY_TYPE = "Boolean";

    /**
     * Display value showing the property as a "yes/no" label. Usable as a display type.
     * @since 18.6.0RC1
     */
    public static final String DISPLAY_YESNO = "yesno";

    /**
     * Display value using a select box. Usable both as a display type and as a form (edit) type.
     * @since 18.6.0RC1
     */
    public static final String DISPLAY_SELECT = "select";

    /**
     * Display value using a checkbox. Usable both as a display type and as a form (edit) type.
     * @since 18.6.0RC1
     */
    public static final String DISPLAY_CHECKBOX = "checkbox";

    /**
     * Display value using radio buttons. Usable as a form (edit) type.
     * @since 18.6.0RC1
     */
    public static final String DISPLAY_RADIO = "radio";

    private static final long serialVersionUID = 1L;

    private static final String XCLASSNAME = "boolean";

    /**
     * Other string values that might be used to represent "true" values.
     */
    private static final Pattern TRUE_PATTERN = Pattern.compile("yes|true", Pattern.CASE_INSENSITIVE);

    /**
     * Other string values that might be used to represent "false" values.
     */
    private static final Pattern FALSE_PATTERN = Pattern.compile("no|false", Pattern.CASE_INSENSITIVE);
    
    public BooleanClass(PropertyMetaClass wclass)
    {
        super(XCLASSNAME, PROPERTY_TYPE, wclass);
    }

    public BooleanClass()
    {
        this(null);
        setDisplayFormType(DISPLAY_SELECT);
    }

    public void setDisplayType(String type)
    {
        setStringValue("displayType", type);
    }

    public String getDisplayType()
    {
        String dtype = getStringValue("displayType");
        if ((dtype == null) || (dtype.isEmpty())) {
            return DISPLAY_YESNO;
        }
        return dtype;
    }

    public String getDisplayFormType()
    {
        String dtype = getStringValue("displayFormType");
        if ((dtype == null) || (dtype.isEmpty())) {
            return DISPLAY_RADIO;
        }
        return dtype;
    }

    public void setDisplayFormType(String type)
    {
        setStringValue("displayFormType", type);
    }

    public void setDefaultValue(int dvalue)
    {
        setIntValue("defaultValue", dvalue);
    }

    public int getDefaultValue()
    {
        return getIntValue("defaultValue", -1);
    }

    @Override
    public BaseProperty fromString(String value) throws XWikiException
    {
        BaseProperty property = newProperty();
        Number nvalue = null;
        if (StringUtils.isNotEmpty(value)) {
            if (StringUtils.isNumeric(value)) {
                nvalue = Integer.valueOf(value);
            } else if (TRUE_PATTERN.matcher(value).matches()) {
                nvalue = 1;
            } else if (FALSE_PATTERN.matcher(value).matches()) {
                nvalue = 0;
            }
        }
        // We don't return null if there's no value, since the BooleanProperty really works that way
        property.setValue(nvalue);
        return property;
    }

    @Override
    public BaseProperty newProperty()
    {
        BaseProperty property = new IntegerProperty();
        property.setName(getName());
        return property;
    }

    @Override
    public String getPropertyType()
    {
        return PROPERTY_TYPE;
    }

    @Override
    public void displayView(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        IntegerProperty prop = (IntegerProperty) object.safeget(name);
        if (prop == null) {
            return;
        }

        Integer iValue = (Integer) prop.getValue();
        if (iValue != null) {
            int value = iValue.intValue();
            buffer.append(XMLUtils.escapeElementText(getDisplayValue(value)));
        }
    }

    private int getValue(String name, BaseCollection object)
    {
        IntegerProperty prop = (IntegerProperty) object.safeget(name);
        if (prop != null) {
            Integer ivalue = (Integer) prop.getValue();
            if (ivalue != null) {
                return ivalue.intValue();
            }
        }

        return getDefaultValue();
    }

    @Override
    public void displayEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        String displayFormType = getDisplayFormType();

        if (DISPLAY_CHECKBOX.equals(getDisplayType())) {
            displayFormType = DISPLAY_CHECKBOX;
        }

        if (DISPLAY_CHECKBOX.equals(displayFormType)) {
            displayCheckboxEdit(buffer, name, prefix, object, context);
        } else if (DISPLAY_SELECT.equals(displayFormType)) {
            displaySelectEdit(buffer, name, prefix, object, context);
        } else {
            displayRadioEdit(buffer, name, prefix, object, context);
        }
    }

    public void displaySelectEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        select select = new select(prefix + name, 1);
        select.setAttributeFilter(new XMLAttributeValueFilter());
        select.setName(prefix + name);
        select.setID(prefix + name);
        select.setDisabled(isDisabled());
        // This is a text alternative fallback to explain what the select is about. If the select has already been
        // labelled in another way, this fallback will be ignored by Assistive Techs.
        select.addAttribute("aria-label", localizePlainOrKey("core.model.xclass.editClassProperty.textAlternative",
            getTranslatedPrettyName(context)));

        String string0 = getDisplayValue(0);
        String string1 = getDisplayValue(1);
        int nb1 = 1;
        int nb2 = 2;

        option[] options;

        if (getDefaultValue() == -1) {
            options = new option[] { new option("---", ""), new option(string1, "1"), new option(string0, "0") };
            options[0].addElement("---");
            options[1].addElement(XMLUtils.escape(string1));
            options[2].addElement(XMLUtils.escape(string0));
        } else {
            options = new option[] { new option(string1, "1"), new option(string0, "0") };
            options[0].addElement(XMLUtils.escape(string1));
            options[1].addElement(XMLUtils.escape(string0));
            nb1 = 0;
            nb2 = 1;
        }

        for (option option : options) {
            option.setAttributeFilter(new XMLAttributeValueFilter());
        }

        int value = getValue(name, object);
        switch (value) {
            case 1 -> options[nb1].setSelected(true);
            case 0 -> options[nb2].setSelected(true);
            default -> options[0].setSelected(true);
        }

        select.addElement(options);
        buffer.append(select.toString());
    }

    public void displayRadioEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        String stringNone = getDisplayValue(2);
        String stringTrue = getDisplayValue(1);
        String stringFalse = getDisplayValue(0);
        div[] inputs;

        input radioNone = new input(input.radio, prefix + name, "");
        radioNone.setAttributeFilter(new XMLAttributeValueFilter());
        input radioTrue = new input(input.radio, prefix + name, "1");
        radioTrue.setAttributeFilter(new XMLAttributeValueFilter());
        input radioFalse = new input(input.radio, prefix + name, "0");
        radioFalse.setAttributeFilter(new XMLAttributeValueFilter());
        radioNone.setDisabled(isDisabled());
        radioTrue.setDisabled(isDisabled());
        radioFalse.setDisabled(isDisabled());
        label labelNone = new label();
        labelNone.setAttributeFilter(new XMLAttributeValueFilter());
        label labelTrue = new label();
        labelTrue.setAttributeFilter(new XMLAttributeValueFilter());
        label labelFalse = new label();
        labelFalse.setAttributeFilter(new XMLAttributeValueFilter());
        div divNone = new div();
        divNone.setAttributeFilter(new XMLAttributeValueFilter());
        div divTrue = new div();
        divTrue.setAttributeFilter(new XMLAttributeValueFilter());
        div divFalse = new div();
        divFalse.setAttributeFilter(new XMLAttributeValueFilter());
        labelNone.addElement(radioNone);
        labelNone.addElement(XMLUtils.escape(stringNone));
        divNone.addElement(labelNone);
        labelTrue.addElement(radioTrue);
        labelTrue.addElement(XMLUtils.escape(stringTrue));
        divTrue.addElement(labelTrue);
        labelFalse.addElement(radioFalse);
        labelFalse.addElement(XMLUtils.escape(stringFalse));
        divFalse.addElement(labelFalse);

        radioNone.setID(prefix + name + "_none");
        labelNone.setFor(prefix + name + "_none");

        radioTrue.setID(prefix + name);
        labelTrue.setFor(prefix + name);

        radioFalse.setID(prefix + name + "_false");
        labelFalse.setFor(prefix + name + "_false");

        if (getDefaultValue() == -1) {
            inputs = new div[] { divNone, divTrue, divFalse };
        } else {
            inputs = new div[] { divTrue, divFalse };
        }

        int value = getValue(name, object);
        switch (value) {
            case 1 -> radioTrue.setChecked(true);
            case 0 -> radioFalse.setChecked(true);
            default -> radioNone.setChecked(true);
        }

        StringBuilder groupContent = new StringBuilder();
        for (div input : inputs) {
            groupContent.append(input.toString());
        }

        buffer.append(displayControlGroup(groupContent.toString(), context));
    }

    public void displayCheckboxEdit(StringBuffer buffer, String name, String prefix, BaseCollection object,
        XWikiContext context)
    {
        org.apache.ecs.xhtml.input check = new input(input.checkbox, prefix + name, 1);
        check.setAttributeFilter(new XMLAttributeValueFilter());
        check.setID(prefix + name);
        check.setDisabled(isDisabled());
        // If the (visible) checkbox is unchecked, it will not post anything back so the hidden input by the same
        // name will post back 0 and the save function will save the first entry it finds.
        org.apache.ecs.xhtml.input checkNo = new input(input.hidden, prefix + name, 0);
        checkNo.setAttributeFilter(new XMLAttributeValueFilter());

        check.setChecked(getValue(name, object) == 1);

        buffer.append(check.toString());
        buffer.append(checkNo.toString());
    }

    /**
     * Search for an internationalizable display text for the current value. The search process is:
     * <ol>
     * <li>let V = the internal value of the option, 0 1 or 2, T = the value of the displayType meta-property, and D =
     * the displayed value</li>
     * <li>if a message with the key <fieldFullName>_<V> exists, return it as D</li>
     * <li>else, if a message with the key <T>_<V> exists, return it as D</li>
     * <li>else return V if V is 0 or 1, or --- if V is 2 (undecided)</li>
     * </ol>
     *
     * @param value The internal value.
     * @return The text that should be displayed, representing a human-understandable name for the internal value.
     */
    private String getDisplayValue(int value)
    {
        try {
            // <classname>_<property>_<value>
            String key = getFieldFullName() + "_" + value;
            String result = localizePlain(key);
            if (result == null) {
                // <display type>_<value>
                key = getDisplayType() + "_" + value;
                result = localizePlain(key);
                if (result == null) {
                    // Just return the value
                    if (value == 2) {
                        result = "---";
                    } else {
                        result = "" + value;
                    }
                }
            }
            return result;
        } catch (Exception e) {
            LOGGER.warn("Failed to get the display value of [{}] for property [{}]. Root cause is [{}]", value,
                getFieldFullName(), ExceptionUtils.getRootCauseMessage(e));
            return "" + value;
        }
    }
}
