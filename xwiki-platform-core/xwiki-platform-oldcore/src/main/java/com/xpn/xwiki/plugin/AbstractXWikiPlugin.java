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
package com.xpn.xwiki.plugin;

import jakarta.inject.Inject;

import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;

/**
 * Base class for the plugins registered as {@link XWikiPluginInterface} components, which the plugin manager loads
 * without them being listed in {@code xwiki.cfg} (for example when they are provided by an installed extension).
 * <p>
 * The plugin name is the component hint, so a plugin implementation only needs to be declared as a component:
 *
 * <pre>
 * &#64;Component
 * &#64;Named("myplugin")
 * &#64;Singleton
 * public class MyPlugin extends AbstractXWikiPlugin
 * {
 *     ...
 * }
 * </pre>
 *
 * The component also needs to be listed in {@code META-INF/components.txt}, like any other component.
 * <p>
 * A plugin can also still be created outside of a component manager (for example when its class is listed in
 * {@code xwiki.cfg}), through the {@link #AbstractXWikiPlugin(String, String, XWikiContext)} constructor, its name
 * being then the one passed to that constructor.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 * @deprecated the plugin technology is deprecated, consider rewriting as components
 */
@Unstable
@Deprecated(since = "19.0.0RC1,18.10.1")
// Deprecated like the rest of the plugin technology it helps using, and to be removed along with it
@SuppressWarnings("java:S1133")
public abstract class AbstractXWikiPlugin extends XWikiDefaultPlugin
{
    @Inject
    private ComponentDescriptor<XWikiPluginInterface> descriptor;

    /**
     * Default constructor, used by the component manager.
     */
    protected AbstractXWikiPlugin()
    {
        // The name is the component hint, see getName()
        super(null, null, null);
    }

    /**
     * Constructor used when the plugin is not created by a component manager (for example when its class is listed in
     * {@code xwiki.cfg}).
     *
     * @param name the name of the plugin, used when the plugin was not created by a component manager
     * @param className the class name of the plugin
     * @param context the XWiki context
     * @deprecated use {@link #AbstractXWikiPlugin()} and register the plugin as a component instead
     */
    @Deprecated(since = "19.0.0RC1,18.10.1")
    protected AbstractXWikiPlugin(String name, String className, XWikiContext context)
    {
        super(name, className, context);
    }

    /**
     * {@inheritDoc}
     * <p>
     * The name of the plugin is the hint of the component, or the name passed to the constructor when the plugin was
     * not created by a component manager.
     */
    @Override
    public String getName()
    {
        return this.descriptor != null ? this.descriptor.getRoleHint() : super.getName();
    }
}
