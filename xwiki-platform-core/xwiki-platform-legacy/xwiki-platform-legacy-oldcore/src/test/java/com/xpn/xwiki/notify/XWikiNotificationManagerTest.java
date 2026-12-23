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
package com.xpn.xwiki.notify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Verify the {@link XWikiNotificationManager}
 * 
 * @version $Id$
 */
@Deprecated
class XWikiNotificationManagerTest
{
    private XWikiNotificationManager notificationManager;

    @BeforeEach
    void setUp()
    {
        this.notificationManager = new XWikiNotificationManager();
    }

    @Test
    void removeRuleFromNamedRule()
    {
        XWikiNotificationRule rule1 = getDummyNotificationRule();
        XWikiNotificationRule rule2 = getDummyNotificationRule();
        assertNull(this.notificationManager.getNamedRules("testrule"));
        this.notificationManager.addNamedRule("testrule", rule1);
        this.notificationManager.addNamedRule("testrule", rule2);
        assertEquals(2, this.notificationManager.getNamedRules("testrule").size());
        this.notificationManager.removeNamedRule("testrule", rule1);
        assertEquals(1, this.notificationManager.getNamedRules("testrule").size());
        this.notificationManager.removeNamedRule("testrule", rule2);
        assertNull(this.notificationManager.getNamedRules("testrule"));
    }

    @Test
    void removeNamedRule()
    {
        assertNull(this.notificationManager.getNamedRules("testrule"));
        this.notificationManager.addNamedRule("testrule", getDummyNotificationRule());
        this.notificationManager.addNamedRule("testrule", getDummyNotificationRule());
        assertEquals(2, this.notificationManager.getNamedRules("testrule").size());
        this.notificationManager.removeNamedRule("testrule");
        assertNull(this.notificationManager.getNamedRules("testrule"));
    }

    private XWikiNotificationRule getDummyNotificationRule()
    {
        return new XWikiNotificationRule()
        {
            @Override
            public void preverify(XWikiDocument newdoc, XWikiDocument olddoc, XWikiContext context)
            {
                // Nothing to do, this test rule does not need to react to notifications.
            }

            @Override
            public void preverify(XWikiDocument doc, String action, XWikiContext context)
            {
                // Nothing to do, this test rule does not need to react to notifications.
            }

            @Override
            public void verify(XWikiDocument newdoc, XWikiDocument olddoc, XWikiContext context)
            {
                // Nothing to do, this test rule does not need to react to notifications.
            }

            @Override
            public void verify(XWikiDocument doc, String action, XWikiContext context)
            {
                // Nothing to do, this test rule does not need to react to notifications.
            }
        };
    }
}
