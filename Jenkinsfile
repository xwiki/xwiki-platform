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

// It's assumed that Jenkins has been configured to implicitly load the vars/*.groovy libraries.
// Note that the version used is the one defined in Jenkins but it can be overridden as follows:
// @Library("XWiki@<branch, tag, sha1>") _
// See https://github.com/jenkinsci/workflow-cps-global-lib-plugin for details.

// Definitions of all builds
def builds = [
  'Main' : {
    build(
      name: 'Main',
      profiles: 'legacy,integration-tests,snapshot',
      properties:
        '-Dxwiki.checkstyle.skip=true -Dxwiki.surefire.captureconsole.skip=true -Dxwiki.revapi.skip=true -DskipITs',
      publishNpmPackages: true
    )
  },
  // Can be used to manually trigger the main build with integration tests on the CI.
  'Main with Integration Tests' : {
    build(
      name: 'Main with Integration Tests',
      profiles: 'legacy,integration-tests,snapshot',
      properties:
        '-Dxwiki.checkstyle.skip=true -Dxwiki.surefire.captureconsole.skip=true -Dxwiki.revapi.skip=true',
      publishNpmPackages: true
    )
  },
  'Distribution' : {
    build(distributionSpec())
  },
  // Builds the distribution and everything the functional (flavor) tests need, all on a SINGLE node. These are short,
  // strictly sequential steps; building each on its own node pays the agent acquisition + checkout + queue-wait cost
  // several times over and risks being starved by the parallel integration tests while waiting for a node.
  'Distribution and Flavor Test Setup' : {
    node() {
      // Build the distributions.
      buildInsideNode(distributionSpec())
      // Build the Flavor Test POM, required for the pageobjects module below. We reuse the workspace checked out
      // above (skipCheckout) instead of acquiring a fresh node.
      buildInsideNode(functionalTestSpec(
        name: 'Flavor Test - POM',
        pom: 'pom.xml',
        properties: '-N',
        skipCheckout: true
      ))
      // Build the Flavor Test PageObjects required by the functional tests that need an XWiki UI.
      buildInsideNode(functionalTestSpec(
        name: 'Flavor Test - PageObjects',
        pom: 'xwiki-platform-distribution-flavor-test-pageobjects/pom.xml',
        skipCheckout: true
      ))
      // The flavor upgrade tests are heavy and run once per day in the environment test build rather than on every
      // commit (see JenkinsfileEnvironmentTests). Here we only build and *deploy* their modules, without executing
      // them (-DskipTests also skips the large distribution/data unpacks, since xwiki.test.skipUnpack defaults to
      // skipTests), so that their SNAPSHOTs are published alongside the other flavor modules.
      buildInsideNode(functionalTestSpec(
        name: 'Flavor Test - Upgrade (deploy only)',
        pom: 'xwiki-platform-distribution-flavor-test-upgrade/pom.xml',
        properties: '-DskipTests -DskipITs',
        skipCheckout: true
      ))
    }
  },
  'Flavor Test - UI' : {
    buildFunctionalTest(
      name: 'Flavor Test - UI',
      pom: 'xwiki-platform-distribution-flavor-test-ui/pom.xml',
    )
  },
  'Flavor Test - Misc' : {
    buildFunctionalTest(
      name: 'Flavor Test - Misc',
      pom: 'xwiki-platform-distribution-flavor-test-misc/pom.xml'
    )
  },
  'Flavor Test - Storage': {
    buildFunctionalTest(
      name: 'Flavor Test - Storage',
      pom: 'xwiki-platform-distribution-flavor-test-storage/pom.xml'
    )
  },
  'Flavor Test - Escaping' : {
    buildFunctionalTest(
      name: 'Flavor Test - Escaping',
      pom: 'xwiki-platform-distribution-flavor-test-escaping/pom.xml'
    )
  },
  'Flavor Test - Webstandards' : {
    buildFunctionalTest(
      name: 'Flavor Test - Webstandards',
      pom: 'xwiki-platform-distribution-flavor-test-webstandards/pom.xml',
      mavenOpts: '-Xmx2048m -Xms512m -XX:ThreadStackSize=2048'
    )
  },
  'Flavor Test - Security' : {
    buildFunctionalTest(
      name: 'Flavor Test - Security',
      pom: 'xwiki-platform-distribution-flavor-test-security/pom.xml'
    )
  },
  'TestRelease': {
    build(
      name: 'TestRelease',
      goals: 'clean install',
      profiles: 'release,hsqldb,jetty,legacy,integration-tests,standalone,flavor-integration-tests,distribution,docker',
      properties: '-DskipTests -DperformRelease=true -Dgpg.skip=true -Dxwiki.checkstyle.skip=true -Dxwiki.revapi.skip=true -Dxwiki.enforcer.skip=true -Dxwiki.spoon.skip=true -Ddoclint=all'
    )
  },
  'Quality' : {
    node() {
      // Run the quality checks.
      // Notes for step 1:
      // - The build executes jacoco to generate a single jacoco exec file containing the results of the coverage
      //   for all tests from all modules. This why we need -Pcoverage and -Dxwiki.jacoco.itDestFile.
      buildInsideNode(
        name: 'Quality Step 1',
        goals: 'clean install',
        profiles: 'repository-snapshots,quality,legacy,coverage',
        properties: '-Dxwiki.jacoco.itDestFile=`pwd`/target/jacoco-it.exec'
      )
      // Notes for step 2:
      // - We generate the jacoco reports for all modules (all from the single jacoco-it.exec file)
      // - We then generate the sonar analysis and upload to Sonarcloud with the sonar:sonar goal.
      // - Sonar uses the jacoco report files and it's thus important that the sonar:sonar goal is executed after
      //   the jacoco:report one.
      buildInsideNode(
        name: 'Quality Step 2',
        goals: 'jacoco:report sonar:sonar',
        profiles: 'repository-snapshots,quality,legacy,coverage',
        properties: '-Dxwiki.jacoco.itDestFile=`pwd`/target/jacoco-it.exec'
      )
    }
  }
]

// Let the user select the build to execute if manually triggered. Otherwise, build everything.
stage('Platform Builds') {
  def choices = builds.collect { k,v -> "$k" }.join('\n')
  // askUser() will check if the build was triggered manually or not. If not, it'll default to 'All'.
  def selection = askUser(choices)
  if (selection == 'All') {
    buildStandardAll(builds)
  } else {
    buildStandardSingle(builds[selection])
  }
}

private void buildStandardSingle(build)
{
  build.call()
}

private void buildStandardAll(builds)
{
  parallel(
    'main': {
      // Build, skipping quality checks and integration tests (but execute unit tests) so that the result of the build
      // can be sent as fast as possible to the devs. Note that we skip integration tests by using the FailSafe plugin
      // property "DskipITs".
      // In addition, we want the generated artifacts to be deployed to our remote Maven repository so that developers
      // can benefit from them even though some quality checks have not yet passed.
      // In // we start a build with the quality profile that executes various quality checks, and we run all the
      // integration tests just after this build.
      //
      // Note: We configure the snapshot extension repository in XWiki (-Psnapshots) in the generated
      // distributions to make it easy for developers to install snapshot extensions when they do manual tests.
      builds['Main'].call()

      parallel(
        'integration-tests' : {
          // Run all integration tests, with each module in its own node to parallelize the work.
          runIntegrationTests()
        },
        'distribution' : {
          // Note: We want the following behavior:
          // - if an error occurs during the previous build we don't want the subsequent builds to execute. This will
          //   happen since Jenkins will throw an exception and we don't catch it.
          // - if the previous build has failures (e.g. test execution failures), we want subsequent builds to execute
          //   since failures can be test flickers for ex, and it could still be interesting to get a distribution to
          //   test xwiki manually.

          // Build the distribution and everything the functional tests need (all on a single node - see the
          // 'Distribution and Flavor Test Setup' build definition for the rationale) before running the tests.
          builds['Distribution and Flavor Test Setup'].call()

          // Now run all functional tests in parallel, each on its own node.
          parallel(
            'flavor-test-ui': {
              // Run the Flavor UI tests
              builds['Flavor Test - UI'].call()
            },
            'flavor-test-misc': {
              // Run the Flavor Misc tests
              builds['Flavor Test - Misc'].call()
            },
            'flavor-test-storage': {
              // Run the Flavor Storage tests
              builds['Flavor Test - Storage'].call()
            },
            'flavor-test-escaping': {
              // Run the Flavor Escaping tests
              builds['Flavor Test - Escaping'].call()
            },
            'flavor-test-webstandards': {
              // Run the Flavor Webstandards tests
              // Note: -XX:ThreadStackSize=2048 is used to prevent a StackOverflowError error when using the HTML5 Nu
              // Validator (see https://bitbucket.org/sideshowbarker/vnu/issues/4/stackoverflowerror-error-when-running)
              builds['Flavor Test - Webstandards'].call()
            },
            'flavor-test-security': {
              // Run the Flavor Security tests
              builds['Flavor Test - Security'].call()
            }
          )
        }
      )
    },
    'testrelease': {
      // Simulate a release and verify all is fine, in preparation for the release day.
      builds['TestRelease'].call()
    },
    'quality': {
      // Run the quality checks
      builds['Quality'].call()
    }
  )
}

private void runIntegrationTests()
{
  def itModuleList
  node() {
    // Checkout platform to find all IT modules so that we can then parallelize executions across Jenkins agents.
    checkout skipChangeLog: true, scm: scm
    itModuleList = itModules()
  }

  xwikiITBuild {
    modules = itModuleList
  }
}

private void build(map)
{
  node(map.node ?: '') {
    buildInsideNode(map)
    if (map.publishNpmPackages) {
      publishNpmPackages()
    }
  }
}

// Publish the SNAPSHOT version of the npm packages built by the Maven build that just ran in this node: every package
// of the pnpm workspace that is not private, to the snapshot registry of the pom. It uses the publication script of the
// releases, from xwiki-dev-tools (xwiki-release-scripts/npm-publish/publish.sh).
// Note: this step lives here because xwiki-platform is the only repository publishing npm packages. It can move to
// xwikiBuild (xwiki-jenkins-pipeline), next to the Maven deploy, once another repository needs it.
private void publishNpmPackages()
{
  // Publish exactly when xwikiBuild deployed the Maven artifacts. A failed Maven build stops before this step, while a
  // build with failing tests (unstable) still deploys its artifacts, and thus publishes its npm packages too.
  def branchName = env['BRANCH_NAME']
  if (!isMasterBranch(branchName) && !isStableBranch(branchName) && !branchName?.startsWith('feature-deploy-')) {
    return
  }
  stage('Publish npm packages') {
    // Cloned outside of the workspace, so that it is never taken for a part of the project.
    def devTools = "${pwd(tmp: true)}/xwiki-dev-tools"
    sh "rm -rf '${devTools}' && git clone --depth 1 https://github.com/xwiki/xwiki-dev-tools.git '${devTools}'"
    // A failed publication fails the build, like a failed Maven deploy.
    sh "'${devTools}/xwiki-release-scripts/npm-publish/publish.sh' '${pwd()}'"
  }
}

private void buildInsideNode(map)
{
    // Note: the heap dump of the Maven JVM on OOM errors is configured and archived by xwikiBuild.
    xwikiBuild(map.name) {
      mavenOpts = map.mavenOpts ?: '-Xmx2048m -Xms512m'
      javadoc = false
      if (map.goals != null) {
        goals = map.goals
      }
      if (map.profiles != null) {
        profiles = map.profiles
      }
      if (map.properties != null) {
        properties = map.properties
      }
      // Keep builds for 30 days since we want to be able to see all builds if there are a lot at a given time, to be
      // able to identify flickers, etc.
      daysToKeepStr = '30'
      // We don't need to trigger xwiki-platform monthly since it's already the case of xwiki-commons
      monthlyTrigger = false
      if (map.pom != null) {
        pom = map.pom
      }
      if (map.mavenFlags != null) {
        mavenFlags = map.mavenFlags
      }
      if (map.sonar != null) {
        sonar = map.sonar
      }
      if (map.skipCheckout != null) {
        skipCheckout = map.skipCheckout
      }
      if (map.xvnc != null) {
        xvnc = map.xvnc
      }
      if (map.skipMail != null) {
        skipMail = map.skipMail
      }
      // Avoid duplicate changelogs in jenkins job execution UI page
      if (map.name != 'Main') {
        skipChangeLog = true
      }
      if (map.javaTool != null) {
        javaTool = map.javaTool
      }
    }
}

private void buildFunctionalTest(map)
{
  build(functionalTestSpec(map))
}

// Build specification shared by all the flavor functional-test builds: the passed parameters (e.g. skipCheckout) with
// the functional test profiles and the pom prefixed with the flavor test path. Kept separate from buildFunctionalTest()
// so it can be reused to run several of these builds sequentially on a single node.
private Map functionalTestSpec(map)
{
  return map + [
    profiles: 'legacy,integration-tests,jetty,hsqldb,firefox',
    pom     : "${getFlavorTestPrefix()}/${map.pom}"
  ]
}

// Build specification for the distribution, shared between the 'Distribution' entry and the flavor-test setup node.
private Map distributionSpec()
{
  return [
    name    : 'Distribution',
    profiles: 'legacy,integration-tests,snapshot',
    pom     : 'xwiki-platform-distribution/pom.xml'
  ]
}

