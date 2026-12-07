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
package com.xpn.xwiki.plugin.packaging;

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.api.Api;
import com.xpn.xwiki.plugin.AbstractXWikiPlugin;
import com.xpn.xwiki.plugin.XWikiPluginInterface;

/**
 * @version $Id$
 * @deprecated use Filter framework instead
 */
@Component
@Named(PackagePlugin.PLUGIN_NAME)
@Singleton
@Deprecated(since = "5.2")
public class PackagePlugin extends AbstractXWikiPlugin
{
    static final String PLUGIN_NAME = "package";

    /**
     * Create the plugin, used by the component manager.
     *
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    @Unstable
    public PackagePlugin()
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
    public PackagePlugin(String name, String className, XWikiContext context)
    {
        super(PLUGIN_NAME, className, context);
        init(context);
    }

    @Override
    public Api getPluginApi(XWikiPluginInterface plugin, XWikiContext context)
    {
        try {
            return new PackageAPI(new Package(), context);
        } catch (PackageException e) {
            return null;
        }
    }

    @Override
    public void flushCache()
    {
        // Nothing to do, this plugin does not use any cache.
    }

    @Override
    public void init(XWikiContext context)
    {
        super.init(context);
    }
}
