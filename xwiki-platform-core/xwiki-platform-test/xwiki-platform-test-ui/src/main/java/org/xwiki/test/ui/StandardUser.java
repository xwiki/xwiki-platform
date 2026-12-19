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

/**
 * The users a functional test's scenario can run as, from the least to the most privileged. A scenario runs as the
 * least privileged one it needs; superadmin is meant for the setup and cleanup of the tests, not for their scenarios.
 * A scenario that needs no user at all runs as guest, see {@link TestUtils#forceGuestUser()}.
 * <p>
 * Each standard user is created on the main wiki the first time {@link TestUtils#getOrCreateStandardUser} or
 * {@link TestUtils#loginAs} asks for it, and is then shared by all the tests. A test must thus
 * never modify a standard user (its profile, preferences or rights): a test needing a user with other settings asks
 * for a variant of a standard user by passing these settings, or creates its own user. For the same reason, a test
 * must not remove the global rights objects or group memberships it didn't create: a standard user that already
 * exists is reused as is, without granting its rights again on the main wiki.
 * <p>
 * The rights of a standard user apply on the main wiki. A test executed on a subwiki asks for the standard user with
 * {@link TestUtils#loginAs(StandardUser, org.xwiki.model.reference.WikiReference, Object...)} to get its rights on that
 * subwiki too, or with
 * {@link TestUtils#loginAsLocal(StandardUser, org.xwiki.model.reference.WikiReference, Object...)} to get a user of
 * that subwiki instead.
 *
 * @version $Id$
 * @since 17.10.17
 * @since 18.4.11
 * @since 18.10.2
 * @since 19.0.0RC1
 */
public enum StandardUser
{
    /**
     * A simple user: a member of {@code XWiki.XWikiAllGroup}, like any registered user, without any right of its own.
     */
    SIMPLE("TestUser"),

    /**
     * A simple user who is also allowed the script right on the wiki, for scripting features that don't need admin
     * right.
     */
    SCRIPT("TestScriptUser"),

    /**
     * An admin without programming right: a member of {@code XWiki.XWikiAdminGroup} who is allowed the admin right on
     * the wiki and denied the programming right at the user level, so it never has the programming right, even where
     * {@code XWiki.XWikiAdminGroup} has it (for example in the flavor tests, since the standard flavor allows it to
     * that group on the main wiki).
     */
    ADMIN("TestAdmin"),

    /**
     * An admin with programming right: a member of {@code XWiki.XWikiAdminGroup} who is allowed the admin and
     * programming rights on the wiki. The programming right can only be granted on the main wiki.
     */
    PROGRAMMING_ADMIN("TestProgrammingAdmin");

    private final String userName;

    StandardUser(String userName)
    {
        this.userName = userName;
    }

    /**
     * @return the name of the user when it's asked for without any setting, which is also the name of its profile page
     *     in the {@code XWiki} space, for example {@code TestAdmin}
     */
    public String getUserName()
    {
        return this.userName;
    }
}
