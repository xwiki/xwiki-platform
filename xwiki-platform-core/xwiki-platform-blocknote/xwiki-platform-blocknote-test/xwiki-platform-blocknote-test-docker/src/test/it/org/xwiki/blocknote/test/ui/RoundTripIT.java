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
package org.xwiki.blocknote.test.ui;

import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.blocknote.test.po.BlockNoteEditor;
import org.xwiki.blocknote.test.po.BlockNoteInplaceEditPage;
import org.xwiki.blocknote.test.po.BlockNoteRichTextArea;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.editor.WikiEditPage;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Edit and save to check that the wiki syntax is preserved.
 *
 * @version $Id$
 * @since 18.1.0RC1
 */
class RoundTripIT extends AbstractBlockNoteIT
{
    @Test
    @Order(1)
    void textFormat(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            one **two** //three// __four__ --five-- ,,six,, ^^seven^^ ##eight## nine

            __//--**,,##^^all^^##,,**--//__""",
            // The content is modified on save:
            // * the order of the nested styles is normalized because the editor stores text styles in a flat structure
            """
                one **two** //three// __four__ --five-- ,,six,, ^^seven^^ ##eight## nine

                **//__--^^,,##all##,,^^--__//**""");
    }

    @Test
    @Order(2)
    void customParameters(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (% data-bar="foo" %)
            one (% data-foo="bar" %)two(%%) three""");
    }

    @Test
    @Order(3)
    void headings(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            = Heading 1 with **bold** and //italic// =

            == Heading 2 ==

            (% id="HTest" %)
            === Heading 3 ===

            ==== Heading 4 ====

            ===== Heading 5 =====

            ====== Heading 6 ======""");
    }

    @Test
    @Order(4)
    void emptyLines(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            first


            second""");
    }

    @Test
    @Order(5)
    void verbatim(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            one {{{**two**}}} three (% data-foo="bar" %){{{__four__}}}(%%) five

            {{{
            not **bold**
            }}}

            (% data-color="green" data-xwiki-verbatim-language="json" %)
            {{{
            {"value": "no [[link]]"}
            }}}""",
            // The content is modified on save:
            // * XWiki doesn't render properly an inline verbatim block with parameters (it looks like the XWiki 2.1
            // renderer expects the parameters to be on a separate Format block, otherwise it thinks the inline verbatim
            // block is standalone)
            """
                one {{{**two**}}} three (% data-foo="bar" %)
                {{{__four__}}} five

                {{{
                not **bold**
                }}}

                (% data-color="green" data-xwiki-verbatim-language="json" %)
                {{{
                {"value": "no [[link]]"}
                }}}""");
    }

    @Test
    @Order(6)
    void blockquote(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (% data-foo="bar" %)
            >line1
            >lineOne
            >>line2
            >>lineTwo
            >>>line3
            >>>lineThree
            >>line4
            >>lineFour""");
    }

    @Test
    @Order(7)
    void unorderedList(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            * one
            (% data-version="3.2" %)
            ** two(((
            = Heading =

            Paragraph
            )))
            *** three
            * done""");
    }

    @Test
    @Order(8)
    void orderedList(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (% data-foo="bar" start="5" %)
            1. one(((
            = Heading =

            Paragraph
            )))
            11. two
            111. three
            1. done""");
    }

    @Test
    @Order(9)
    void definitionList(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (% data-type="user" %)
            ; name
            : John
            ; age
            : 27""");
    }

    @Test
    @Order(10)
    void table(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            |(% rowspan="2" %)one|two|three
            |(% colspan="2" %)four

            (% data-sortable="true" %)
            |=(% data-foo="bar" %)|=One|=Two
            |=Three|1.3|2.3
            |=Four|1.4|(% data-type="number" %)2.4

            |=Color|(% style="background-color:green;width:64px;padding:6px" %)green
            |=Shape|circle""",
            // The content is modified on save:
            // * table cell parameters are lost (because the editor doesn't treat table cell as blocks, so there's no
            // clean way to attach metadata)
            //
            // Note also that table cells currently accept only inline content. We'll have to update the test when this
            // is fixed.
            """
                |(% rowspan="2" %)one|two|three
                |(% colspan="2" %)four

                (% data-sortable="true" %)
                |=|=One|=Two
                |=Three|1.3|2.3
                |=Four|1.4|2.4

                |=Color|(% style="background-color:green;width:64px" %)green
                |=Shape|circle""");
    }

    @Test
    @Order(11)
    void link(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference,
            """
                begin https://www.xwiki.org [[label>>Some.Page||queryString="foo=bar" anchor="Heading"]] attach:file.pdf [[Other.Page]] end

                [[styled **text**>>path:/Some/Page||class="special-link" data-foo="bar"]]""");
    }

    @Test
    @Order(12)
    void image(TestUtils setup, TestReference testReference)
    {
        // Note that inline images are currently not supported by BlockNote.
        roundTrip(setup, testReference,
            """
                [[Carol>>image:Path.To.Carol@avatar.png||class="avatar" data-user-reference="XWiki.Carol" height="100" alt="Carol's avatar" width="150" data-xwiki-image-style-alignment="center"]]

                image:icon:accept""");
    }

    @Test
    @Order(13)
    void div(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (((
            group

            (% id="test" %)
            (((
            nested
            )))
            )))""");
    }

    @Test
    @Order(14)
    void horizontalLine(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            one

            ----

            two""");
    }

    @Test
    @Order(15)
    void macro(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            before

            one {{html clean="false"}}two{{/html}} three

            empty {{html/}} macro

            {{velocity wiki="true"}}
            > quoted text
            {{/velocity}}

            {{include reference="Missing.Page"/}}

            {{info Title="My title" cssClass="test"}}
            My content.

            {{error}}
            Some error

            {{warning title="Final warning"}}
            and a warning.
            {{/warning}}
            {{/error}}
            {{/info}}

            after""");
    }

    @Test
    @Order(16)
    void codeBlock(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            {{{
            no language
            }}}

            (% data-xwiki-verbatim-language="java" %)
            {{{
            public class Test
            {
                /**
                 * **not bold** [[not a link]] {{not a macro}} ~escape
                 */

                private int count;
            }
            }}}

            (% data-xwiki-verbatim-language="velocity" %)
            {{{
            #set ($unsupported = 'language')
            }}}

            (% data-xwiki-verbatim-language="text" %)
            {{{
            plain text
            }}}

            {{{no new lines}}}""",
            // The content is modified on save:
            // * "text" is the default code block language so it is not saved
            """
                {{{
                no language
                }}}

                (% data-xwiki-verbatim-language="java" %)
                {{{
                public class Test
                {
                    /**
                     * **not bold** [[not a link]] {{not a macro}} ~escape
                     */

                    private int count;
                }
                }}}

                (% data-xwiki-verbatim-language="velocity" %)
                {{{
                #set ($unsupported = 'language')
                }}}

                {{{
                plain text
                }}}

                {{{no new lines}}}""");
    }

    @Test
    @Order(17)
    void codeMacro(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            {{code language="java" layout="linenumbers"}}
            public class Test
            {
                private int count;
            }
            {{/code}}

            {{code}}
            no language
            {{/code}}

            {{code language="text"}}
            plain text
            {{/code}}

            {{code language="java" source="string:int count = 0;"/}}

            Inline {{code language="java"}}int count = 0;{{/code}} code.""");
    }

    @Test
    @Order(18)
    void colors(TestUtils setup, TestReference testReference)
    {
        roundTrip(setup, testReference, """
            (% style="color:navy;background-color:yellow" %)
            named colors

            (% style="background-color:#f1e5df" %)
            palette color

            (% style="color:#fff;background-color:#000" %)
            = Heading =

            (% style="color:red;font-weight:bold" %)
            mixed declarations

            one (% style="color:#fff;background-color:#000" %)two(%%) three""",
            // The content is modified on save:
            // * the BlockNote renderer parses the style parameter with a CSS parser, which normalizes hexadecimal colors
            // to rgb() and the other declarations to "name: value"
            // * the colors named like the colors of the editor palette (yellow, red) are saved as rgb(), so that the
            // editor doesn't display them as the palette colors
            // * the colors are moved after the other style declarations
            //
            // The editor palette colors are saved as they are, because the editor saves them as hexadecimal colors.
            """
                (% style="color:navy;background-color:rgb(255, 255, 0)" %)
                named colors

                (% style="background-color:#f1e5df" %)
                palette color

                (% style="color:rgb(255, 255, 255);background-color:rgb(0, 0, 0)" %)
                = Heading =

                (% style="font-weight: bold;color:rgb(255, 0, 0)" %)
                mixed declarations

                one (% style="color:rgb(255, 255, 255);background-color:rgb(0, 0, 0)" %)two(%%) three""");
    }

    /**
     * Insert the provided content in the provided page (testReference), edit the page with blocknote, save it back, and
     * verify that the content is not altered. If you expect the content to be modified, see
     * {@link #roundTrip(TestUtils, TestReference, String, String)}.
     *
     * @param setup the test setup
     * @param testReference the reference of the page to edit
     * @param content the initial content of the document
     * @see #roundTrip(TestUtils, TestReference, String, String)
     */
    private void roundTrip(TestUtils setup, TestReference testReference, String content)
    {
        roundTrip(setup, testReference, content, content);
    }

    /**
     * Insert the provided content (contentBefore) in the provided page (testReference), edit the page with blocknote, 
     * save it back, and
     * verify that the content is matching expectations (contentAfter). If you expect the content to be unaltered, 
     * see {@link #roundTrip(TestUtils, TestReference, String)}
     *
     * @param setup the test setup
     * @param testReference the reference of the page to edit
     * @param contentBefore the initial content
     * @param contentAfter the expected final content
     * @see #roundTrip(TestUtils, TestReference, String)
     */
    private void roundTrip(TestUtils setup, TestReference testReference, String contentBefore, String contentAfter)
    {
        setup.createPage(testReference, contentBefore, "");
        BlockNoteInplaceEditPage page = new BlockNoteInplaceEditPage().editInplace();

        BlockNoteEditor editor = page.getContentEditor();
        BlockNoteRichTextArea textArea = editor.getRichTextArea();
        textArea.appendParagraph("end").waitUntilTextContains("end");

        page.save();
        WikiEditPage wikiEditor = page.editWiki();
        String ending = """


            end""";
        String content = wikiEditor.getContent();
        assertThat("The content inserted through the editor is missing.", content, endsWith(ending));
        assertEquals(contentAfter, Strings.CS.removeEnd(content, ending));
    }
}
