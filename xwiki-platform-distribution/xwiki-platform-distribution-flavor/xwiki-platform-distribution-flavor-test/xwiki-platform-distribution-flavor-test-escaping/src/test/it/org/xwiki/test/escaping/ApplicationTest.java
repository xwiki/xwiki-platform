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
package org.xwiki.test.escaping;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.xwiki.test.escaping.framework.AbstractEscapingTest;
import org.xwiki.test.escaping.framework.AbstractVelocityEscapingTest;
import org.xwiki.test.escaping.framework.ArchiveFiles;
import org.xwiki.test.escaping.framework.EscapingError;
import org.xwiki.test.escaping.framework.XMLEscapingValidator;
import org.xwiki.validator.ValidationError;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;


/**
 * Runs automatically generated escaping tests for all the XWiki documents of the flavor.
 * <p>
 * The following configuration properties are supported (set in maven):
 * <ul>
 * <li>pathToDocuments: the directory where the documents of the flavor are exported</li>
 * </ul></p>
 * 
 * @version $Id$
 * @since 2.5M1
 */
class ApplicationTest extends AbstractVelocityEscapingTest
{
    /**
     * Create new ApplicationTest for all *.xml files in subdirectories.
     */
    ApplicationTest()
    {
        super(Pattern.compile(".+/.+\\.xml"));
    }

    @BeforeAll
    static void init()
    {
        // for tests using "language" parameter
        AbstractEscapingTest.setMultiLanguageMode(true);

        AbstractEscapingTest.warmUpCodeHighlighting();
    }

    @AfterAll
    static void shutdown()
    {
        // restore single language mode
        AbstractEscapingTest.setMultiLanguageMode(false);
    }

    @TestFactory
    Stream<DynamicTest> documents() throws IOException
    {
        // NOTE: results in other skins seem to be the same as in flamingo
        return ArchiveFiles.createTests(System.getProperty("pathToDocuments"), ApplicationTest::new).stream()
            .map(test -> dynamicTest(test.toString(), () -> test.testParameterEscaping("flamingo")));
    }

    /**
     * Run the tests for all parameters for given skin.
     * 
     * @param skin skin to use
     */
    private void testParameterEscaping(String skin)
    {
        // skip the test if there are no parameters to test
        assumeTrue(!this.userInput.isEmpty());

        // The documents are exported as <space>/.../<page>[.<language>].xml
        List<String> spaces = List.of(StringUtils.split(StringUtils.substringBeforeLast(this.name, "/"), '/'));
        String fileName = StringUtils.substringAfterLast(this.name, "/");
        String page = fileName.replaceAll("(\\.[a-z]{2,3}(_\\w+)?)?\\.xml$", "");

        // all found parameters
        // TODO need to also consider parameters from page header templates bound to variables
        List<EscapingError> errors = new ArrayList<EscapingError>();
        for (String parameter : this.userInput) {
            String url = createUrl(spaces, page, parameter, XMLEscapingValidator.getTestString(), skin);
            List<ValidationError> val_errors = getUnderEscapingErrors(url);
            if (!val_errors.isEmpty()) {
                errors.add(new EscapingError("* Parameter: \"" + parameter + "\"", this.name, url, val_errors));
            }
        }
        if (!errors.isEmpty()) {
            throw new EscapingError("Escaping test failed.", errors);
        }
    }

    /**
     * Convenience method to create the target URL with one parameter.
     * 
     * @param spaces the names of the space and of its parent spaces, starting with the top level space
     * @param page page name to use
     * @param parameter parameter name to add, omitted if null or empty string
     * @param value parameter value, empty string is used if null
     * @param skin skin name to use
     * @return the resulting absolute URL
     * @see #createUrlWithSpaces(String, List, String, java.util.Map, boolean)
     */
    private String createUrl(List<String> spaces, String page, String parameter, String value, String skin)
    {
        HashMap<String, String> parameters = new HashMap<String, String>();
        if (skin != null) {
            parameters.put("skin", skin);
        }
        if (parameter != null) {
            parameters.put(parameter, value);
        }
        return createUrlWithSpaces(null, spaces, page, parameters, true);
    }
}

