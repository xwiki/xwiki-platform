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
package org.xwiki.test.debian;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.testcontainers.containers.Container;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.MountableFile;

import com.github.dockerjava.api.model.Capability;

/**
 * A Debian system running systemd, on which Debian packages can be installed like on a real machine.
 *
 * @version $Id$
 * @since 17.10.17
 * @since 18.4.11
 * @since 18.10.3
 * @since 19.0.0RC1
 */
class DebianContainer extends GenericContainer<DebianContainer>
{
    private static final int HTTP_PORT = 8080;

    private static final long MEMORY = 3L * 1024 * 1024 * 1024;

    private static final String PACKAGES_PATH = "/packages";

    /**
     * Make a version of Java available, from Adoptium when the system does not provide it. The first parameter is the
     * version, and the second one is the option to pass to APT: {@code -y} to install it, or {@code -s} to leave it
     * to the dependencies of the packages when the system provides it.
     */
    private static final String JAVA_SETUP = """
        apt-get install %2$s --no-install-recommends openjdk-%1$s-jre-headless || ( \
          apt-get install -y --no-install-recommends ca-certificates curl \
          && curl -fsSL -o /etc/apt/keyrings/adoptium.asc \
            https://packages.adoptium.net/artifactory/api/gpg/key/public \
          && . /etc/os-release \
          && echo "deb [signed-by=/etc/apt/keyrings/adoptium.asc] https://packages.adoptium.net/artifactory/deb \
            $VERSION_CODENAME main" > /etc/apt/sources.list.d/adoptium.list \
          && apt-get update && apt-get install -y --no-install-recommends temurin-%1$s-jre )""";

    /**
     * @param baseImage the Docker image of the Debian (or derived) system to use
     * @param requiredJavaVersion the major version of Java on which the packages to install depend
     * @param javaVersion the major version of Java to use
     */
    DebianContainer(String baseImage, String requiredJavaVersion, String javaVersion)
    {
        super(new ImageFromDockerfile().withDockerfileFromBuilder(builder -> builder
            .from(baseImage)
            .run("apt-get update && apt-get install -y --no-install-recommends systemd systemd-sysv dbus procps"
                // The Docker images forbid packages to start services, contrary to a real system.
                + " && rm -f /usr/sbin/policy-rc.d"
                // Not needed, and not meant to be executed in a container.
                + " && systemctl mask getty.target console-getty.service systemd-logind.service"
                + " apt-daily.timer apt-daily-upgrade.timer")
            .run(JAVA_SETUP.formatted(requiredJavaVersion, "-s"))
            .run(javaVersion.equals(requiredJavaVersion) ? "true" : JAVA_SETUP.formatted(javaVersion, "-y"))
            // Indicate to systemd that it's executed in a container.
            .env("container", "docker")
            // systemd needs to be able to create control groups.
            .cmd("sh", "-c", "mount -o remount,rw /sys/fs/cgroup && exec /lib/systemd/systemd")
            .build()));

        withExposedPorts(HTTP_PORT);
        withTmpFs(Map.of("/run", "rw", "/run/lock", "rw"));
        // What systemd needs to start, and to apply the restrictions configured in the services (ProtectSystem, etc.).
        // It's far less than a privileged container, which would have access to the devices of the host.
        withCreateContainerCmdModifier(command -> command.getHostConfig()
            .withCgroupnsMode("private")
            .withCapAdd(Capability.SYS_ADMIN)
            .withSecurityOpts(List.of("apparmor=unconfined", "seccomp=unconfined"))
            .withMemory(MEMORY));
        waitingFor(Wait.forSuccessfulCommand("systemctl is-active --quiet multi-user.target"));
    }

    /**
     * Install packages the way a user would do it, letting APT find the dependencies.
     *
     * @param packages the packages to install
     */
    void installPackages(List<Path> packages) throws IOException, InterruptedException
    {
        for (Path path : packages) {
            copyFileToContainer(MountableFile.forHostPath(path), PACKAGES_PATH + '/' + path.getFileName());
        }
        executeSuccessfully("DEBIAN_FRONTEND=noninteractive apt-get install -y " + PACKAGES_PATH + "/*.deb");
    }

    /**
     * Install again the packages passed to {@link #installPackages(List)}. The scripts of the packages are called the
     * same way as during an upgrade.
     */
    void reinstallPackages() throws IOException, InterruptedException
    {
        executeSuccessfully(
            "DEBIAN_FRONTEND=noninteractive apt-get install -y --reinstall " + PACKAGES_PATH + "/*.deb");
    }

    /**
     * Remove a package, and those which depend on it.
     *
     * @param packageName the name of the package to remove
     * @param purge true if the configuration should be removed too
     */
    void removePackage(String packageName, boolean purge) throws IOException, InterruptedException
    {
        executeSuccessfully(
            "DEBIAN_FRONTEND=noninteractive apt-get %s -y %s".formatted(purge ? "purge" : "remove", packageName));
    }

    /**
     * Install again the packages passed to {@link #installPackages(List)}, the way it would be done on a system which
     * was not booted with systemd (for example when building an image).
     */
    void reinstallPackagesWithoutSystemd() throws IOException, InterruptedException
    {
        // The existence of /run/systemd/system is how the tools find out if systemd is running: hide it from them.
        executeSuccessfully("unshare --mount sh -c 'mount -t tmpfs tmpfs /run/systemd"
            + " && DEBIAN_FRONTEND=noninteractive apt-get install -y --reinstall %s/*.deb'".formatted(PACKAGES_PATH));
    }

    /**
     * Modify one of the packages passed to {@link #installPackages(List)}, to simulate a new version of it.
     *
     * @param fileName the name of the file of the package
     * @param path the absolute path of the text file to modify, among those installed by the package
     * @param line the line to add at the end of the file
     */
    void appendToPackagedFile(String fileName, String path, String line) throws IOException, InterruptedException
    {
        executeSuccessfully("""
            set -e
            content=$(mktemp -d)
            dpkg-deb -R '%1$s' "$content"
            echo '%3$s' >> "$content%2$s"
            dpkg-deb -b "$content" '%1$s'
            rm -r "$content"
            """.formatted(PACKAGES_PATH + '/' + fileName, path, line));
    }

    /**
     * @param packageName the name of a package
     * @return true if the package can be installed from the repositories of the system
     */
    boolean isAvailable(String packageName) throws IOException, InterruptedException
    {
        return execInContainer("apt-get", "install", "-s", packageName).getExitCode() == 0;
    }

    /**
     * @param javaVersion the major version of Java
     * @return the path in which this version is installed
     */
    String getJavaHome(String javaVersion) throws IOException, InterruptedException
    {
        return executeSuccessfully(("find /usr/lib/jvm -maxdepth 1 -type d "
            + "'(' -name 'java-%1$s-openjdk-*' -o -name 'temurin-%1$s-*' ')' | grep .").formatted(javaVersion));
    }

    /**
     * @param command the shell command to execute
     * @return the standard output of the command
     */
    String executeSuccessfully(String command) throws IOException, InterruptedException
    {
        Container.ExecResult result = execInContainer("sh", "-c", command);
        if (result.getExitCode() != 0) {
            throw new AssertionError("Command [%s] failed with code [%s]:%n%s%n%s".formatted(command,
                result.getExitCode(), result.getStdout(), result.getStderr()));
        }

        return result.getStdout().trim();
    }

    /**
     * @param path the path of a directory
     * @return the sorted names of the files and directories it contains
     */
    List<String> list(String path) throws IOException, InterruptedException
    {
        return executeSuccessfully("ls " + path).lines().toList();
    }

    /**
     * @param service the name of the service
     * @param property the name of the systemd property
     * @return the value of the property
     */
    String getServiceProperty(String service, String property) throws IOException, InterruptedException
    {
        return executeSuccessfully("systemctl show --value -p %s %s".formatted(property, service));
    }

    /**
     * @param service the name of the service
     * @return everything the service logged since it was installed
     */
    String getServiceLog(String service) throws IOException, InterruptedException
    {
        return executeSuccessfully("journalctl --no-pager -o cat -u " + service);
    }

    /**
     * Wait for XWiki to answer.
     *
     * @param path the path of the page to request
     */
    void waitForHTTP(String path)
    {
        Wait.forHttp(path).forPort(HTTP_PORT).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(3))
            .waitUntilReady(this);
    }
}
