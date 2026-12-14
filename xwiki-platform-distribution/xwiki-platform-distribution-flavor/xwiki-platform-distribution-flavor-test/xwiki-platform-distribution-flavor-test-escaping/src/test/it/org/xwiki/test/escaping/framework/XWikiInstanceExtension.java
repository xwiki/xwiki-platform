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
package org.xwiki.test.escaping.framework;

import org.apache.commons.configuration2.PropertiesConfiguration;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.xwiki.test.integration.XWikiExecutor;

/**
 * Starts one XWiki instance for all the escaping test classes, the first time one of them runs, and stops it once all
 * the tests have run. Any escaping test class can thus also be run alone.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class XWikiInstanceExtension implements BeforeAllCallback
{
    private static final ExtensionContext.Namespace NAMESPACE =
        ExtensionContext.Namespace.create(XWikiInstanceExtension.class);

    private static final String EXTENSION_REPOSITORIES = "extension.repositories";

    @Override
    public void beforeAll(ExtensionContext context)
    {
        // The root store is closed when all the tests have run, which closes (i.e. stops) the instance.
        context.getRoot().getStore(NAMESPACE).computeIfAbsent(XWikiInstance.class, key -> new XWikiInstance(),
            XWikiInstance.class);
    }

    private static final class XWikiInstance implements AutoCloseable
    {
        private final XWikiExecutor executor = new XWikiExecutor(0);

        XWikiInstance()
        {
            try {
                // Don't use any extension repository: the tests don't need it, it would require an internet connection
                // and the tested content would depend on what the remote repositories return.
                PropertiesConfiguration properties = this.executor.loadXWikiPropertiesConfiguration();
                if (!properties.containsKey(EXTENSION_REPOSITORIES)) {
                    properties.setProperty(EXTENSION_REPOSITORIES, "");
                    this.executor.saveXWikiProperties();
                }
                this.executor.start();
            } catch (Exception e) {
                throw new IllegalStateException("Failed to start XWiki", e);
            }
        }

        @Override
        public void close() throws Exception
        {
            this.executor.stop();
        }
    }
}
