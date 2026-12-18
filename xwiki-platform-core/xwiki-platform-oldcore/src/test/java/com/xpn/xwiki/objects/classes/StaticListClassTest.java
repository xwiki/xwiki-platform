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

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.ListProperty;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;

/**
 * Unit tests for {@link StaticListClass}.
 *
 * @version $Id$
 */
@OldcoreTest
@ReferenceComponentList
class StaticListClassTest
{
    /**
     * Static list values that contain HTML special characters that need to be escaped in the HTML display.
     */
    private static final List<String> VALUES_WITH_HTML_SPECIAL_CHARS = Arrays.asList("a<b>c", "1\"2'3", "x{y&z");

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @MockComponent
    private ContextualLocalizationManager contextualLocalizationManager;

    /**
     * Tests that {@link StaticListClass#getList} returns values sorted according to the property's sort option.
     */
    @Test
    void testGetListIsSorted()
    {
        StaticListClass listClass = new StaticListClass();
        listClass.setValues("a=A|c=D|d=C|b");

        assertEquals("[a, c, d, b]", listClass.getList(this.oldcore.getXWikiContext()).toString(),
            "Default order was not preserved.");
        listClass.setSort("none");
        assertEquals("[a, c, d, b]", listClass.getList(this.oldcore.getXWikiContext()).toString(),
            "Default order was not preserved.");
        listClass.setSort("id");
        assertEquals("[a, b, c, d]", listClass.getList(this.oldcore.getXWikiContext()).toString(),
            "Items were not ordered by ID.");
        listClass.setSort("value");
        assertEquals("[a, b, d, c]", listClass.getList(this.oldcore.getXWikiContext()).toString(),
            "Items were not ordered by value.");
    }

    /**
     * Tests that {@link StaticListClass#getMap} properly supports the values definition syntax:
     * <ul>
     * <li>values are separated by {@code |}</li>
     * <li>simple {@code key} entries are allowed, and the key is also used as the label</li>
     * <li>{@code key=a pretty label} is allowed</li>
     * <li>{@code key=label with = in it} is allowed</li>
     * <li>{@code key=label with \| in it} is allowed</li>
     * </ul>
     */
    @Test
    void testValuesSyntax()
    {
        StaticListClass listClass = new StaticListClass();
        listClass.setValues("a|b=B and B|c=<=C=>|d=d\\|D|e");

        Map<String, ListItem> result = listClass.getMap(this.oldcore.getXWikiContext());
        assertEquals(5, result.size(), "Proper splitting not supported");
        assertEquals("a", result.get("a").getValue(), "key syntax not supported");
        assertEquals("B and B", result.get("b").getValue(), "key=label syntax not supported");
        assertEquals("<=C=>", result.get("c").getValue(), "= in labels not supported");
        assertEquals("d|D", result.get("d").getValue(), "Escaped \\| in labels not supported");
    }

    /**
     * Tests that the list values are joined using the specified separator without being XML-encoded.
     *
     * @see "XWIKI-9680: Apostrophes in static list value are encoded on .display()"
     */
    @Test
    void testDisplayView()
    {
        ListProperty listProperty = new ListProperty();
        listProperty.setValue(VALUES_WITH_HTML_SPECIAL_CHARS);

        String propertyName = "foo";
        BaseObject object = new BaseObject();
        object.addField(propertyName, listProperty);

        StaticListClass staticListClass = new StaticListClass();
        staticListClass.setSeparator(" * ");
        staticListClass.setValues(VALUES_WITH_HTML_SPECIAL_CHARS.get(0) + '|' + VALUES_WITH_HTML_SPECIAL_CHARS.get(1)
            + '=' + StringUtils.reverse(VALUES_WITH_HTML_SPECIAL_CHARS.get(1)) + '|'
            + VALUES_WITH_HTML_SPECIAL_CHARS.get(2));
        assertEquals("a&#60;b>c * 3'2\"1 * x&#123;y&#38;z", staticListClass.displayView(propertyName, "", object, null));
    }

    /**
     * Tests the HTML output produced in edit mode.
     *
     * @param displayType the display type (input, radio, select, etc.)
     * @param selectedValues the selected values
     * @param expectedHTML the expected HTML output
     */
    private void testDisplayEdit(String displayType, List<String> selectedValues, String expectedHTML)
    {
        ListProperty listProperty = new ListProperty();
        listProperty.setValue(selectedValues);

        // Use special XML characters, even if they are not valid inside an XML name, just to test the XML escaping.
        String propertyName = "b&a<r";
        String prefix = "w>v";
        BaseObject object = new BaseObject();
        object.addField(propertyName, listProperty);

        StaticListClass staticListClass = new StaticListClass();
        staticListClass.setSize(7);
        StringBuilder values = new StringBuilder();
        for (String value : VALUES_WITH_HTML_SPECIAL_CHARS) {
            if (!values.isEmpty()) {
                values.append('|');
            }
            values.append(value).append('=').append(StringUtils.reverse(value));
        }
        staticListClass.setValues(values.toString());

        staticListClass.setDisplayType(displayType);
        assertEquals(expectedHTML, staticListClass.displayEdit(propertyName, prefix, object, null));
    }

    /**
     * Tests the 'input' display type.
     */
    @Test
    void testDisplayEditInput()
    {
        testDisplayEdit("input", VALUES_WITH_HTML_SPECIAL_CHARS, "<input size='7' id='w&#62;vb&#38;a&#60;r' "
            + "aria-label='Static List' "
            + "value='a&#60;b&#62;c|1&#34;2&#39;3|x&#123;y&#38;z' name='w&#62;vb&#38;a&#60;r' type='text'/>");
    }

    /**
     * Tests the 'select' display type.
     */
    @Test
    void testDisplayEditSelect()
    {
        String expectedHTML = "<select size='7' id='w&#62;vb&#38;a&#60;r' "
            + "aria-label='Static List' name='w&#62;vb&#38;a&#60;r'>"
            + "<option value='' label='---'>---</option>"
            + "<option value='a&#60;b&#62;c' label='c&#62;b&#60;a'>c&#62;b&#60;a</option>"
            + "<option selected='selected' value='1&#34;2&#39;3' label='3&#39;2&#34;1'>3&#39;2&#34;1</option>"
            + "<option value='x&#123;y&#38;z' label='z&#38;y&#123;x'>z&#38;y&#123;x</option>"
            + "</select><input name='w&#62;vb&#38;a&#60;r' type='hidden' value=''/>";
        testDisplayEdit("select", Arrays.asList(VALUES_WITH_HTML_SPECIAL_CHARS.get(1)), expectedHTML);
    }

    /**
     * Tests the 'radio' display type.
     */
    @Test
    void testDisplayEditRadio()
    {
        StringBuilder expectedHTML = new StringBuilder();
        expectedHTML.append("<div role='group' aria-label='Static List'>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-0\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-0' value='a&#60;b&#62;c'");
        expectedHTML.append(" name='w&#62;vb&#38;a&#60;r' type='radio'/>c&#62;b&#60;a</label>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-1\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-1' checked='checked' value='1&#34;2&#39;3' ");
        expectedHTML.append("name='w&#62;vb&#38;a&#60;r' type='radio'/>3&#39;2&#34;1</label>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-2\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-2' value='x&#123;y&#38;z'");
        expectedHTML.append(" name='w&#62;vb&#38;a&#60;r' type='radio'/>z&#38;y&#123;x</label>");
        expectedHTML.append("<input name='w&#62;vb&#38;a&#60;r' type='hidden' value=''/>");
        expectedHTML.append("</div>");
        testDisplayEdit("radio", Arrays.asList(VALUES_WITH_HTML_SPECIAL_CHARS.get(1)), expectedHTML.toString());
    }

    /**
     * Tests the 'checkbox' display type.
     */
    @Test
    void testDisplayEditCheckbox()
    {
        StringBuilder expectedHTML = new StringBuilder();
        expectedHTML.append("<div role='group' aria-label='Static List'>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-0\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-0' value='a&#60;b&#62;c'");
        expectedHTML.append(" name='w&#62;vb&#38;a&#60;r' type='checkbox'/>c&#62;b&#60;a</label>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-1\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-1' checked='checked' value='1&#34;2&#39;3' ");
        expectedHTML.append("name='w&#62;vb&#38;a&#60;r' type='checkbox'/>3&#39;2&#34;1</label>");
        expectedHTML.append("<label class=\"xwiki-form-listclass\" for=\"xwiki-form-b&#38;a&#60;r-0-2\">");
        expectedHTML.append("<input id='xwiki-form-b&#38;a&#60;r-0-2' value='x&#123;y&#38;z'");
        expectedHTML.append(" name='w&#62;vb&#38;a&#60;r' type='checkbox'/>z&#38;y&#123;x</label>");
        expectedHTML.append("<input name='w&#62;vb&#38;a&#60;r' type='hidden' value=''/>");
        expectedHTML.append("</div>");
        testDisplayEdit("checkbox", Arrays.asList(VALUES_WITH_HTML_SPECIAL_CHARS.get(1)), expectedHTML.toString());
    }

    /**
     * Tests the hidden display type.
     */
    @Test
    void testDisplayHidden()
    {
        ListProperty listProperty = new ListProperty();
        listProperty.setValue(VALUES_WITH_HTML_SPECIAL_CHARS);

        // Use special XML characters, even if they are not valid inside an XML name, just to test the XML escaping.
        String propertyName = "f<o&o";
        BaseObject object = new BaseObject();
        object.addField(propertyName, listProperty);

        assertEquals(
            "<input id='f&#60;o&#38;o' value='a&#60;b&#62;c|1&#34;2&#39;3|x&#123;y&#38;z' "
                + "name='f&#60;o&#38;o' type='hidden'/>",
            new StaticListClass().displayHidden(propertyName, "", object, null));
    }

    /**
     * Tests the suggest code generated when "use suggest" is set.
     */
    @Test
    void testDisplayEditWithSuggest()
    {
        ListProperty listProperty = new ListProperty();
        listProperty.setValue(VALUES_WITH_HTML_SPECIAL_CHARS);

        // Use special XML characters, even if they are not valid inside an XML name, just to test the XML escaping.
        String propertyName = "b&a<r";
        String prefix = "w>v";
        BaseObject object = new BaseObject();
        object.addField(propertyName, listProperty);

        StaticListClass staticListClass = new StaticListClass();
        BaseClass ownerClass = new BaseClass();
        ownerClass.setDocumentReference(new DocumentReference("xwiki", "ClassSpace", "ClassName"));
        staticListClass.setName(propertyName);
        staticListClass.setObject(ownerClass);
        staticListClass.setSize(7);
        StringBuilder values = new StringBuilder();
        for (String value : VALUES_WITH_HTML_SPECIAL_CHARS) {
            if (!values.isEmpty()) {
                values.append('|');
            }
            values.append(value).append('=').append(StringUtils.reverse(value));
        }
        staticListClass.setValues(values.toString());

        staticListClass.setDisplayType("input");
        staticListClass.setPicker(true);
        doReturn("/xwiki/bin/view/Main/WebHome").when(this.oldcore.getSpyXWiki()).getURL("Main.WebHome", "view",
            this.oldcore.getXWikiContext());
        String output = staticListClass.displayEdit(propertyName, prefix, object, this.oldcore.getXWikiContext());
        assertTrue(
            output.contains("new ajaxSuggest(this, &#123;script:&#34;/xwiki/bin/view/Main/WebHome?xpage=suggest&#38;"
                + "classname=ClassSpace.ClassName&#38;fieldname=b&#38;a&#60;r&#38;firCol=-&#38;"
                + "secCol=-&#38;&#34;, varname:&#34;input&#34;} )"));
    }
}
