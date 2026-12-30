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
package org.xwiki.tag.test.ui;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.tag.test.po.AddTagsPane;
import org.xwiki.tag.test.po.TagCloudPage;
import org.xwiki.tag.test.po.TagPage;
import org.xwiki.tag.test.po.TaggablePage;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.InlinePage;
import org.xwiki.test.ui.po.MessageBoxElement;

import static org.apache.commons.lang3.RandomStringUtils.secure;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Several tests for adding and removing tags to/from a wiki page.
 *
 * @version $Id$
 * @since 15.3RC1
 * @since 14.10.8
 */
@UITest(properties = {
    "xwikiDbHbmCommonExtraMappings=notification-filter-preferences.hbm.xml"
},
    extraJARs = {
        // It's currently not possible to install a JAR contributing a Hibernate mapping file as an Extension. Thus,
        // we need to provide the JAR inside WEB-INF/lib. See https://jira.xwiki.org/browse/XWIKI-19932
        "org.xwiki.platform:xwiki-platform-notifications-filters-default"
    }
)
class TagIT
{
    private TagPage tagPage;

    @BeforeEach
    void setUp(TestUtils setup, TestReference testReference) throws Exception
    {
        setup.loginAsSuperAdmin();
        // Create a new test page.
        setup.rest().delete(testReference);
        setup.rest().savePage(testReference, "", "");
    }

    /**
     * Adds and removes a tag.
     */
    @Test
    @Order(1)
    void addRemoveTag(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String tag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(tag));
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(tag));
        taggablePage.removeTag(tag);
        assertFalse(taggablePage.hasTag(tag));
    }

    /**
     * Open the add tag panel, cancel then open again the add tag panel and add a new tag.
     */
    @Test
    @Order(2)
    void cancelAddTag(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String firstTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(firstTag));
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(firstTag);
        addTagsPane.cancel();

        String secondTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(secondTag));
        addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(secondTag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(secondTag));
        assertFalse(taggablePage.hasTag(firstTag));
    }

    /**
     * Add many tags, check that editing the page inline preserves them, and remove one of them.
     */
    @Test
    @Order(3)
    void addManyRemoveOneTag(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String firstTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(firstTag));
        String secondTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(secondTag));

        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(firstTag + "," + secondTag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));

        // Editing the page inline preserves its tags. The page has no sheet so the Edit menu doesn't offer the inline
        // form.
        setup.gotoPage(testReference, "edit", "editor=inline");
        new InlinePage().clickSaveAndView();
        taggablePage = new TaggablePage();
        assertTrue(taggablePage.hasTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));

        assertTrue(taggablePage.removeTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));
    }

    /**
     * Tests that a tag can't be added twice to the same page.
     */
    @Test
    @Order(4)
    void addExistingTag(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String tag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(tag));
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(tag));

        addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertFalse(addTagsPane.add());
        addTagsPane.cancel();
    }

    /**
     * Add a tag that contains the pipe character, which is used to separate stored tags.
     */
    @Test
    @Order(5)
    void testAddTagContainingPipe(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String tag = secure().nextAlphanumeric(3) + "|" + secure().nextAlphanumeric(3);
        assertFalse(taggablePage.hasTag(tag));
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(tag));

        // Reload the page and test again.
        setup.gotoPage(testReference);
        taggablePage = new TaggablePage();
        assertTrue(taggablePage.hasTag(tag));
    }

    /**
     * @see <a href="https://jira.xwiki.org/browse/XWIKI-3843">XWIKI-3843</a>: Strip leading and trailing white
     *     spaces to tags when white space is not the separator
     */
    @Test
    @Order(6)
    void stripLeadingAndTrailingSpacesFromTags(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String firstTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(firstTag));
        String secondTag = secure().nextAlphanumeric(4);
        assertFalse(taggablePage.hasTag(secondTag));

        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags("   " + firstTag + " ,  " + secondTag + "    ");
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));
    }

    /**
     * @see <a href="https://jira.xwiki.org/browse/XWIKI-6549">XWIKI-6549</a>: Prevent adding new tags that are
     *     equal ignoring case with existing tags
     */
    @Test
    @Order(7)
    void testTagCaseIsIgnored(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String firstTag = "taG1";
        assertFalse(taggablePage.hasTag(firstTag));
        // Second tag is same as first tag but with different uppercase/lowercase chars.
        String secondTag = "Tag1";
        assertFalse(taggablePage.hasTag(secondTag));
        String thirdTag = "tag3";
        assertFalse(taggablePage.hasTag(thirdTag));

        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(firstTag + "," + thirdTag + "," + secondTag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(firstTag));
        assertFalse(taggablePage.hasTag(secondTag));
        assertTrue(taggablePage.hasTag(thirdTag));

        SpaceReference testSpace = testReference.getLastSpaceReference();
        String subPageTitle = "SubPage";
        DocumentReference otherPage = new DocumentReference(subPageTitle, testSpace);
        setup.createPage(otherPage, "Some content", subPageTitle);
        taggablePage = new TaggablePage();
        addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(secondTag);
        assertTrue(addTagsPane.add());
        assertFalse(taggablePage.hasTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));
        // The tag page doesn't sort the tagged pages, so their order depends on the database.
        List<String> expectedTaggedPages = List.of(subPageTitle, testSpace.getName());
        TagPage tagPage = taggablePage.clickOnTag(secondTag);
        assertEquals(expectedTaggedPages, tagPage.getTaggedPages().stream().sorted().toList());

        setup.gotoPage(testReference);
        taggablePage = new TaggablePage();
        tagPage = taggablePage.clickOnTag(firstTag);
        assertEquals(expectedTaggedPages, tagPage.getTaggedPages().stream().sorted().toList());
        tagPage = tagPage.renameTag(secondTag);
        assertEquals(expectedTaggedPages, tagPage.getTaggedPages().stream().sorted().toList());

        taggablePage = TaggablePage.gotoPage(testReference);
        assertFalse(taggablePage.hasTag(firstTag));
        assertTrue(taggablePage.hasTag(secondTag));
        assertTrue(taggablePage.hasTag(thirdTag));

        tagPage = taggablePage.clickOnTag(secondTag);
        assertEquals(expectedTaggedPages, tagPage.getTaggedPages().stream().sorted().toList());
        String tag4 = "tag4";
        tagPage = tagPage.renameTag(tag4);
        assertEquals(expectedTaggedPages, tagPage.getTaggedPages().stream().sorted().toList());
        taggablePage = TaggablePage.gotoPage(testReference);
        assertFalse(taggablePage.hasTag(firstTag));
        assertFalse(taggablePage.hasTag(secondTag));
        assertTrue(taggablePage.hasTag(thirdTag));
        assertTrue(taggablePage.hasTag(tag4));

        taggablePage = TaggablePage.gotoPage(otherPage);
        assertFalse(taggablePage.hasTag(firstTag));
        assertFalse(taggablePage.hasTag(secondTag));
        assertFalse(taggablePage.hasTag(thirdTag));
        assertTrue(taggablePage.hasTag(tag4));
    }

    @Test
    @Order(8)
    void addAndRenameTagFromTagPage(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String tag = "MyTag";
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(tag));
        this.tagPage = taggablePage.clickOnTag(tag);
        this.tagPage.renameTag("MyTagRenamed");
    }

    @Test
    @Order(9)
    void addAndDeleteTagFromTagPage(TestUtils setup, TestReference testReference)
    {
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        String tag = "MyTagToBeDeleted";
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(tag);
        assertTrue(addTagsPane.add());
        assertTrue(taggablePage.hasTag(tag));
        this.tagPage = taggablePage.clickOnTag(tag);
        this.tagPage.clickDeleteButton();
        this.tagPage.clickConfirmDeleteTag();
        assertTrue(this.tagPage.hasConfirmationMessage());
    }

    /**
     * Checks the tags returned by the default (exhaustive) right check strategy, which orders them by tag so that the
     * pages of an already returned tag don't need to be checked for the view right. Also checks that the
     * {@code suggest} template suggests these tags when called on a document that doesn't exist, since the template
     * queries the database with its own rights and not those of the context document.
     */
    @Test
    @Order(10)
    void getAllTags(TestUtils setup) throws Exception
    {
        DocumentReference page = new DocumentReference("xwiki", List.of("TagITAllTags"), "Page1");
        setup.rest().delete(page);
        setup.rest().addObject(page, "XWiki.TagClass", "tags", "AllTagsAlpha|AllTagsBeta");

        assertEquals("alpha=[true] beta=[true] missing=[false]", setup.executeWikiPlain(
            "{{velocity}}#set ($allTags = $xwiki.tag.getAllTags())"
            + "alpha=[$allTags.contains('AllTagsAlpha')] beta=[$allTags.contains('AllTagsBeta')] "
            + "missing=[$allTags.contains('NoSuchTag')]{{/velocity}}", Syntax.XWIKI_2_1));

        DocumentReference nonExistingPage = new DocumentReference("xwiki", List.of("TagITAllTags"), "NonExisting");
        String suggestions = setup.getString(setup.getPath(nonExistingPage, "view", null),
            Map.of("xpage", "suggest", "classname", "XWiki.TagClass", "fieldname", "tags", "firCol", "-",
                "secCol", "-", "input", "alltags"));
        // Type 3 is the result type of the suggestions for a property stored in a relational way, as the tags are.
        assertThat(suggestions, containsString("<results type=\"3\">"));
        assertThat(suggestions, containsString(">AllTagsAlpha</rs>"));
        assertThat(suggestions, containsString(">AllTagsBeta</rs>"));
    }

    /**
     * Tags a nested page and a terminal page and checks that the tag cloud of {@code Main.Tags} lists all their tags,
     * that a tag shared by both pages lists both of them, and that the tag cloud macro given their location and a
     * missing one lists their tags and warns only about the missing location.
     */
    @Test
    @Order(11)
    void tagCloudListsNestedAndTerminalTags(TestUtils setup, TestReference testReference) throws Exception
    {
        SpaceReference testSpace = testReference.getLastSpaceReference();
        String terminalPageTitle = "Terminal";
        DocumentReference terminalPage = new DocumentReference(terminalPageTitle, testSpace);
        setup.rest().savePage(terminalPage, "", terminalPageTitle);

        String nestedTag = "Nested" + secure().nextAlphanumeric(4);
        String terminalTag = "Terminal" + secure().nextAlphanumeric(4);
        String sharedTag = "Shared" + secure().nextAlphanumeric(4);

        // The test reference is a nested page (WebHome) while its sibling is a terminal page.
        TaggablePage taggablePage = TaggablePage.gotoPage(testReference);
        AddTagsPane addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(nestedTag + "," + sharedTag);
        assertTrue(addTagsPane.add());

        taggablePage = TaggablePage.gotoPage(terminalPage);
        addTagsPane = taggablePage.addTags();
        addTagsPane.setTags(terminalTag + "," + sharedTag);
        assertTrue(addTagsPane.add());

        TagCloudPage tagCloudPage = TagCloudPage.gotoPage();
        assertThat(tagCloudPage.getTags(), hasItems(nestedTag, terminalTag, sharedTag));

        TagPage sharedTagPage = tagCloudPage.clickTag(sharedTag);
        assertEquals(List.of(terminalPageTitle, testSpace.getName()),
            sharedTagPage.getTaggedPages().stream().sorted().toList());

        // The tag cloud macro shows the tags of an existing nested location and warns only about the missing one.
        DocumentReference tagCloudMacroPage = new DocumentReference("TagCloudMacro", testSpace);
        setup.rest().savePage(tagCloudMacroPage, String.format("{{tagcloud locations=\"%s,NoSuchLocation\"/}}",
            setup.serializeLocalReference(testSpace)), "");
        tagCloudPage = TagCloudPage.gotoPage(tagCloudMacroPage);
        assertThat(tagCloudPage.getTags(), hasItems(nestedTag, terminalTag, sharedTag));
        assertEquals(List.of("The location NoSuchLocation does not exist."),
            tagCloudPage.getMessageBoxes().stream().map(MessageBoxElement::getText).toList());
    }
}
