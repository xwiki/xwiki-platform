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
package com.xpn.xwiki.internal.objects.classes;

import org.apache.ecs.xhtml.div;

import com.xpn.xwiki.internal.xml.XMLAttributeValueFilter;

/**
 * Wraps a set of related controls, such as the radio buttons or the checkboxes of a list property, in a group named
 * after the property. Assistive technologies then announce what the controls have in common before announcing the
 * controls themselves, instead of presenting a flat run of unrelated controls. This is the ARIA equivalent of a
 * {@code fieldset} element labelled by a {@code legend} element. The ARIA form is used because a property is always
 * displayed inside a caption structure provided by the surrounding sheet, so a {@code legend} would duplicate that
 * caption and every sheet wrapping a property display would have to be adapted.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public final class ControlGroupDisplayer
{
    private ControlGroupDisplayer()
    {
        // Utility class.
    }

    /**
     * @param content the markup of the controls to group, already escaped
     * @param label the name of the group, usually the translated pretty name of the property so that it matches the
     *     caption the surrounding sheet displays; no sheet labels the group itself, so this name is what assistive
     *     technologies announce when entering the group
     * @return the markup of the group wrapping the given content
     */
    public static String display(String content, String label)
    {
        div group = new div();
        group.setAttributeFilter(new XMLAttributeValueFilter());
        group.addAttribute("role", "group");
        group.addAttribute("aria-label", label);
        group.addElement(content);

        return group.toString();
    }
}
