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
package com.xpn.xwiki.monitor.api;

import java.net.URL;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.apache.commons.collections4.queue.CircularFifoQueue;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.plugin.AbstractXWikiPlugin;

@Component
@Named(MonitorPlugin.PLUGIN_NAME)
@Singleton
public class MonitorPlugin extends AbstractXWikiPlugin
{
    static final String PLUGIN_NAME = "monitor";

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MonitorPlugin.class);

    private boolean bActive;

    private long duration = 0;

    private long nbrequests = 0;

    private Map<String, MonitorTimerSummary> timerSummaries = new HashMap<>();

    private CircularFifoQueue<MonitorData> lastTimerDataList = new CircularFifoQueue<>();

    private CircularFifoQueue<MonitorData> lastUnfinishedTimerDataList = new CircularFifoQueue<>();

    private Map<Thread, MonitorData> activeTimerDataList = new HashMap<>();

    /**
     * Create the plugin, used by the component manager.
     *
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    @Unstable
    public MonitorPlugin()
    {
        // The plugin name is the component hint, see AbstractXWikiPlugin#getName()
    }

    /**
     * Plugin constructor, used when the plugin is not created by the component manager.
     *
     * @param name the plugin name, ignored
     * @param className the plugin class name, ignored
     * @param context the XWiki context
     * @deprecated the plugin is a component, get it from the component manager instead of creating it
     */
    @Deprecated(since = "19.0.0RC1,18.10.1")
    public MonitorPlugin(String name, String className, XWikiContext context)
    {
        super(PLUGIN_NAME, className, context);
    }

    @Override
    public void init(XWikiContext context)
    {
        super.init(context);
        reset(context);
        long iActive = context.getWiki().ParamAsLong("xwiki.monitor", 0);
        setActive((iActive > 0));
    }

    public void reset(XWikiContext context)
    {
        this.timerSummaries = new HashMap<>();
        this.activeTimerDataList = new HashMap<>();
        this.duration = 0;
        this.nbrequests = 0;
        long size = context.getWiki().ParamAsLong("xwiki.monitor.lastlistsize", 20);
        this.lastTimerDataList = new CircularFifoQueue<>((int) size);
        this.lastUnfinishedTimerDataList = new CircularFifoQueue<>((int) size);
    }

    public void startRequest(String page, String action, URL url)
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata != null) {
                removeFromActiveTimerDataList(cthread);
                addToLastUnfinishedTimerDataList(mdata);
                LOGGER.debug("MONITOR: Thread [{}] for page [{}] did not call endRequest", cthread.getName(),
                    mdata.getWikiPage());
                mdata.endRequest(false);
            }
            mdata = new MonitorData(page, action, url, cthread.getName());
            this.activeTimerDataList.put(cthread, mdata);
        } catch (Throwable e) {
            LOGGER.debug("MONITOR: startRequest failed", e);
        }
    }

    private void addToLastUnfinishedTimerDataList(MonitorData mdata)
    {
        this.lastUnfinishedTimerDataList.add(mdata);
    }

    public void endRequest()
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata == null) {
                LOGGER.debug("MONITOR: Thread [{}] did not call startRequest", cthread.getName());
                return;
            }
            mdata.endRequest(true);
            addDuration(mdata.getDuration());
            addTimerDuration(mdata);
            removeFromActiveTimerDataList(cthread);
            addToTimerDataList(mdata);
        } catch (Throwable e) {
            LOGGER.debug("MONITOR: endRequest failed", e);
        }
    }

    private void removeFromActiveTimerDataList(Thread cthread)
    {
        if (this.activeTimerDataList.containsKey(cthread)) {
            this.activeTimerDataList.remove(cthread);
        }
    }

    private void addToTimerDataList(MonitorData mdata)
    {
        this.lastTimerDataList.add(mdata);
    }

    public void setWikiPage(String page)
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata != null) {
                mdata.setWikiPage(page);
            }
        } catch (Throwable e) {
            // TODO: log a warning instead of ignoring this exception.
            // Monitoring must never break the request being monitored.
        }
    }

    private void addTimerDuration(MonitorData mdata)
    {
        Map<String, MonitorTimerSummary> map = mdata.getTimerSummaries();
        Map<String, MonitorTimerSummary> gmap = getTimerSummaries();
        Iterator<MonitorTimerSummary> it = map.values().iterator();
        while (it.hasNext()) {
            MonitorTimerSummary stimer = it.next();
            MonitorTimerSummary gtimer = gmap.get(stimer.getName());
            if (gtimer == null) {
                gtimer = new MonitorTimerSummary(stimer.getName());
                gmap.put(stimer.getName(), gtimer);
            }
            gtimer.add(stimer);
        }
    }

    private void addDuration(long duration)
    {
        this.duration += duration;
        this.nbrequests++;
    }

    public CircularFifoQueue<MonitorData> getLastTimerData()
    {
        return this.lastTimerDataList;
    }

    public CircularFifoQueue<MonitorData> getLastUnfinishedTimerData()
    {
        return this.lastUnfinishedTimerDataList;
    }

    public void startTimer(String timername)
    {
        startTimer(timername, null);
    }

    public void startTimer(String timername, String desc)
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata != null) {
                mdata.startTimer(timername, desc);
            }
        } catch (Throwable e) {
            LOGGER.debug("MONITOR: startTimer for timer [{}] failed", timername, e);
        }
    }

    public void setTimerDesc(String timername, String desc)
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata != null) {
                mdata.setTimerDetails(timername, desc);
            }
        } catch (Throwable e) {
            LOGGER.debug("MONITOR: setTimerDesc for timer [{}] failed", timername, e);
        }
    }

    public void endTimer(String timername)
    {
        if (!isActive()) {
            return;
        }

        try {
            Thread cthread = Thread.currentThread();
            MonitorData mdata = this.activeTimerDataList.get(cthread);
            if (mdata != null) {
                mdata.endTimer(timername);
            }
        } catch (Throwable e) {
            LOGGER.debug("MONITOR: endTimer for timer [{}] failed", timername, e);
        }
    }

    public Map<Thread, MonitorData> getActiveTimerData()
    {
        return this.activeTimerDataList;
    }

    public Map<String, MonitorTimerSummary> getTimerSummaries()
    {
        return this.timerSummaries;
    }

    public long getDuration()
    {
        return this.duration;
    }

    public long getRequests()
    {
        return this.nbrequests;
    }

    public long getDuration(String timer)
    {
        MonitorTimerSummary tsummary = getTimerSummaries().get(timer);
        if (tsummary == null) {
            return 0;
        } else {
            return tsummary.getDuration();
        }
    }

    public long getNbCalls(String timer)
    {
        MonitorTimerSummary tsummary = getTimerSummaries().get(timer);
        if (tsummary == null) {
            return 0;
        } else {
            return tsummary.getNbCalls();
        }
    }

    public long getRequests(String timer)
    {
        MonitorTimerSummary tsummary = getTimerSummaries().get(timer);
        if (tsummary == null) {
            return 0;
        } else {
            return tsummary.getRequests();
        }
    }

    public boolean isActive()
    {
        return this.bActive;
    }

    public void setActive(boolean bActive)
    {
        this.bActive = bActive;
    }

}
