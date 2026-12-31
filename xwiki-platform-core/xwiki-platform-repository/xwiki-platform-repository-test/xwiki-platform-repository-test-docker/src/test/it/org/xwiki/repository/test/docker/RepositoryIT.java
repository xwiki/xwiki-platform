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
package org.xwiki.repository.test.docker;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.io.FileUtils;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.xwiki.extension.DefaultExtensionAuthor;
import org.xwiki.extension.DefaultExtensionDependency;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.ExtensionLicense;
import org.xwiki.extension.repository.xwiki.model.jaxb.AbstractExtension;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionDependency;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionRepository;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersion;
import org.xwiki.extension.repository.xwiki.model.jaxb.Extensions;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionsSearchResult;
import org.xwiki.extension.repository.xwiki.model.jaxb.Property;
import org.xwiki.extension.version.internal.DefaultVersionConstraint;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.repository.Resources;
import org.xwiki.repository.internal.XWikiRepositoryModel;
import org.xwiki.repository.test.RepositoryTestUtils;
import org.xwiki.repository.test.SolrTestUtils;
import org.xwiki.repository.test.TestExtension;
import org.xwiki.repository.test.po.ExtensionImportPage;
import org.xwiki.repository.test.po.ExtensionPage;
import org.xwiki.repository.test.po.ExtensionSupportPage;
import org.xwiki.repository.test.po.ExtensionSupportPlanPage;
import org.xwiki.repository.test.po.ExtensionSupporterPage;
import org.xwiki.repository.test.po.ExtensionsLiveTableElement;
import org.xwiki.repository.test.po.ExtensionsPage;
import org.xwiki.repository.test.po.ProjectPage;
import org.xwiki.repository.test.po.RepositoryAdminPage;
import org.xwiki.repository.test.po.edit.ExtensionInlinePage;
import org.xwiki.repository.test.po.edit.ExtensionSupportPlanInlinePage;
import org.xwiki.repository.test.po.edit.ExtensionSupporterInlinePage;
import org.xwiki.repository.test.po.edit.ProjectInlinePage;
import org.xwiki.rest.model.jaxb.Objects;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.ui.TestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.xwiki.test.ui.TestUtils.RestTestUtils.object;
import static org.xwiki.test.ui.TestUtils.RestTestUtils.property;

/**
 * Repository Test.
 *
 * @version $Id$
 * @since 18.5.0RC1
 */
@UITest(
    // Provides the XWikiExtensionRepositoryFactory-equivalent for the "maven" repository type used by the maven-test
    // repository. It must be in WEB-INF/lib at startup so that the maven-test repository (configured by
    // DynamicTestConfigurationExtension) can be registered.
    extraJARs = {
        "org.xwiki.commons:xwiki-commons-extension-repository-maven"
    }
)
class RepositoryIT
{
    private static final String USER_NAME = "Author";

    private static final String USER_PASSWORD = "password";

    private static final String IDPREFIX = "prefix-";

    private static RepositoryTestUtils repositoryTestUtils;

    private TestUtils setup;

    private TestExtension baseExtension;

    private ExtensionLicense baseLicense;

    private DefaultExtensionAuthor baseAuthor;

    private long sizeOfFile;

    @BeforeAll
    static void beforeAll(TestUtils setup) throws Exception
    {
        setup.loginAsSuperAdmin();
        setup.recacheSecretToken();
        setup.setDefaultCredentials(TestUtils.SUPER_ADMIN_CREDENTIALS);

        // Reuse the RepositoryUtils initialized (before XWiki started) by DynamicTestConfigurationExtension so that the
        // maven repository location and the generated test extension files match what was configured in
        // xwiki.properties.
        repositoryTestUtils = new RepositoryTestUtils(setup, DynamicTestConfigurationExtension.getRepositoryUtils(),
            new SolrTestUtils(setup));
    }

    @BeforeEach
    void setUp(TestUtils setup) throws Exception
    {
        this.setup = setup;

        // Make sure to have the proper token and admin credentials.
        setup.loginAsSuperAdmin();
        setup.recacheSecretToken();
        setup.setDefaultCredentials(TestUtils.SUPER_ADMIN_CREDENTIALS);

        // base extension information

        this.baseExtension =
            repositoryTestUtils.getTestExtension(new ExtensionId(IDPREFIX + "macro-jar-extension", "1.0"), "jar");

        this.baseExtension.setName("Macro JAR extension");
        this.baseExtension.setDescription("extension description");
        this.baseExtension.setSummary("extension summary, **not bold**");

        this.baseLicense = new ExtensionLicense("Do What The Fuck You Want To Public License 2", null);
        this.baseExtension.addLicense(this.baseLicense);

        this.baseAuthor = new DefaultExtensionAuthor("User Name", setup.getURL("XWiki", USER_NAME));
        this.baseExtension.addAuthor(this.baseAuthor);

        this.baseExtension
            .addDependency(new DefaultExtensionDependency("dependencyid1", new DefaultVersionConstraint("1.0")));
        this.baseExtension
            .addDependency(new DefaultExtensionDependency("dependencyid2", new DefaultVersionConstraint("2.0")));

        this.sizeOfFile = FileUtils.sizeOf(this.baseExtension.getFile().getFile());

        repositoryTestUtils.deleteExtension(this.baseExtension);
    }

    @Test
    void validateAllFeatures() throws Exception
    {
        setUpXWiki();
        addSupportPlans();
        addExtension();
        validateDependenciesOfOldRevision();
        validateDeprecation();
        validateProjectDeprecation();
        validateManualDownloadsNotAccepted();
        ExtensionPage importedExtensionPage = importExtension();
        enableProxying(importedExtensionPage);
        validateSupport();
    }

    private void setUpXWiki()
    {
        // Set id prefix

        RepositoryAdminPage repositoryAdminPage = RepositoryAdminPage.gotoPage();

        repositoryAdminPage.setDefaultIdPrefix(IDPREFIX);
        repositoryAdminPage.clickUpdateButton();

        this.setup.createUserAndLogin(USER_NAME, USER_PASSWORD, "first_name", "User", "last_name", "Name");
    }

    private void addSupportPlans()
    {
        ExtensionSupportPage supportPage = ExtensionSupportPage.gotoPage();

        supportPage.setSupporterName("Supporter 1");
        ExtensionSupporterInlinePage supporterEditPage = supportPage.clickRegister();

        supporterEditPage.setActive(true);
        ExtensionSupporterPage supporterViewPage = supporterEditPage.clickSaveAndView();
        String supporterURL = supporterViewPage.getPageURL();

        addSupportPlan(supporterViewPage, "Support Plan 1.1", true);
        supporterViewPage = ExtensionSupporterPage.gotoPage(supporterURL);
        addSupportPlan(supporterViewPage, "Support Plan 1.2", true);
    }

    private ExtensionSupportPlanPage addSupportPlan(ExtensionSupporterPage supporterViewPage, String name,
        boolean active)
    {
        supporterViewPage.setSupportPlanName(name);
        ExtensionSupportPlanInlinePage supportPlanEditPage = supporterViewPage.clickAdd();

        supportPlanEditPage.setActive(active);
        return supportPlanEditPage.clickSaveAndView();
    }

    private void addExtension() throws Exception
    {
        // Create extension

        ExtensionsPage extensionsPage = ExtensionsPage.gotoPage();

        ExtensionInlinePage extensionEdit = extensionsPage.contributeExtension(this.baseExtension.getName());

        assertEquals(this.baseExtension.getName(), extensionEdit.getName());

        extensionEdit.setDescription(this.baseExtension.getDescription());
        extensionEdit.setInstallation("extension installation");
        extensionEdit.setLicenseName(this.baseLicense.getName());
        extensionEdit.setSource("http://source");
        extensionEdit.setSummary(this.baseExtension.getSummary());
        extensionEdit.setType(this.baseExtension.getType());

        ExtensionPage extensionPage = extensionEdit.clickSaveAndView();

        // Test summary
        this.setup.getDriver()
            .findElementsWithoutWaiting(By.xpath("//tt[text()=\"" + this.baseExtension.getSummary() + "\"]"));

        assertFalse(extensionPage.isValidExtension());

        // Add versions
        // TODO: add XR UI to manipulate versions
        repositoryTestUtils.addVersionObject(this.baseExtension);
        repositoryTestUtils.addVersionObject(this.baseExtension, "10.0", this.setup.getAttachmentURL("Extension",
            this.baseExtension.getName(), this.baseExtension.getFile().getFile().getName()));
        repositoryTestUtils.addVersionObject(this.baseExtension, "2.0",
            "attach:" + this.baseExtension.getFile().getFile().getName());

        // Add dependencies
        // TODO: add XR UI to manipulate dependencies
        repositoryTestUtils.addDependencies(this.baseExtension, "10.0");

        // Add attachment
        repositoryTestUtils.attachFile(this.baseExtension);

        // Wait until all asynchronous tasks are done
        repositoryTestUtils.waitUntilReady();

        // Check livetable

        extensionsPage = ExtensionsPage.gotoPage();

        ExtensionsLiveTableElement livetable = extensionsPage.getLiveTable();

        livetable.filterName(this.baseExtension.getName());

        extensionPage = livetable.clickExtensionName(this.baseExtension.getName());

        // Validate extension state

        assertTrue(extensionPage.isValidExtension());

        // //////////////////////////////////////////
        // Validate REST
        // //////////////////////////////////////////

        // //////////////////////////////////////////
        // 1.0
        // //////////////////////////////////////////

        // Resolve

        ExtensionVersion extension =
            this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, this.baseExtension.getId().getId(), "1.0");

        assertEquals(this.baseExtension.getId().getId(), extension.getId());
        assertEquals(this.baseExtension.getType(), extension.getType());
        assertEquals(this.baseExtension.getSummary(), extension.getSummary());
        assertEquals(this.baseLicense.getName(), extension.getLicenses().get(0).getName());
        assertEquals(this.baseExtension.getDescription(), extension.getDescription());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals("1.0", extension.getVersion());

        assertSameURL(this.setup.getURL(Arrays.asList("Extension", this.baseExtension.getName()), ""),
            extension.getWebsite());

        // File

        assertEquals(this.sizeOfFile, this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null,
            this.baseExtension.getId().getId(), "1.0").length);

        // //////////////////////////////////////////
        // 2.0
        // //////////////////////////////////////////

        // Resolve

        extension =
            this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, this.baseExtension.getId().getId(), "2.0");

        assertEquals(this.baseExtension.getId().getId(), extension.getId());
        assertEquals(this.baseExtension.getType(), extension.getType());
        assertEquals(this.baseExtension.getSummary(), extension.getSummary());
        assertEquals(this.baseLicense.getName(), extension.getLicenses().get(0).getName());
        assertEquals(this.baseExtension.getDescription(), extension.getDescription());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals("2.0", extension.getVersion());

        assertSameURL(this.setup.getURL(Arrays.asList("Extension", this.baseExtension.getName()), ""),
            extension.getWebsite());

        // File

        assertEquals(this.sizeOfFile, this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null,
            this.baseExtension.getId().getId(), "2.0").length);

        // //////////////////////////////////////////
        // 10.0
        // //////////////////////////////////////////

        // Resolve

        extension =
            this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, this.baseExtension.getId().getId(), "10.0");

        assertEquals(this.baseExtension.getId().getId(), extension.getId());
        assertEquals(this.baseExtension.getType(), extension.getType());
        assertEquals(this.baseExtension.getSummary(), extension.getSummary());
        assertEquals(this.baseLicense.getName(), extension.getLicenses().get(0).getName());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals("10.0", extension.getVersion());

        assertSameURL(this.setup.getURL(Arrays.asList("Extension", this.baseExtension.getName()), ""),
            extension.getWebsite());

        ExtensionDependency dependency1 = extension.getDependencies().get(0);
        assertEquals("dependencyid1", dependency1.getId());
        assertEquals("1.0", dependency1.getConstraint());
        ExtensionDependency dependency2 = extension.getDependencies().get(1);
        assertEquals("dependencyid2", dependency2.getId());
        assertEquals("2.0", dependency2.getConstraint());

        // File

        assertEquals(this.sizeOfFile, this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null,
            this.baseExtension.getId().getId(), this.baseExtension.getId().getVersion().getValue()).length);

        // //////////////////////////////////////////
        // Extensions
        // //////////////////////////////////////////

        Extensions extensions = this.setup.rest().getResource(Resources.EXTENSIONS, Map.of());

        assertEquals(1, extensions.getTotalHits());
        assertEquals(this.baseExtension.getId().getId(), extensions.getExtensionSummaries().get(0).getId());
        assertEquals(this.baseExtension.getType(), extensions.getExtensionSummaries().get(0).getType());
        assertEquals(this.baseExtension.getName(), extensions.getExtensionSummaries().get(0).getName());

        // //////////////////////////////////////////
        // Search
        // //////////////////////////////////////////

        // Empty search
        extension = searchExtension(this.baseExtension.getId().getId());

        if (extension == null) {
            fail("Could not find extension [" + this.baseExtension.getId().getId() + "]");
        }

        assertEquals(this.baseExtension.getId().getId(), extension.getId());
        assertEquals(this.baseExtension.getType(), extension.getType());
        assertEquals(this.baseExtension.getSummary(), extension.getSummary());
        assertEquals(this.baseLicense.getName(), extension.getLicenses().get(0).getName());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals("10.0", extension.getVersion());

        // TODO: add support for dependencies in XR search

        // Search pattern

        Map<String, Object[]> queryParams = new HashMap<String, Object[]>();
        queryParams.put(Resources.QPARAM_SEARCH_QUERY, new Object[] {"macro"});

        ExtensionsSearchResult result = this.setup.rest().getResource(Resources.SEARCH, queryParams);

        assertEquals(1, result.getTotalHits());
        assertEquals(0, result.getOffset());
        extension = result.getExtensions().get(0);

        assertEquals(this.baseExtension.getId().getId(), extension.getId());
        assertEquals(this.baseExtension.getType(), extension.getType());
        assertEquals(this.baseExtension.getSummary(), extension.getSummary());
        assertEquals(this.baseLicense.getName(), extension.getLicenses().get(0).getName());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals("10.0", extension.getVersion());

        // Wrong search pattern

        queryParams.clear();
        queryParams.put(Resources.QPARAM_SEARCH_QUERY, new Object[] {"notexisting"});

        result = this.setup.rest().getResource(Resources.SEARCH, queryParams);

        assertEquals(0, result.getTotalHits());
        assertEquals(0, result.getOffset());
        assertEquals(0, result.getExtensions().size());

        // Search limit offset

        queryParams.clear();
        queryParams.put(Resources.QPARAM_LIST_START, new Object[] {1});

        result = this.setup.rest().getResource(Resources.SEARCH, queryParams);

        assertEquals(1, result.getOffset());
        assertEquals(result.getTotalHits() - 1, result.getExtensions().size());

        // Search limit nb

        queryParams.clear();
        queryParams.put(Resources.QPARAM_LIST_NUMBER, new Object[] {0});

        result = this.setup.rest().getResource(Resources.SEARCH, queryParams);

        assertTrue(result.getTotalHits() >= 1);
        assertEquals(0, result.getOffset());
        assertEquals(0, result.getExtensions().size());
    }

    private ExtensionVersion searchExtension(String id) throws Exception
    {
        Map<String, Object[]> queryParams = new HashMap<String, Object[]>();
        ExtensionsSearchResult result = this.setup.rest().getResource(Resources.SEARCH, queryParams);

        assertTrue(result.getTotalHits() >= 0);
        assertEquals(0, result.getOffset());

        ExtensionVersion extension = null;
        for (ExtensionVersion extensionVersion : result.getExtensions()) {
            if (extensionVersion.getId().equals(id)) {
                extension = extensionVersion;
                break;
            }
        }

        return extension;
    }

    /**
     * An old revision of an extension page storing its versions on the page itself lists only the dependencies of its
     * own last version, even when the current revision of the page doesn't have this version anymore.
     */
    private void validateDependenciesOfOldRevision() throws Exception
    {
        String extensionName = "Dependencies extension";
        String extensionId = IDPREFIX + "dependencies-extension";
        LocalDocumentReference extensionReference =
            new LocalDocumentReference(List.of("Extension", extensionName), "WebHome");
        repositoryTestUtils.deleteExtension(extensionName);

        Page extensionPage = this.setup.rest().page(extensionReference);
        extensionPage.setObjects(new Objects());
        org.xwiki.rest.model.jaxb.Object extensionObject = object(XWikiRepositoryModel.EXTENSION_CLASSNAME);
        extensionObject.getProperties().addAll(List.of(
            property(XWikiRepositoryModel.PROP_EXTENSION_ID, extensionId),
            property(XWikiRepositoryModel.PROP_EXTENSION_NAME, extensionName),
            property(XWikiRepositoryModel.PROP_EXTENSION_TYPE, "jar")));
        extensionPage.getObjects().getObjectSummaries().add(extensionObject);
        // The dependency of the last version is an existing extension, so that it's displayed as a link to its page.
        Map<String, String> dependencies =
            Map.of("1.0", "dependency-of-1.0", "2.0", this.baseExtension.getId().getId());
        List<String> versions = List.of("1.0", "2.0");
        for (int number = 0; number < versions.size(); number++) {
            String version = versions.get(number);
            org.xwiki.rest.model.jaxb.Object versionObject =
                RepositoryTestUtils.extensionVersionObject(version, null, null);
            versionObject.setNumber(number);
            versionObject.getProperties().add(property(XWikiRepositoryModel.PROP_VERSION_ID, extensionId));
            extensionPage.getObjects().getObjectSummaries().add(versionObject);
            org.xwiki.rest.model.jaxb.Object dependencyObject = RepositoryTestUtils.extensionDependencyObject(version,
                new DefaultExtensionDependency(dependencies.get(version), new DefaultVersionConstraint(version)));
            dependencyObject.setNumber(number);
            extensionPage.getObjects().getObjectSummaries().add(dependencyObject);
        }
        this.setup.rest().save(extensionPage, TestUtils.STATUS_CREATED);

        String revision = this.setup.rest().<Page>get(extensionReference).getVersion();
        String lastVersionDependency = this.baseExtension.getId().getId() + " 2.0";
        assertEquals(List.of(lastVersionDependency), ExtensionPage.gotoPage(extensionName).getDependencies());

        // Remove the last version from the current revision of the page.
        this.setup.rest().delete(new ObjectReference(XWikiRepositoryModel.EXTENSIONVERSION_CLASSNAME + "[1]",
            new DocumentReference(extensionReference, new WikiReference("xwiki"))));
        assertEquals(List.of("dependency-of-1.0 1.0"), ExtensionPage.gotoPage(extensionName).getDependencies());

        this.setup.gotoPage(extensionReference, "view", "rev=" + revision);
        assertEquals(List.of(lastVersionDependency), new ExtensionPage().getDependencies());

        // Don't list this extension in the following steps.
        repositoryTestUtils.deleteExtension(extensionName);
    }

    /**
     * A deprecated extension keeps its page but is not installable with the Extension Manager anymore.
     */
    private void validateDeprecation() throws Exception
    {
        String extensionId = this.baseExtension.getId().getId();

        ExtensionPage extensionPage = setDeprecated(true);

        assertTrue(extensionPage.isDeprecated());
        assertFalse(extensionPage.isValidExtension());
        assertTrue(extensionPage.isNotInstallableWarningDisplayed());
        Extensions extensions = this.setup.rest().getResource(Resources.EXTENSIONS, Map.of());
        assertEquals(0, extensions.getTotalHits());
        repositoryTestUtils.waitUntilReady();
        assertNull(searchExtension(extensionId));

        // Restore the extension for the following steps.
        extensionPage = setDeprecated(false);

        assertFalse(extensionPage.isDeprecated());
        assertTrue(extensionPage.isValidExtension());
        assertFalse(extensionPage.isNotInstallableWarningDisplayed());
        repositoryTestUtils.waitUntilReady();
        assertNotNull(searchExtension(extensionId));
    }

    /**
     * When the repository doesn't accept manually published downloads, an extension whose versions are attached files
     * or download URLs isn't installable, its files aren't served, and the UI only offers to import extensions.
     */
    private void validateManualDownloadsNotAccepted() throws Exception
    {
        String extensionId = this.baseExtension.getId().getId();

        setManualDownloadsAllowed(false);

        ExtensionPage extensionPage = ExtensionPage.gotoPage(this.baseExtension.getName());
        assertFalse(extensionPage.isValidExtension());
        repositoryTestUtils.waitUntilReady();
        assertNull(searchExtension(extensionId));
        assertTrue(extensionPage.isManualDownloadNotAcceptedDisplayed());
        assertFalse(extensionPage.hasDownloadButton());
        try (CloseableHttpResponse response =
            this.setup.rest().executeGet(Resources.EXTENSION_VERSION_FILE, extensionId, "1.0")) {
            assertEquals(404, response.getCode());
        }
        assertFalse(ExtensionsPage.gotoPage().canAddExtension());

        // Restore the default for the following steps.
        setManualDownloadsAllowed(true);

        extensionPage = ExtensionPage.gotoPage(this.baseExtension.getName());
        assertTrue(extensionPage.isValidExtension());
        assertTrue(extensionPage.hasDownloadButton());
        repositoryTestUtils.waitUntilReady();
        assertNotNull(searchExtension(extensionId));
        assertTrue(ExtensionsPage.gotoPage().canAddExtension());
    }

    private void setManualDownloadsAllowed(boolean allowed)
    {
        this.setup.loginAsSuperAdmin();
        RepositoryAdminPage repositoryAdminPage = RepositoryAdminPage.gotoPage();
        repositoryAdminPage.setManualDownloadsAllowed(allowed);
        repositoryAdminPage.clickUpdateButtonAndWait().validateExtensions();
        this.setup.login(USER_NAME, USER_PASSWORD);
    }

    private ExtensionPage setDeprecated(boolean deprecated)
    {
        ExtensionPage.gotoPage(this.baseExtension.getName()).edit();
        ExtensionInlinePage extensionEdit = new ExtensionInlinePage();
        extensionEdit.setDeprecated(deprecated);

        return extensionEdit.clickSaveAndView();
    }

    /**
     * The deprecated status of a project is applied to all its extensions, and only to them.
     */
    private void validateProjectDeprecation() throws Exception
    {
        String projectName = "My Project";
        LocalDocumentReference project = new LocalDocumentReference(List.of("Extension", projectName), "WebHome");
        LocalDocumentReference module = getModuleReference(projectName, "Module");
        LocalDocumentReference newModule = getModuleReference(projectName, "NewModule");
        LocalDocumentReference otherModule = getModuleReference("Other Project", "Module");

        Page projectPage = this.setup.rest().page(project);
        projectPage.setObjects(new Objects());
        org.xwiki.rest.model.jaxb.Object projectObject = object(XWikiRepositoryModel.PROJECT_CLASSNAME);
        projectObject.getProperties().addAll(List.of(property(XWikiRepositoryModel.PROP_PROJECT_ID, "my:project"),
            property(XWikiRepositoryModel.PROP_EXTENSION_NAME, projectName),
            property(XWikiRepositoryModel.PROP_EXTENSION_SUMMARY, "project summary")));
        projectPage.getObjects().getObjectSummaries().add(projectObject);
        this.setup.rest().save(projectPage, TestUtils.STATUS_CREATED);
        createModule(module, "my:module", project);
        createModule(otherModule, "other:module",
            new LocalDocumentReference(List.of("Extension", "Other Project"), "WebHome"));

        assertFalse(ProjectPage.gotoPage(projectName).isDeprecated());
        assertInstallable(module);
        assertInstallable(otherModule);

        assertTrue(setProjectDeprecated(projectName, true).isDeprecated());
        assertDeprecated(module);
        assertInstallable(otherModule);

        // An extension added to a deprecated project is deprecated too
        createModule(newModule, "my:newmodule", project);
        assertDeprecated(newModule);

        assertFalse(setProjectDeprecated(projectName, false).isDeprecated());
        assertInstallable(module);
        assertInstallable(newModule);

        // Don't list these extensions in the following steps
        for (LocalDocumentReference reference : List.of(module, newModule, otherModule)) {
            this.setup.rest().delete(reference);
        }
        repositoryTestUtils.deleteExtension(projectName);
    }

    private LocalDocumentReference getModuleReference(String projectName, String moduleName)
    {
        return new LocalDocumentReference(List.of("Extension", projectName, moduleName), "WebHome");
    }

    private void createModule(LocalDocumentReference reference, String extensionId, LocalDocumentReference project)
        throws Exception
    {
        Page modulePage = this.setup.rest().page(reference);
        modulePage.setObjects(new Objects());
        org.xwiki.rest.model.jaxb.Object extensionObject = object(XWikiRepositoryModel.EXTENSION_CLASSNAME);
        extensionObject.getProperties().addAll(List.of(
            property(XWikiRepositoryModel.PROP_EXTENSION_ID, extensionId),
            property(XWikiRepositoryModel.PROP_EXTENSION_NAME, extensionId),
            property(XWikiRepositoryModel.PROP_EXTENSION_PROJECT, this.setup.serializeLocalReference(project)),
            property(XWikiRepositoryModel.PROP_EXTENSION_TYPE, "jar")));
        org.xwiki.rest.model.jaxb.Object versionObject =
            RepositoryTestUtils.extensionVersionObject("1.0", "https://www.example.org/module-1.0.jar", null);
        versionObject.getProperties().add(property(XWikiRepositoryModel.PROP_VERSION_ID, extensionId));
        modulePage.getObjects().getObjectSummaries().addAll(List.of(extensionObject, versionObject));
        this.setup.rest().save(modulePage, TestUtils.STATUS_CREATED);
    }

    private ProjectPage setProjectDeprecated(String projectName, boolean deprecated)
    {
        ProjectPage.gotoPage(projectName).edit();
        ProjectInlinePage projectEdit = new ProjectInlinePage();
        projectEdit.setDeprecated(deprecated);

        return projectEdit.clickSaveAndView();
    }

    private void assertInstallable(LocalDocumentReference extensionReference)
    {
        this.setup.gotoPage(extensionReference);
        ExtensionPage extensionPage = new ExtensionPage();
        assertTrue(extensionPage.isValidExtension());
        assertFalse(extensionPage.isDeprecated());
    }

    private void assertDeprecated(LocalDocumentReference extensionReference)
    {
        this.setup.gotoPage(extensionReference);
        ExtensionPage extensionPage = new ExtensionPage();
        assertTrue(extensionPage.isDeprecated());
        assertTrue(extensionPage.isNotInstallableWarningDisplayed());
    }

    private ExtensionPage importExtension() throws Exception
    {
        // Make sure to clean the extension if it's already there
        this.setup.rest().delete(new LocalDocumentReference(List.of("Extension", "name"), "WebHome"));

        // Use an account without script right
        this.setup.login(USER_NAME, USER_PASSWORD);

        ExtensionsPage extensionsPage = ExtensionsPage.gotoPage();

        ExtensionImportPage importPage = extensionsPage.clickImport();

        importPage.setExtensionId("maven:extension");
        importPage.setSourceRepository("maven-test");
        ExtensionPage extensionPage = importPage.clickImport();

        // Check

        assertEquals("1.1", extensionPage.getMetaDataValue("version"));
        assertTrue(extensionPage.isValidExtension());

        testRestAccessToImportedExtension(false);

        // Import again

        extensionPage = extensionPage.updateExtension();

        assertEquals("1.1", extensionPage.getMetaDataValue("version"));

        return extensionPage;
    }

    private void assertOtherRepository(List<ExtensionRepository> repositories)
    {
        ExtensionRepository repository =
            repositories.stream().filter(r -> "other-repository".equals(r.getId())).findFirst().orElseThrow();

        assertEquals("maven", repository.getType());
        assertEquals("https://other-repository.invalid/maven", repository.getUri());
        assertEquals(1, repository.getProperties().size());
        assertEquals("maven.snapshot", repository.getProperties().get(0).getKey());
        assertEquals("false", repository.getProperties().get(0).getStringValue());
    }

    private void testRestAccessToImportedExtension(boolean proxy) throws Exception
    {
        // 2.0

        TestExtension emptyExtension =
            repositoryTestUtils.getTestExtension(new ExtensionId("emptyjar", "1.0"), "jar");

        long fileSize = FileUtils.sizeOf(emptyExtension.getFile().getFile());

        ExtensionVersion extension =
            this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, "maven:extension", "2.0");

        assertEquals("maven:extension", extension.getId());
        assertEquals("jar", extension.getType());
        assertEquals("2.0", extension.getVersion());
        assertEquals("name", extension.getName());
        assertEquals("summary2", extension.getSummary());
        assertEquals("summary2\n      some more details", extension.getDescription());
        assertEquals(this.baseAuthor.getName(), extension.getAuthors().get(0).getName());
        assertSameURL(this.baseAuthor.getURL().toString(), extension.getAuthors().get(0).getUrl());
        assertEquals(Arrays.asList("maven:oldextension", "maven:oldversionnedextension"),
            extension.getFeatures());
        assertEquals("maven:oldextension", extension.getExtensionFeatures().get(0).getId());
        assertEquals("2.0", extension.getExtensionFeatures().get(0).getVersion());
        assertEquals("maven:oldversionnedextension", extension.getExtensionFeatures().get(1).getId());
        assertEquals("10.0", extension.getExtensionFeatures().get(1).getVersion());
        assertEquals("GNU Lesser General Public License 2.1", extension.getLicenses().get(0).getName());
        assertEquals("org.xwiki.rendering.macro.Macro/mymacro1\norg.xwiki.rendering.macro.Macro/mymacro2",
            getProperty("xwiki.extension.components", extension));
        assertEquals(1, extension.getDependencies().size());
        assertEquals("maven:dependency2", extension.getDependencies().get(0).getId());
        assertEquals("2.0", extension.getDependencies().get(0).getConstraint());
        assertEquals(1, extension.getDependencies().get(0).getExclusions().size());
        assertEquals("groupid:artifactid", extension.getDependencies().get(0).getExclusions().get(0));
        assertOtherRepository(extension.getRepositories());
        assertOtherRepository(extension.getDependencies().get(0).getRepositories());

        assertEquals(fileSize,
            this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null, "maven:extension", "2.0").length);

        // 1.0

        extension = this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, "maven:extension", "1.0");

        assertEquals("maven:extension", extension.getId());
        assertEquals("jar", extension.getType());
        assertEquals("1.0", extension.getVersion());
        assertEquals("name", extension.getName());
        assertEquals("summary", extension.getSummary());
        assertEquals("summary2\n      some more details", extension.getDescription());
        assertEquals("Previous Name", extension.getAuthors().get(0).getName());
        assertNull(extension.getAuthors().get(0).getUrl());
        assertEquals(Arrays.asList("maven:oldextension", "maven:oldversionnedextension"),
            extension.getFeatures());
        assertEquals("maven:oldextension", extension.getExtensionFeatures().get(0).getId());
        assertEquals("1.0", extension.getExtensionFeatures().get(0).getVersion());
        assertEquals("maven:oldversionnedextension", extension.getExtensionFeatures().get(1).getId());
        assertEquals("10.0", extension.getExtensionFeatures().get(1).getVersion());
        assertEquals("GNU Lesser General Public License 2.1", extension.getLicenses().get(0).getName());
        // TODO: remove the if when https://jira.xwiki.org/browse/XWIKI-23998 is fixed
        if (!proxy) {
            assertEquals(1, extension.getDependencies().size());
            assertEquals("maven:dependency1", extension.getDependencies().get(0).getId());
            assertEquals("1.0", extension.getDependencies().get(0).getConstraint());
            assertEquals(0, extension.getDependencies().get(0).getExclusions().size());
        }

        assertEquals(FileUtils.sizeOf(emptyExtension.getFile().getFile()),
            this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null, "maven:extension", "1.0").length);

        // 0.9

        extension = this.setup.rest().getResource(Resources.EXTENSION_VERSION, null, "maven:extension", "0.9");

        assertEquals("maven:oldextension", extension.getId());
        assertEquals("jar", extension.getType());
        assertEquals("0.9", extension.getVersion());
        assertEquals("name", extension.getName());
        assertEquals("summary2", extension.getSummary());
        assertEquals("summary2\n      some more details", extension.getDescription());
        assertEquals("Old Name", extension.getAuthors().get(0).getName());
        assertNull(extension.getAuthors().get(0).getUrl());
        assertEquals(Arrays.asList(), extension.getFeatures());
        assertEquals(Arrays.asList(), extension.getExtensionFeatures());
        assertEquals("GNU Lesser General Public License 2.1", extension.getLicenses().get(0).getName());
        // TODO: remove the if when https://jira.xwiki.org/browse/XWIKI-23998 is fixed
        if (!proxy) {
            assertEquals(1, extension.getDependencies().size());
            assertEquals("oldmaven:olddependency", extension.getDependencies().get(0).getId());
            assertEquals("oldversion", extension.getDependencies().get(0).getConstraint());
            assertEquals(0, extension.getDependencies().get(0).getExclusions().size());
        }

        assertEquals(fileSize,
            this.setup.rest().getBuffer(Resources.EXTENSION_VERSION_FILE, null, "maven:extension", "0.9").length);

    }

    private void enableProxying(ExtensionPage extensionPage) throws Exception
    {
        String importedExtensionName = "name";

        LocalDocumentReference extensionPageReference =
            new LocalDocumentReference(List.of("Extension", importedExtensionName), "WebHome");

        // assert that this test is going to make sense at all
        assertTrue(getNumberOfExtensionVersionsPages(extensionPageReference) > 1);

        // indicate that the history of the extension should be proxied
        this.setup.updateObject(extensionPageReference, XWikiRepositoryModel.EXTENSIONPROXY_CLASSNAME, 0, "proxyLevel",
            "history");

        // refresh extension
        extensionPage.updateExtension();

        // assert that the version to be proxied are now absent
        assertEquals(1, getNumberOfExtensionVersionsPages(extensionPageReference));

        // Remember the page version
        Page restPage = this.setup.rest().get(extensionPageReference);
        String extensionPageVersion = restPage.getVersion();

        // in rest access nothing should change after enabling proxy
        testRestAccessToImportedExtension(true);

        // Make sure the REST access does not modify the document
        restPage = this.setup.rest().get(extensionPageReference);
        assertEquals(extensionPageVersion, restPage.getVersion());
    }

    private int getNumberOfExtensionVersionsPages(LocalDocumentReference extensionPageReference) throws Exception
    {
        EntityReference versionReference = new EntityReference(XWikiRepositoryModel.EXTENSIONVERSIONS_SPACENAME,
            EntityType.SPACE, extensionPageReference.getParent());
        String result = this.setup.executeWikiPlain(
            "{{velocity}}$services.query.xwql(\"select space.reference from Space space where space.parent='"
                + this.setup.serializeLocalReference(versionReference) + "'\").execute().size(){{/velocity}}",
            Syntax.XWIKI_2_1);

        return Integer.parseInt(result);
    }

    private void validateSupport() throws Exception
    {
        // At this stage we assume that we have 2 Extensions in the Repository app and we'll make one of them
        // Supported.
        // Then we'll turn on Recommendations and verify that the home page lists only the Supported one.
        // Then we'll click on the Browse button to list all extensions and verify we have 2 in the list.
        // Then we'll click again on the Browse button to list only Supported extensions and verify we
        // have 1 in the list.
        // Last we'll navigate to an extension and verify that when clicking the breadcrumb we're still on the
        // Supported list.

        // Add a support plan to an extension
        ExtensionPage.gotoPage("Macro JAR extension").edit();
        ExtensionInlinePage extentionInlinePage = new ExtensionInlinePage();
        extentionInlinePage.selectSupportPlan("Supporter1", "SupportPlan11", true);
        extentionInlinePage.clickSaveAndContinue();

        // Turn on Recommendation/Support filtering. There's no Admin UI yet for this.
        this.setup.loginAsSuperAdmin();
        this.setup.updateObject("ExtensionCode", "RepositoryConfig", "ExtensionCode.RepositoryConfigClass", 0,
            "useRecommendations", 1);
        this.setup.login(USER_NAME, USER_PASSWORD);

        // Verify that the home page now lists only the Supported extension.
        ExtensionsPage extensionsPage = ExtensionsPage.gotoPage();
        ExtensionsLiveTableElement livetable = extensionsPage.getLiveTable();
        assertEquals(1, livetable.getRowCount());

        // Click on Browse button to list All Extensions
        extensionsPage = extensionsPage.clickBrowse();

        // Verify that the home page now lists all extensions.
        livetable = extensionsPage.getLiveTable();
        assertEquals(2, livetable.getRowCount());

        // Click on Browse button to list Supported Extensions
        extensionsPage = extensionsPage.clickBrowse();

        // Verify that the home page now lists only Supported extensions.
        livetable = extensionsPage.getLiveTable();
        assertEquals(1, livetable.getRowCount());

        // Navigate to the extension and click the breadcrumb and verify that we're listing only Supported extensions
        ExtensionPage extensionPage = livetable.clickExtensionName("Macro JAR extension");
        extensionPage.clickBreadcrumbLink("Extensions");
        extensionsPage = new ExtensionsPage();
        livetable = extensionsPage.getLiveTable();
        assertEquals(1, livetable.getRowCount());
    }

    /**
     * Asserts that two URLs are equal, ignoring the scheme and host parts. In the Docker test topology the in-container
     * browser reaches the host XWiki through {@code host.testcontainers.internal} (so {@link TestUtils#getURL} builds
     * URLs with that host) while REST responses are generated server-side using {@code localhost}. Only the host part
     * differs, so we compare the path part only.
     */
    private static void assertSameURL(String expected, String actual)
    {
        assertEquals(stripHost(expected), stripHost(actual),
            String.format("expected <%s> but was <%s>", expected, actual));
    }

    private static String stripHost(String url)
    {
        return url == null ? null : url.replaceFirst("^https?://[^/]+", "");
    }

    private String getProperty(String key, AbstractExtension extension)
    {
        for (Property property : extension.getProperties()) {
            if (property.getKey().equals(key)) {
                return property.getStringValue();
            }
        }

        return null;
    }
}
