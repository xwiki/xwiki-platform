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
package org.xwiki.test.integration.junit;

import org.junit.jupiter.api.Test;
import org.xwiki.test.junit5.FailingTestDebuggingTestExecutionListener;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link LogCaptureValidator}.
 *
 * @version $Id$
 */
class LogCaptureValidatorTest
{
    private static final String PREFIX = "2026-11-27 15:48:12,509 [CommonsExecStreamPumper-pool-14-thread-1] - ";

    private static final String ABUSIVE_MODIFICATION_WARNING = PREFIX
        + "2026-11-27 15:48:12,506 [http://localhost:8080/xwiki/bin/get/Test/Execute] WARN  c.x.x.d.XWikiDocument"
        + "          - Abusive modification of the cached document [xwiki:Space.Page()]";

    private static final String ABUSIVE_MODIFICATION_LOG = String.join("\n",
        PREFIX + "Some unrelated information",
        ABUSIVE_MODIFICATION_WARNING,
        PREFIX + "java.lang.IllegalStateException: Abusive modification of the cached document",
        PREFIX + "\tat com.xpn.xwiki.doc.XWikiDocument.warnWithStackTrace(XWikiDocument.java:9466)",
        PREFIX + "\tat com.xpn.xwiki.doc.XWikiDocument.setMetaDataDirty(XWikiDocument.java:2452)",
        PREFIX + "Some other unrelated information");

    private final LogCaptureValidator validator = new LogCaptureValidator();

    @Test
    void validateFailsOnAbusiveModificationOfCachedDocument()
    {
        LogCaptureConfiguration configuration = new LogCaptureConfiguration();

        AssertionError error = assertThrows(AssertionError.class,
            () -> this.validator.validate(ABUSIVE_MODIFICATION_LOG, configuration, false));

        // The warning and its stack trace are aggregated into a single entry.
        assertEquals(String.format("""
            The following lines were matching forbidden content:[
            %s
            %sjava.lang.IllegalStateException: Abusive modification of the cached document
            ]""", ABUSIVE_MODIFICATION_WARNING, PREFIX), error.getMessage());
    }

    @Test
    void validateIgnoresEnvironmentDebuggingInformation()
    {
        LogCaptureConfiguration configuration = new LogCaptureConfiguration();
        String log = String.join("\n",
            PREFIX + "Some unrelated information",
            "12:00:00.000 [main] INFO  o.x.t.j.FailingTestDebuggingTestExecutionListener - "
                + FailingTestDebuggingTestExecutionListener.START_MESSAGE,
            "2026-12-03T22:10:24.735525365Z container exec_create: sh -c sqlplus -s / as sysdba <<'EOF'",
            "WHENEVER SQLERROR EXIT FAILURE",
            "12:00:01.000 [main] INFO  o.x.t.j.FailingTestDebuggingTestExecutionListener - "
                + FailingTestDebuggingTestExecutionListener.STOP_MESSAGE,
            PREFIX + "Some other unrelated information");

        assertDoesNotThrow(() -> this.validator.validate(log, configuration, false));

        // Errors outside of the debugging information are still detected.
        String logWithError = log + "\n" + PREFIX + "ERROR outside of the debugging information";
        AssertionError error = assertThrows(AssertionError.class,
            () -> this.validator.validate(logWithError, configuration, false));
        assertEquals(String.format("""
            The following lines were matching forbidden content:[
            %sERROR outside of the debugging information
            ]""", PREFIX), error.getMessage());
    }

    @Test
    void validateAcceptsExpectedAbusiveModificationOfCachedDocument()
    {
        LogCaptureConfiguration configuration = new LogCaptureConfiguration();
        configuration.registerExpected("Abusive modification of the cached document [xwiki:Space.Page()]");

        assertDoesNotThrow(() -> this.validator.validate(ABUSIVE_MODIFICATION_LOG, configuration, false));
    }
}
