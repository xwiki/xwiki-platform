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
package org.xwiki.test.integration.maven;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.collection.CollectResult;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.DependencyFilter;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.graph.Exclusion;
import org.eclipse.aether.resolution.ArtifactDescriptorException;
import org.eclipse.aether.resolution.ArtifactDescriptorRequest;
import org.eclipse.aether.resolution.ArtifactDescriptorResult;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResult;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.resolution.DependencyResult;
import org.eclipse.aether.util.artifact.JavaScopes;
import org.eclipse.aether.util.filter.AndDependencyFilter;
import org.eclipse.aether.util.filter.ExclusionsDependencyFilter;
import org.eclipse.aether.util.filter.ScopeDependencyFilter;
import org.eclipse.aether.util.graph.visitor.FilteringDependencyVisitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves Maven Artifacts either from a remote repository or from a local POM file.
 *
 * @version $Id$
 * @since 10.9
 */
public class ArtifactResolver
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ArtifactResolver.class);

    private static final String COMMONS_GROUPID = "org.xwiki.commons";

    private static final String PLATFORM_GROUPID = "org.xwiki.platform";

    private static final String JAR = "jar";

    private boolean isOffline;

    private boolean isVerbose;

    private RepositoryResolver repositoryResolver;

    private Map<String, List<ArtifactResult>> artifactResultCache = new HashMap<>();

    /**
     * @param isOffline if true then don't go out to resolve artifacts
     * @param isVerbose if true then display debugging messages in the standard output
     * @param repositoryResolver the resolver to create Maven repositories and sessions
     */
    public ArtifactResolver(boolean isOffline, boolean isVerbose, RepositoryResolver repositoryResolver)
    {
        this.isOffline = isOffline;
        this.isVerbose = isVerbose;
        this.repositoryResolver = repositoryResolver;
    }

    /**
     * Resolve the passed artifact (will resolve against the remote and local repositories and ensure that the file is
     * available on the local file system). Example usage:
     * <p>
     * Example usage:
     * <pre><code>
     * Artifact resourceArtifact =
     *     new DefaultArtifact("org.xwiki.platform", "xwiki-platform-tool-configuration-resources",
     *     "jar", "10.7-SNAPSHOT");
     * </code></pre>
     *
     * @param artifact the artifact to resolve (will resolve against the remote and local repositories and ensure that
     * the file is available on the local file system)
     * @return the resolved artifact result
     * @throws Exception if an error occurred during resolving
     */
    public ArtifactResult resolveArtifact(Artifact artifact) throws Exception
    {
        ArtifactRequest artifactRequest =
            new ArtifactRequest(artifact, this.repositoryResolver.getRepositories(), null);
        ArtifactResult artifactResult = this.repositoryResolver.getSystem().resolveArtifact(
            this.repositoryResolver.getSession(), artifactRequest);
        // Don't fail on the mere presence of exceptions: they are also recorded for the repositories which did not
        // provide the artifact (e.g. the ones excluded by the Maven Resolver remote repository filters) even when
        // another repository did.
        if (!artifactResult.isResolved()) {
            sendError(artifact, artifactResult.getExceptions());
        }
        return artifactResult;
    }

    /**
     * @param artifact the artifact for which to resolve its dependencies (will resolve against the remote and local
     * repositories and ensure that files are available on the local file system for the artifact's dependencies)
     * @param dependentArtifacts additional dependencies for which to also find dependencies in the same request
     * @return the collection of the artifact results for the artifact's dependencies
     * @throws Exception if an error occurred during resolving
     */
    public Collection<ArtifactResult> getArtifactDependencies(Artifact artifact, List<Artifact> dependentArtifacts)
        throws Exception
    {
        return getArtifactDependencies(artifact, dependentArtifacts, Collections.emptyList());
    }

    private Collection<ArtifactResult> getArtifactDependencies(Artifact artifact, List<Artifact> dependentArtifacts,
        Collection<Exclusion> dependentArtifactsExclusions) throws Exception
    {
        // If in cache, serve from the cache for increased performances
        String cacheKey = computeCacheKey(artifact, dependentArtifacts);
        List<ArtifactResult> artifactResults = this.artifactResultCache.get(cacheKey);
        if (artifactResults == null) {
            DependencyFilter filter = new AndDependencyFilter(Arrays.asList(
                // Include compile and runtime scopes only (we don't want provided since it's supposed to be available
                // in the execution's environment).
                new ScopeDependencyFilter(
                    Arrays.asList(JavaScopes.COMPILE, JavaScopes.RUNTIME), Collections.emptyList()),
                // - Exclude jcl-over-slf4j, the old commons-logging-api and LOG4J since we want all logging to go
                // through SLF4J (Commons Logging 1.3+ delegates to SLF4J). Note that we're excluding
                // log4j-<version>.jar but keeping log4j-over-slf4j-<version>.jar
                // - Exclude batik-js to prevent conflict with the patched version of Rhino used by yuicompressor used
                // for JSX. See https://jira.xwiki.org/browse/XWIKI-6151 for more details.
                new ExclusionsDependencyFilter(Arrays.asList("org.apache.xmlgraphic:batik-js",
                    "org.slf4j:jcl-over-slf4j", "commons-logging:commons-logging-api", "log4j:log4j"))));

            CollectRequest collectRequest =
                createCollectRequest(artifact, dependentArtifacts, dependentArtifactsExclusions);

            long t1 = System.currentTimeMillis();
            CollectResult collectResult = this.repositoryResolver.getSystem().collectDependencies(
                this.repositoryResolver.getSession(), collectRequest);

            if (!collectResult.getExceptions().isEmpty()) {
                sendError(artifact, collectResult.getExceptions());
            }

            DependencyNode node = collectResult.getRoot();

            if (this.isVerbose) {
                LOGGER.info("collect = [{}] ms", (System.currentTimeMillis() - t1));
                node.accept(new FilteringDependencyVisitor(new DebuggingDependencyVisitor(), filter));
            }

            DependencyRequest request = new DependencyRequest(node, filter);
            t1 = System.currentTimeMillis();
            DependencyResult dependencyResult = this.repositoryResolver.getSystem().resolveDependencies(
                this.repositoryResolver.getSession(), request);
            if (this.isVerbose) {
                LOGGER.info("resolve = [{}] ms", (System.currentTimeMillis() - t1));
            }

            if (!dependencyResult.getCollectExceptions().isEmpty()) {
                sendError(artifact, dependencyResult.getCollectExceptions());
            }
            artifactResults = dependencyResult.getArtifactResults();
            this.artifactResultCache.put(cacheKey, artifactResults);
        }

        return artifactResults;
    }

    /**
     * @param commonsVersion the version to use for xwiki-commons artifacts
     * @param platformVersion the version to use for xwiki-platform artifacts
     * @param extraArtifacts the list of extra artifacts that should be added to {@code WEB-INF/lib}. Can be empty
     * @return the collection of resolved artifact results for the minimal XWiki distribution/flavor to be used for
     *         functional tests
     * @throws Exception if an error occurred during resolving
     * @since 16.2.0RC1
     */
    public Collection<ArtifactResult> getDistributionDependencies(String commonsVersion, String platformVersion,
        List<Artifact> extraArtifacts) throws Exception
    {
        return getDistributionDependencies(commonsVersion, platformVersion, extraArtifacts,
            "xwiki-platform-minimaldependencies");
    }

    /**
     * @param commonsVersion the version to use for xwiki-commons artifacts
     * @param platformVersion the version to use for xwiki-platform artifacts
     * @param extraArtifacts the list of extra artifacts that should be added to {@code WEB-INF/lib}. Can be empty
     * @param rootDistributionArtifactId the artifactId (in the {@code org.xwiki.platform} groupId) of the {@code pom}
     *        artifact whose dependencies define the set of JARs to put in {@code WEB-INF/lib}. Use
     *        {@code xwiki-platform-minimaldependencies} for the minimal WAR or
     *        {@code xwiki-platform-distribution-war-dependencies} (or the {@code -legacydependencies} variant) to
     *        generate a WAR with the same core extensions as the standard XWiki distribution WAR
     * @return the collection of resolved artifact results for the XWiki distribution/flavor to be used for
     *         functional tests
     * @throws Exception if an error occurred during resolving
     * @since 18.6.0RC1
     */
    public Collection<ArtifactResult> getDistributionDependencies(String commonsVersion, String platformVersion,
        List<Artifact> extraArtifacts, String rootDistributionArtifactId) throws Exception
    {
        Artifact rootDistributionArtifact = new DefaultArtifact(PLATFORM_GROUPID,
            rootDistributionArtifactId, "pom", platformVersion);

        List<Artifact> dependentArtifacts = new ArrayList<>();

        // We provision XAR and JAR extensions (as dependencies of XAR extensions). Thus, we need the associated
        // handlers.
        Artifact xarHandlerArtifact = new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-extension-handler-xar",
            JAR, platformVersion);
        dependentArtifacts.add(xarHandlerArtifact);
        Artifact jarHandlerArtifact = new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-extension-handler-jar",
            JAR, platformVersion);
        dependentArtifacts.add(jarHandlerArtifact);

        // Since we want to be able to provision SNAPSHOT extensions, we need to configure the SNAPSHOT
        // extension repository. We do that by adding a dependency which will inject it automatically in the
        // default list of extension repositories.
        if (!this.isOffline) {
            Artifact artifact = new DefaultArtifact(COMMONS_GROUPID,
                "xwiki-commons-extension-repository-maven-snapshots", JAR, commonsVersion);
            dependentArtifacts.add(artifact);
        } else {
            Artifact artifact = new DefaultArtifact(COMMONS_GROUPID,
                "xwiki-commons-extension-repository-maven", JAR, commonsVersion);
            dependentArtifacts.add(artifact);
        }

        // Since the minimal dependency list doesn't include the Flamingo resources JAR (see the comment in it for
        // more explanations), we need to add it manually.
        Artifact skinArtifact = new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-flamingo-skin-resources",
            JAR, platformVersion);
        dependentArtifacts.add(skinArtifact);

        // Use the Platform extension of the Message rendering macros, to get the pretty name provider using
        // translations.
        Artifact platformRenderingMessageArtifact = new DefaultArtifact(PLATFORM_GROUPID,
            "xwiki-platform-rendering-macro-message", JAR, platformVersion);
        dependentArtifacts.add(platformRenderingMessageArtifact);

        // We use the ComponentScriptService in TestUtils#setPropertyInXWikiCfg, so we need the dependency for our
        // tests.
        Artifact componentScript = new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-component-script",
            JAR, platformVersion);
        dependentArtifacts.add(componentScript);

        // Many features need Solr and most integration tests are expecting and embedded Solr setup
        Artifact embeddedSolr =
            new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-search-solr-embedded", JAR, platformVersion);
        dependentArtifacts.add(embeddedSolr);

        // Add the PR Checker JAR so that we can verify that we don't have wiki pages requiring PR rights (except when
        // explicitly allowed).
        Artifact prCheckerArtifact = new DefaultArtifact(PLATFORM_GROUPID, "xwiki-platform-test-checker", JAR,
            platformVersion);
        dependentArtifacts.add(prCheckerArtifact);

        // Add specified extra artifacts
        dependentArtifacts.addAll(extraArtifacts);

        // The dependent artifacts are resolved next to the dependencies of the root distribution artifact, and are
        // thus not affected by the exclusions that it declares on its dependencies. Apply these exclusions to them too
        // so that they don't bring back what the root distribution artifact excludes. For example, the legacy
        // distribution WAR dependencies exclude the JARs that they replace with their legacy version (e.g.
        // xwiki-platform-oldcore, replaced by xwiki-platform-legacy-oldcore), and the WAR would otherwise contain both.
        return getArtifactDependencies(rootDistributionArtifact, dependentArtifacts,
            getDependencyExclusions(rootDistributionArtifact));
    }

    private CollectRequest createCollectRequest(Artifact artifact, List<Artifact> dependentArtifacts,
        Collection<Exclusion> dependentArtifactsExclusions)
    {
        CollectRequest collectRequest = new CollectRequest()
            .setRoot(new Dependency(artifact, null))
            .setRepositories(this.repositoryResolver.getRepositories());

        if (dependentArtifacts != null) {
            for (Artifact dependentArtifact : dependentArtifacts) {
                if (!isExcluded(dependentArtifact, dependentArtifactsExclusions)) {
                    // Note: we use a "runtime" scope so that the dependent artifact is included in the result (we
                    // filter on scopes and keep "compile" and "runtime" artifacts).
                    collectRequest.addDependency(
                        new Dependency(dependentArtifact, "runtime", false, dependentArtifactsExclusions));
                }
            }
        }

        return collectRequest;
    }

    private Collection<Exclusion> getDependencyExclusions(Artifact artifact) throws ArtifactDescriptorException
    {
        ArtifactDescriptorRequest request =
            new ArtifactDescriptorRequest(artifact, this.repositoryResolver.getRepositories(), null);
        ArtifactDescriptorResult result = this.repositoryResolver.getSystem().readArtifactDescriptor(
            this.repositoryResolver.getSession(), request);
        Set<Exclusion> exclusions = new LinkedHashSet<>();
        for (Dependency dependency : result.getDependencies()) {
            exclusions.addAll(dependency.getExclusions());
        }
        return exclusions;
    }

    private boolean isExcluded(Artifact artifact, Collection<Exclusion> exclusions)
    {
        return exclusions.stream().anyMatch(exclusion -> matches(exclusion.getGroupId(), artifact.getGroupId())
            && matches(exclusion.getArtifactId(), artifact.getArtifactId()));
    }

    private boolean matches(String pattern, String value)
    {
        return "*".equals(pattern) || pattern.equals(value);
    }

    private void sendError(Artifact artifact, Collection<Exception> exceptions) throws Exception
    {
        for (Exception exception : exceptions) {
            LOGGER.error("Artifact resolving error for [{}]", artifact, exception);
        }
        throw new Exception(String.format("Failed to resolve artifact [%s]", artifact));
    }

    private String computeCacheKey(Artifact artifact, List<Artifact> dependentArtifacts)
    {
        StringBuilder builder = new StringBuilder(computeArtifactKey(artifact));
        for (Artifact dependentArtifact : dependentArtifacts) {
            builder.append('-').append(computeArtifactKey(dependentArtifact));
        }
        return builder.toString();
    }

    private String computeArtifactKey(Artifact artifact)
    {
        return String.format("%s:%s:%s:%s", artifact.getGroupId(), artifact.getArtifactId(), artifact.getExtension(),
            artifact.getVersion());
    }
}
