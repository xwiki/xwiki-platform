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
package org.xwiki.repository.script;

import java.util.Collection;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.context.Execution;
import org.xwiki.extension.ExtensionException;
import org.xwiki.extension.ExtensionSupportPlans;
import org.xwiki.extension.repository.ExtensionRepository;
import org.xwiki.extension.repository.ExtensionRepositoryManager;
import org.xwiki.extension.version.Version;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;
import org.xwiki.repository.internal.ExtensionStore;
import org.xwiki.repository.internal.RepositoryConfiguration;
import org.xwiki.repository.internal.RepositoryManager;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.api.Object;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

@Component
@Named("repository")
@Singleton
public class RepositoryScriptService implements ScriptService
{
    /**
     * The key under which the last encountered error is stored in the current execution context.
     */
    private static final String REPOSITORYERROR_KEY = "scriptservice.repository.error";

    @Inject
    private RepositoryManager repositoryManager;

    @Inject
    private RepositoryConfiguration repositoryConfiguration;

    @Inject
    private ExtensionRepositoryManager extensionRepositoryManager;

    @Inject
    private ExtensionStore extensionStore;

    @Inject
    private AuthorizationManager authorization;

    /**
     * Provides access to the current context.
     */
    @Inject
    private Execution execution;

    @Inject
    private Provider<XWikiContext> contextProvider;

    /**
     * Store a caught exception in the context, so that it can be later retrieved using {@link #getLastError()}.
     * 
     * @param e the exception to store, can be {@code null} to clear the previously stored exception
     * @see #getLastError()
     */
    private void setError(Exception e)
    {
        this.execution.getContext().setProperty(REPOSITORYERROR_KEY, e);
    }

    /**
     * Get the error generated while performing the previously called action.
     * 
     * @return an eventual exception or {@code null} if no exception was thrown
     */
    public Exception getLastError()
    {
        return (Exception) this.execution.getContext().getProperty(REPOSITORYERROR_KEY);
    }

    public void validateExtensions()
    {
        setError(null);

        try {
            this.repositoryManager.validateExtensions();
        } catch (Exception e) {
            setError(e);
        }
    }

    private ExtensionRepository getRepository(String repositoryId) throws ExtensionException
    {
        ExtensionRepository repository = this.extensionRepositoryManager.getRepository(repositoryId);

        if (repository == null) {
            throw new ExtensionException("Can't find any registered repository with id [" + repositoryId + "]");
        }

        return repository;
    }

    /**
     * Create or update an extension from the metadata found in the indicated repository.
     * 
     * @param extensionId the identifier of the extension to import
     * @param repositoryId the identifier of the repository from which to import the extension
     * @return the reference to the main document created or updated for the extension, or {@code null} if an error
     *         occurred
     */
    public DocumentReference importExtension(String extensionId, String repositoryId)
    {
        setError(null);

        try {
            return this.repositoryManager.importExtension(extensionId, getRepository(repositoryId),
                Version.Type.STABLE);
        } catch (Exception e) {
            setError(e);
        }

        return null;
    }

    /**
     * Create or update a project from the metadata found in the indicated repository.
     * 
     * @param projectId the identifier of the project to import
     * @param repositoryId the identifier of the repository from which to import the project
     * @return the reference to the main document created or updated for the project, or {@code null} if an error
     *         occurred
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public DocumentReference importProject(String projectId, String repositoryId)
    {
        setError(null);

        try {
            return this.repositoryManager.importProject(projectId, getRepository(repositoryId), Version.Type.STABLE);
        } catch (Exception e) {
            setError(e);
        }

        return null;
    }

    /**
     * @param supportPlanIds the identifier of the support plans
     * @return the {@link ExtensionSupportPlans} instance describing how an extension is supported
     * @since 16.8.0RC1
     */
    public ExtensionSupportPlans resolveExtensionSupportPlans(Collection<String> supportPlanIds)
    {
        return this.extensionStore.resolveExtensionSupportPlans(supportPlanIds);
    }

    /**
     * @return true if extension versions can be downloaded from a file attached to their page or from a download URL
     *         entered by hand, false if they can only be downloaded from the Maven repository they were imported from
     * @throws XWikiException when failing to read the repository configuration
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    @Unstable
    public boolean isManualDownloadAllowed() throws XWikiException
    {
        return this.repositoryConfiguration.isManualDownloadAllowed();
    }

    /**
     * @param extensionId the identifier of the extension
     * @param version the version of the extension
     * @return true if the version can be downloaded from this repository, false if its download was published by hand
     *         (a file attached to the extension page or a URL) and the repository doesn't accept such downloads, or if
     *         the repository doesn't accept them and the extension can't be found or viewed
     * @throws QueryException when failing to find the extension
     * @throws XWikiException when failing to get the extension or to read the repository configuration
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    @Unstable
    public boolean isDownloadAllowed(String extensionId, String version) throws QueryException, XWikiException
    {
        if (this.repositoryConfiguration.isManualDownloadAllowed()) {
            return true;
        }

        DocumentReference extensionDocumentReference =
            this.extensionStore.getExistingExtensionDocumentReferenceById(extensionId);

        if (extensionDocumentReference == null || !canView(extensionDocumentReference)) {
            return false;
        }

        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument extensionDocument = xcontext.getWiki().getDocument(extensionDocumentReference, xcontext);

        return this.repositoryManager.isDownloadAllowed(extensionDocument, version);
    }

    /**
     * @param extensionId the identifier of the extension
     * @param version the version for which to find the object
     * @return the object holding the extension version metadata, or null if none could be found
     * @throws QueryException when failing to get the version object
     * @throws XWikiException when failing to get the version object
     * @since 17.9.0RC1
     */
    public Object getVersionObject(String extensionId, String version) throws QueryException, XWikiException
    {
        DocumentReference extensionDocumentReference =
            this.extensionStore.getExistingExtensionDocumentReferenceById(extensionId);

        if (extensionDocumentReference == null || !canView(extensionDocumentReference)) {
            return null;
        }

        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument extensionDocument = xcontext.getWiki().getDocument(extensionDocumentReference, xcontext);

        DocumentReference versionDocumentReference =
            this.extensionStore.getExtensionVersionDocumentReference(extensionDocument, version, xcontext);

        if (!canView(versionDocumentReference)) {
            return null;
        }

        XWikiDocument versionDocument = xcontext.getWiki().getDocument(versionDocumentReference, xcontext);
        BaseObject extensionVersionObject = this.extensionStore.getExtensionVersionObject(versionDocument, version);

        return extensionVersionObject != null ? new Object(extensionVersionObject, xcontext) : null;
    }

    /**
     * @param projectId the identifier of the project
     * @param version the version for which to find the object
     * @return the object holding the project version metadata, or null if none could be found
     * @throws QueryException when failing to get the version object
     * @throws XWikiException when failing to get the version object
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public Object getProjectVersionObject(String projectId, String version) throws QueryException, XWikiException
    {
        DocumentReference projectDocumentReference =
            this.extensionStore.getExistingProjectDocumentReferenceById(projectId);

        if (projectDocumentReference == null || !canView(projectDocumentReference)) {
            return null;
        }

        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument projectDocument = xcontext.getWiki().getDocument(projectDocumentReference, xcontext);

        DocumentReference versionDocumentReference =
            this.extensionStore.getProjectVersionDocumentReference(projectDocument, version, xcontext);

        if (!canView(versionDocumentReference)) {
            return null;
        }

        XWikiDocument versionDocument = xcontext.getWiki().getDocument(versionDocumentReference, xcontext);
        BaseObject projectVersionObject = this.extensionStore.getProjectVersionObject(versionDocument, version);

        return projectVersionObject != null ? new Object(projectVersionObject, xcontext) : null;
    }

    /**
     * A script service is callable with only Script right, which does not imply the right to view every document of
     * the wiki, so version metadata must not be handed to a script whose author is not allowed to view the document
     * holding it.
     *
     * @param documentReference the reference of the document to read the version metadata from
     * @return {@code true} if the author of the current script is allowed to view the passed document
     */
    private boolean canView(DocumentReference documentReference)
    {
        return this.authorization.hasAccess(Right.VIEW, this.contextProvider.get().getAuthorReference(),
            documentReference);
    }
}
