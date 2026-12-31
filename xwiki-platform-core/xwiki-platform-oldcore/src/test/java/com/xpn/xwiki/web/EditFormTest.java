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
package com.xpn.xwiki.web;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link EditForm}.
 *
 * @since 12.4RC1
 * @version $Id$
 */
class EditFormTest
{
    private HttpServletRequest httpRequest;

    private EditForm editForm;

    @BeforeEach
    void setup()
    {
        this.editForm = new EditForm();
        this.httpRequest = mock(HttpServletRequest.class);
        this.editForm.setRequest(httpRequest);
    }

    @Test
    void getContent()
    {
        when(this.httpRequest.getParameter("content")).thenReturn("My new content");
        this.editForm.readRequest();
        assertEquals("My new content", this.editForm.getContent());
    }

    @Test
    void getObjectPolicy()
    {
        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("updateOrCreate");
        this.editForm.readRequest();
        assertEquals(ObjectPolicyType.UPDATE_OR_CREATE, this.editForm.getObjectPolicy());

        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("");
        this.editForm.readRequest();
        assertNull(this.editForm.getObjectPolicy());

        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("foobar");
        this.editForm.readRequest();
        assertNull(this.editForm.getObjectPolicy());

        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("UPDATE");
        this.editForm.readRequest();
        assertNull(this.editForm.getObjectPolicy());

        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("update");
        this.editForm.readRequest();
        assertEquals(ObjectPolicyType.UPDATE, this.editForm.getObjectPolicy());
    }

    @Test
    void getUpdateOrCreateMap()
    {
        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("");
        Map<String, String[]> parameterMap = new HashMap<>();

        String[] paramValue1 = { "value1", "value2" };
        String[] paramValue2 = { "value1" };
        String[] paramValue3 = { "value2" };
        String[] emptyValue = {""};

        parameterMap.put("someParam", paramValue2);
        parameterMap.put("XWiki.XWikiRights_42_baz", paramValue1);
        parameterMap.put("XWiki.XWikiRights_0_foo", paramValue1);
        parameterMap.put("XWiki.XWikiRights_1_foo", paramValue2);
        parameterMap.put("XWiki.XWikiRights_1_bar", paramValue3);
        parameterMap.put("EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome_0_prop", paramValue1);
        parameterMap.put("Space.Some-Class_12_prop-erty", paramValue3);
        parameterMap.put("foobar_18_buz", paramValue1);
        parameterMap.put("foo_48bar_buz", paramValue1);
        parameterMap.put("A class.With\u00A0Some spaces_42_myProp", paramValue1);
        parameterMap.put("XWiki.XWikiRights_2_foo",  emptyValue);

        // This one is ambiguous (the page name could be WebHome or WebHome_0_Something): the first separator is used.
        parameterMap.put("MyClass_18_param.WebHome_0_Something_18_name", paramValue1);
        // The same name, but without ambiguity thanks to the escaping.
        parameterMap.put("MyClass_18_param.WebHome\\_0_Something_18_name", paramValue2);
        when(this.httpRequest.getParameterMap()).thenReturn(parameterMap);
        this.editForm.readRequest();
        assertEquals(Collections.emptyMap(), this.editForm.getUpdateOrCreateMap());

        when(this.httpRequest.getParameter("objectPolicy")).thenReturn("updateOrCreate");
        this.editForm.readRequest();

        Map<String, SortedMap<Integer, Map<String, String[]>>> expectedMap = new HashMap<>();
        TreeMap<Integer, Map<String, String[]>> treeMap = new TreeMap<>();
        treeMap.put(0, Collections.singletonMap("foo", paramValue1));
        treeMap.put(2, Collections.singletonMap("foo", emptyValue));
        treeMap.put(42, Collections.singletonMap("baz", paramValue1));
        Map<String, String[]> parametersValues = new HashMap<>();
        parametersValues.put("foo", paramValue2);
        parametersValues.put("bar", paramValue3);
        treeMap.put(1, parametersValues);
        expectedMap.put("XWiki.XWikiRights", treeMap);

        treeMap = new TreeMap<>();
        treeMap.put(0, Collections.singletonMap("Something_18_name", paramValue1));
        expectedMap.put("MyClass_18_param.WebHome", treeMap);

        treeMap = new TreeMap<>();
        treeMap.put(18, Collections.singletonMap("name", paramValue2));
        expectedMap.put("MyClass_18_param.WebHome_0_Something", treeMap);

        treeMap = new TreeMap<>();
        treeMap.put(0, Collections.singletonMap("prop", paramValue1));
        expectedMap.put("EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome", treeMap);

        treeMap = new TreeMap<>();
        treeMap.put(12, Collections.singletonMap("prop-erty", paramValue3));
        expectedMap.put("Space.Some-Class", treeMap);

        treeMap = new TreeMap<>();
        treeMap.put(42, Collections.singletonMap("myProp", paramValue1));
        expectedMap.put("A class.With\u00A0Some spaces", treeMap);

        assertEquals(expectedMap, this.editForm.getUpdateOrCreateMap());
    }

    @Test
    void getObject()
    {
        String[] value1 = {"value1"};
        String[] value2 = {"value2"};
        String[] value3 = {"value3"};
        when(this.httpRequest.getParameterMap()).thenReturn(Map.of(
            "Space.My_42_Class_0_plain", value1,
            "Space.My_42_Class_0_both", value1,
            "Space.My\\_42_Class_0_both", value2,
            "Space.My\\_42_Class_0_escaped", value2,
            "Space.My\\_42_Class_1_other", value3));
        this.editForm.readRequest();

        assertEquals(Map.of("plain", value1, "both", value2, "escaped", value2),
            this.editForm.getObject("Space.My_42_Class_0"));
        assertEquals(Map.of("other", value3), this.editForm.getObject("Space.My_42_Class_1"));
        assertEquals(Map.of(), this.editForm.getObject("Space.My_42_Class_2"));
        assertEquals(Map.of(), this.editForm.getObject("Space.Other_0"));
        assertEquals(Map.of(), this.editForm.getObject("notAnObject"));
    }

    @Test
    void getObjectsToAdd()
    {
        when(this.httpRequest.getParameterValues("addedObjects")).thenReturn(null);
        this.editForm.readRequest();
        assertEquals(Collections.emptyMap(), this.editForm.getObjectsToAdd());

        when(this.httpRequest.getParameterValues("addedObjects")).thenReturn(new String[] { "" });
        this.editForm.readRequest();
        assertEquals(Collections.emptyMap(), this.editForm.getObjectsToAdd());

        when(this.httpRequest.getParameterValues("addedObjects")).thenReturn(new String[] {
            "XWiki.XWikiRights_42",
            "XWiki.XWikiRights_02",
            "XWiki.XWikiRights_foo",
            "",
            "MyClass_18_param.WebHome_0_Something_18",
            "EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome_0",
            "XWiki.MyClass_1",
            "XWiki.XWikiRights_23",
            "Space.My\\_42_Class_7",
            "AnotherClass_010",
            "foo_18_22",
            "_29",
            "A class.With\u00A0Some spaces_42"
        });
        this.editForm.readRequest();

        Map<String, List<Integer>> expectedMap = new HashMap<>();
        expectedMap.put("XWiki.XWikiRights", Arrays.asList(42, 2, 23));
        expectedMap.put("XWiki.MyClass", Collections.singletonList(1));
        expectedMap.put("Space.My_42_Class", Collections.singletonList(7));
        expectedMap.put("MyClass_18_param.WebHome_0_Something", Collections.singletonList(18));
        expectedMap.put("EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome", Collections.singletonList(0));
        expectedMap.put("A class.With\u00A0Some spaces", Collections.singletonList(42));
        assertEquals(expectedMap, this.editForm.getObjectsToAdd());
    }

    @Test
    void getObjectsToRemove()
    {
        when(this.httpRequest.getParameterValues("deletedObjects")).thenReturn(null);
        this.editForm.readRequest();
        assertEquals(Collections.emptyMap(), this.editForm.getObjectsToRemove());

        when(this.httpRequest.getParameterValues("deletedObjects")).thenReturn(new String[] { "" });
        this.editForm.readRequest();
        assertEquals(Collections.emptyMap(), this.editForm.getObjectsToRemove());

        when(this.httpRequest.getParameterValues("deletedObjects")).thenReturn(new String[] {
            "XWiki.XWikiRights_42",
            "XWiki.XWikiRights_02",
            "XWiki.XWikiRights_foo",
            "",
            "MyClass_18_param.WebHome_0_Something_18",
            "EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome_0",
            "XWiki.MyClass_1",
            "XWiki.XWikiRights_23",
            "Space.My\\_42_Class_7",
            "AnotherClass_010",
            "foo_18_22",
            "_29",
            "A class.With\u00A0Some spaces_42"
        });
        this.editForm.readRequest();

        Map<String, List<Integer>> expectedMap = new HashMap<>();
        expectedMap.put("XWiki.XWikiRights", Arrays.asList(42, 2, 23));
        expectedMap.put("XWiki.MyClass", Collections.singletonList(1));
        expectedMap.put("Space.My_42_Class", Collections.singletonList(7));
        expectedMap.put("MyClass_18_param.WebHome_0_Something", Collections.singletonList(18));
        expectedMap.put("EditIT.saveActionValidatesWhenXValidateIsPresent.WebHome", Collections.singletonList(0));
        expectedMap.put("A class.With\u00A0Some spaces", Collections.singletonList(42));
        assertEquals(expectedMap, this.editForm.getObjectsToRemove());
    }
}