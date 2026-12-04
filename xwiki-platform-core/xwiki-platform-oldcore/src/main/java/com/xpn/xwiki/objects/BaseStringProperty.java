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
package com.xpn.xwiki.objects;

import java.util.Objects;

import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.xwiki.properties.ConverterManager;

import com.xpn.xwiki.web.Utils;

/**
 * Base string XProperty which all types of string XProperties extend. $Id$
 */
public class BaseStringProperty extends BaseProperty
{
    private static final long serialVersionUID = 1L;

    /**
     * The value of the string.
     */
    private String value;

    @Override
    public String getValue()
    {
        return sanitizeValue(this.value);
    }

    /**
     * {@inheritDoc}
     * @return an empty string instead of {@code null} when the data is sensitive.
     * @see BaseProperty#getObfuscatedValue()
     */
    @Override
    public Object getObfuscatedValue()
    {
        return sanitizeValue((String) super.getObfuscatedValue());
    }

    private String sanitizeValue(String value)
    {
        // A null String does not make much sense (the whole property would not be in the xobject in that case) and we
        // have to make sure something saved as empty string will come back as such in Oracle (which has a very
        // annoying "empty string is stored as null" behavior)
        return value != null ? value : "";
    }

    @Override
    public void setValue(Object value)
    {
        // Convert the value to a String, whatever its type.
        String stringValue;
        if (value instanceof String string) {
            stringValue = string;
        } else {
            stringValue = getConverterManager().convert(String.class, value);
        }

        if (!isValueDirty() && !Strings.CS.equals(stringValue, getValue())) {
            setValueDirty(true);
        }

        this.value = stringValue;
    }

    @Override
    public String toText()
    {
        return getValue();
    }

    @Override
    public boolean equals(Object obj)
    {
        // Same Java object, they sure are equal.
        if (this == obj) {
            return true;
        }

        if (!super.equals(obj)) {
            return false;
        }

        if (!(obj instanceof BaseStringProperty)) {
            return false;
        }

        return Objects.equals(this.getValue(), ((BaseStringProperty) obj).getValue());
    }

    @Override
    public int hashCode()
    {
        HashCodeBuilder builder = new HashCodeBuilder();

        builder.appendSuper(super.hashCode());
        builder.append(getValue());

        return builder.toHashCode();
    }

    @Override
    public BaseStringProperty clone()
    {
        return (BaseStringProperty) super.clone();
    }

    @Override
    public BaseStringProperty clone(boolean detach)
    {
        return (BaseStringProperty) super.clone(detach);
    }

    @Override
    protected void cloneInternal(BaseProperty clone)
    {
        BaseStringProperty property = (BaseStringProperty) clone;
        property.setValue(getValue());
    }

    /**
     * Used to resolve a string into a proper Document Reference using the current document's reference to fill the
     * blanks.
     */
    private static ConverterManager getConverterManager()
    {
        return Utils.getComponent(ConverterManager.class);
    }
}
