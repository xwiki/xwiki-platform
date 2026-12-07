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
package org.xwiki.extension.distribution.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.bridge.event.ActionExecutingEvent;
import org.xwiki.bridge.event.ApplicationReadyEvent;
import org.xwiki.configuration.internal.MemoryConfigurationSource;
import org.xwiki.extension.distribution.internal.DistributionManager.DistributionState;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWikiContext;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Validate {@link DistributionInitializerListener}, with the real {@link DistributionConfiguration} reading the
 * {@code xwiki.properties} keys that enable or disable the automatic start of the Distribution Wizard.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList(DistributionConfiguration.class)
class DistributionInitializerListenerTest
{
    private static final String SUBWIKI = "subwiki";

    private static final String MAIN_WIKI_KEY = "distribution.automaticStartOnMainWiki";

    private static final String WIKI_KEY = "distribution.automaticStartOnWiki";

    @MockComponent
    private DistributionManager distributionManager;

    @InjectMockComponents
    private DistributionInitializerListener listener;

    private MemoryConfigurationSource configurationSource;

    @BeforeComponent
    void beforeComponent(MockitoComponentManager componentManager) throws Exception
    {
        this.configurationSource = componentManager.registerMemoryConfigurationSource();
    }

    @BeforeEach
    void beforeEach()
    {
        // An empty farm (the DATA folder and the database were deleted), viewed by a user allowed to use the wizard.
        when(this.distributionManager.getFarmDistributionState()).thenReturn(DistributionState.NEW);
        when(this.distributionManager.canDisplayDistributionWizard()).thenReturn(true);
    }

    /**
     * Automates the manual test
     * <a href="https://test.xwiki.org/xwiki/bin/view/Upgrade%20tests/Disable%20Distribution%20Wizard">Disable
     * Distribution Wizard</a> on the main wiki.
     */
    @Test
    void distributionWizardDoesNotStartOnMainWikiWhenDisabled()
    {
        // Steps 1 and 2: set distribution.automaticStartOnMainWiki and distribution.automaticStartOnWiki to false.
        this.configurationSource.setProperty(MAIN_WIKI_KEY, false);
        this.configurationSource.setProperty(WIKI_KEY, false);

        // Steps 3 and 4: start XWiki on an empty farm, then view the main wiki.
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);
        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(true, "xwiki"));

        // Expected result: the Distribution Wizard doesn't start.
        verify(this.distributionManager, never()).startFarmJob();
        verify(this.distributionManager, never()).startWikiJob(anyString(), anyBoolean());
    }

    @Test
    void distributionWizardStartsOnMainWikiByDefault()
    {
        this.listener.onEvent(new ApplicationReadyEvent(), null, null);
        // The Distribution Wizard is interactive by default: it is not started before a user views the wiki.
        verify(this.distributionManager, never()).startFarmJob();

        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(true, "xwiki"));

        verify(this.distributionManager).startFarmJob();
    }

    @Test
    void distributionWizardStartsOnMainWikiWhenEnabled()
    {
        this.configurationSource.setProperty(MAIN_WIKI_KEY, true);
        this.configurationSource.setProperty(WIKI_KEY, false);

        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(true, "xwiki"));

        verify(this.distributionManager).startFarmJob();
    }

    /**
     * Automates the manual test
     * <a href="https://test.xwiki.org/xwiki/bin/view/Upgrade%20tests/Disable%20Distribution%20Wizard">Disable
     * Distribution Wizard</a> on a subwiki.
     */
    @Test
    void distributionWizardDoesNotStartOnSubwikiWhenDisabled()
    {
        // Steps 1 and 2: set distribution.automaticStartOnMainWiki and distribution.automaticStartOnWiki to false.
        this.configurationSource.setProperty(MAIN_WIKI_KEY, false);
        this.configurationSource.setProperty(WIKI_KEY, false);

        // Steps 3 and 4: start XWiki on an empty farm, then view a subwiki.
        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(false, SUBWIKI));

        // Expected result: the Distribution Wizard doesn't start.
        verify(this.distributionManager, never()).startWikiJob(anyString(), anyBoolean());
        verify(this.distributionManager, never()).startFarmJob();
    }

    @Test
    void distributionWizardStartsOnSubwikiByDefault()
    {
        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(false, SUBWIKI));

        verify(this.distributionManager).startWikiJob(SUBWIKI, true);
    }

    @Test
    void distributionWizardStartsOnSubwikiWhenOnlyDisabledOnMainWiki()
    {
        this.configurationSource.setProperty(MAIN_WIKI_KEY, false);
        this.configurationSource.setProperty(WIKI_KEY, true);

        this.listener.onEvent(new ActionExecutingEvent("view"), null, mockContext(false, SUBWIKI));

        verify(this.distributionManager).startWikiJob(SUBWIKI, true);
        verify(this.distributionManager, never()).startFarmJob();
    }

    private XWikiContext mockContext(boolean mainWiki, String wikiId)
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        when(xcontext.isMainWiki()).thenReturn(mainWiki);
        when(xcontext.getWikiId()).thenReturn(wikiId);
        return xcontext;
    }
}
