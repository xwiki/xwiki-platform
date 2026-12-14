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
package org.xwiki.test.ui;

import org.xwiki.test.integration.junit.LogCaptureConfiguration;

/**
 * Execute upgrade tests.
 * 
 * @version $Id$
 */
class Upgrade1510Test extends UpgradeTest
{
    @Override
    protected void setupLogs(LogCaptureConfiguration logCaptureConfiguration)
    {
        logCaptureConfiguration.registerExpected(
            // We don't ignore anymore property values related to missing xclass fields when reading a XAR file,
            // so when reading the XAR file of AdminSection we find configureGlobally property which is not present
            // in DB since when we imported the file back then we were ignoring those values, hence the warning.
            "Object property [Home » CKEditor » AdminSection] already removed",
            // The PDF export API extension installed by the previous version depends on the ScriptSafeProvider
            // class which is not internal anymore since 16.2, so it cannot be initialized until the flavor is
            // upgraded, and neither can the PDF export extensions depending on it.
            // Only the error about the first extension of the chain to be initialized contains the
            // ScriptSafeProvider root cause, which is globally excluded. The errors about the others only say that a
            // dependency could not be initialized, and which extensions they are depends on the initialization order
            // of the installed extensions, which is not deterministic.
            "Failed to initialize local extension [org.xwiki.platform:xwiki-platform-export-pdf-"
        );
    }
}
