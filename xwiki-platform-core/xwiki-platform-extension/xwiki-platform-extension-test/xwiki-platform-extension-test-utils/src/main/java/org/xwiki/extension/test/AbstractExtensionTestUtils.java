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
package org.xwiki.extension.test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.io.IOUtils;
import org.xwiki.component.namespace.Namespace;
import org.xwiki.extension.ExtensionId;
import org.xwiki.http.internal.XWikiCredentials;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.TestUtils;

/**
 * Utility methods for extension manager functional tests.
 * 
 * @version $Id$
 * @since 18.3.0RC1
 */
public abstract class AbstractExtensionTestUtils
{
    /**
     * The key used to store an instance of this class in the context.
     */
    public static final String PROPERTY_KEY = "extensionUtils";

    /**
     * The reference of the service page.
     */
    private static final LocalDocumentReference SERVICE_REFERENCE =
        new LocalDocumentReference("ExtensionTest", "Service");

    private static final String EXTENSION_ID = "extensionId";

    private static final String EXTENSION_VERSION = "extensionVersion";

    private static final String EXTENSION_NAMESPACE = "extensionNamespace";

    /**
     * The generic test utility methods.
     */
    private final TestUtils utils;

    private final Map<Integer, Boolean> initialized = new ConcurrentHashMap<>();

    private XWikiCredentials adminCredentials = TestUtils.SUPER_ADMIN_CREDENTIALS;

    /**
     * Creates a new instance.
     * 
     * @param utils the generic test utility methods
     */
    protected AbstractExtensionTestUtils(TestUtils utils)
    {
        this.utils = utils;
    }

    /**
     * Creates a new instance.
     * 
     * @param utils the generic test utility methods
     * @param adminCredentials the admin credentials to use
     */
    protected AbstractExtensionTestUtils(TestUtils utils, XWikiCredentials adminCredentials)
    {
        this.utils = utils;
        this.adminCredentials = adminCredentials;
    }

    private void checkinit() throws Exception
    {
        int port = this.utils.getCurrentExecutor().getHttpClientPort();

        if (!this.initialized.containsKey(port)) {
            // Create the service page if it does not exist
            try (InputStream extensionTestService = this.getClass().getResourceAsStream("/extensionTestService.wiki")) {
                // Make sure to save the service with superadmin
                XWikiCredentials currentCredentials =
                    this.utils.setDefaultCredentials(this.adminCredentials);

                // Save the service
                this.utils.rest().savePage(SERVICE_REFERENCE,
                    IOUtils.toString(extensionTestService, StandardCharsets.UTF_8), "");

                // Restore previous credentials
                this.utils.setDefaultCredentials(currentCredentials);
            }

            this.initialized.put(port, true);
        }
    }

    /**
     * Uninstalls the specified extension removing it also from the local cache.
     * 
     * @param extensionId the id of the extension to uninstall
     */
    public void uninstall(String extensionId) throws Exception
    {
        uninstall(extensionId, false);
    }

    /**
     * Uninstalls the specified extension, optionally removing it from the local cache.
     * 
     * @param extensionId the id of the extension to uninstall
     * @param keepLocalCache whether to keep the local cached extension or not
     */
    public void uninstall(String extensionId, boolean keepLocalCache) throws Exception
    {
        uninstall(extensionId, null, keepLocalCache);
    }

    /**
     * Uninstalls the specified extension from the passed namespace, optionally removing it from the local cache.
     *
     * @param extensionId the id of the extension to uninstall
     * @param namespace the namespace from which to uninstall the extension, {@code null} to uninstall it from the
     *     main wiki and {@link Namespace#ROOT} to uninstall it from the root namespace
     * @param keepLocalCache whether to keep the local cached extension or not
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public void uninstall(String extensionId, Namespace namespace, boolean keepLocalCache) throws Exception
    {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(EXTENSION_ID, extensionId);
        parameters.put("keepLocalCache", String.valueOf(keepLocalCache));
        if (namespace != null) {
            String namespaceString = namespace.serialize();
            parameters.put(EXTENSION_NAMESPACE, namespaceString != null ? namespaceString : "");
        }

        doAction("uninstall", parameters);
    }

    /**
     * Installs the specified extension on the main wiki.
     *
     * @param extensionId the id of the extension to install
     */
    public void install(ExtensionId extensionId) throws Exception
    {
        install(extensionId, null);
    }

    /**
     * Installs the specified extension on the passed namespace.
     *
     * @param extensionId the id of the extension to install
     * @param namespace the namespace on which to install the extension, {@code null} to install it on the main wiki
     *     and {@link Namespace#ROOT} to install it on the root namespace
     * @since 17.10.14
     * @since 18.4.7
     * @since 18.7.0RC1
     */
    public void install(ExtensionId extensionId, Namespace namespace) throws Exception
    {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(EXTENSION_ID, extensionId.getId());
        parameters.put(EXTENSION_VERSION, extensionId.getVersion().getValue());
        if (namespace != null) {
            String namespaceString = namespace.serialize();
            parameters.put(EXTENSION_NAMESPACE, namespaceString != null ? namespaceString : "");
        }

        doAction("install", parameters);
    }

    /**
     * Finishes the current job if there is one and its current state is WAITING.
     */
    public void finishCurrentJob() throws Exception
    {
        doAction("finish", new HashMap<String, String>());
    }

    /**
     * @param extensionId the id of the extension to check
     * @return {@code true} if the specified extension is installed (on any namespace), {@code false} otherwise
     * @throws Exception if the check fails
     */
    public boolean isInstalled(ExtensionId extensionId) throws Exception
    {
        return isInstalled(extensionId, null);
    }

    /**
     * @param extensionId the id of the extension to check (the version is optional)
     * @param namespace the namespace where to check, or {@code null} to check on any namespace
     * @return {@code true} if the specified extension is installed on the given namespace, {@code false} otherwise
     * @throws Exception if the check fails
     */
    public boolean isInstalled(ExtensionId extensionId, Namespace namespace) throws Exception
    {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(EXTENSION_ID, extensionId.getId());
        if (extensionId.getVersion() != null) {
            parameters.put(EXTENSION_VERSION, extensionId.getVersion().getValue());
        }
        if (namespace != null) {
            String namespaceString = namespace.serialize();
            parameters.put(EXTENSION_NAMESPACE, namespaceString != null ? namespaceString : "");
        }

        return "true".equals(execute("is_installed", parameters));
    }

    private void doAction(String action, Map<String, String> parameters) throws Exception
    {
        assertEquals("Done!", execute(action, parameters));
    }

    protected abstract void assertEquals(String expect, String actual);

    private String execute(String action, Map<String, String> parameters) throws Exception
    {
        checkinit();

        parameters.put("action", action);
        parameters.put("outputSyntax", "plain");

        return this.utils.executeAndGetBodyAsString(SERVICE_REFERENCE, parameters);
    }
}
