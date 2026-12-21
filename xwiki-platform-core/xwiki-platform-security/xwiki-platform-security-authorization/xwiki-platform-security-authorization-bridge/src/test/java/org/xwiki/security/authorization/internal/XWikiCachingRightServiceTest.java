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
package org.xwiki.security.authorization.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link XWikiCachingRightService}.
 *
 * @version $Id$
 */
@ReferenceComponentList
@OldcoreTest
class XWikiCachingRightServiceTest
{
    @MockComponent
    private AuthorizationManager authorizationManager;

    @MockComponent
    private ContextualAuthorizationManager contextualAuthorizationManager;

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    private XWikiCachingRightService rightService;

    private XWikiContext context;

    @BeforeEach
    void setUp()
    {
        this.context = this.oldcore.getXWikiContext();
        this.context.setWikiId("wiki");
        this.rightService = new XWikiCachingRightService();
    }

    @ParameterizedTest
    @ValueSource(strings = { "XWikiGuest", "xwikiguest", "XWIKIGUEST" })
    void checkAccessNormalizesGuestUserCaseInsensitive(String guestName) throws Exception
    {
        DocumentReference docReference = new DocumentReference("wiki", "Space", "Page");
        XWikiDocument doc = new XWikiDocument(docReference);
        this.context.setUserReference(new DocumentReference("wiki", "XWiki", guestName));
        when(this.contextualAuthorizationManager.hasAccess(Right.VIEW, docReference)).thenReturn(true);

        this.rightService.checkAccess("view", doc, this.context);

        assertNull(this.context.getUserReference());
    }

    @ParameterizedTest
    @ValueSource(strings = { "XWikiGuest", "xwikiguest", "XWIKIGUEST" })
    void hasAccessLevelNormalizesGuestUserCaseInsensitive(String guestName) throws Exception
    {
        DocumentReference docReference = new DocumentReference("wiki", "Space", "Page");

        this.rightService.hasAccessLevel("view", "wiki:XWiki." + guestName, "wiki:Space.Page", this.context);

        verify(this.authorizationManager).hasAccess(Right.VIEW, null, docReference);
    }

    @ParameterizedTest
    @ValueSource(strings = { "XWikiGuest", "xwikiguest", "XWIKIGUEST" })
    void hasProgrammingRightsWithDocNormalizesGuestContentAuthorCaseInsensitive(String guestName)
    {
        DocumentReference docReference = new DocumentReference("wiki", "Space", "Page");
        XWikiDocument doc = new XWikiDocument(docReference);
        doc.setContentAuthorReference(new DocumentReference("wiki", "XWiki", guestName));

        this.rightService.hasProgrammingRights(doc, this.context);

        verify(this.authorizationManager).hasAccess(Right.PROGRAM, null, new WikiReference("wiki"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "XWikiGuest", "xwikiguest", "XWIKIGUEST" })
    void hasProgrammingRightsWithoutDocNormalizesGuestContextUserCaseInsensitive(String guestName)
    {
        this.context.setUserReference(new DocumentReference("wiki", "XWiki", guestName));

        this.rightService.hasProgrammingRights(null, this.context);

        verify(this.authorizationManager).hasAccess(Right.PROGRAM, null, new WikiReference("wiki"));
    }
}
