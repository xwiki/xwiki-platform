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
package com.xpn.xwiki.plugin.skinx;

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.stability.Unstable;
import org.xwiki.xml.XMLUtils;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.plugin.XWikiPluginInterface;

/**
 * Skin Extension plugin that allows pulling javascript files from JAR resources.
 *
 * @version $Id$
 * @since 1.3
 */
@Component(roles = XWikiPluginInterface.class)
@Named(JsResourceSkinExtensionPlugin.PLUGIN_NAME)
@Singleton
public class JsResourceSkinExtensionPlugin extends AbstractResourceSkinExtensionPlugin
{
    static final String PLUGIN_NAME = "jsrx";

    /**
     * Create the plugin, used by the component manager.
     *
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    @Unstable
    public JsResourceSkinExtensionPlugin()
    {
        // The plugin name is the component hint, see AbstractXWikiPlugin#getName()
    }

    /**
     * XWiki plugin constructor.
     *
     * @param name The name of the plugin, which can be used for retrieving the plugin API from velocity. Unused.
     * @param className The canonical classname of the plugin. Unused.
     * @param context The current request context.
     * @see com.xpn.xwiki.plugin.XWikiDefaultPlugin#XWikiDefaultPlugin(String, String, com.xpn.xwiki.XWikiContext)
     * @deprecated the plugin is a component, get it from the component manager instead of creating it
     */
    @Deprecated(since = "19.0.0RC1,18.10.1")
    public JsResourceSkinExtensionPlugin(String name, String className, XWikiContext context)
    {
        super(PLUGIN_NAME, className, context);
    }

    @Override
    protected String getAction()
    {
        return "jsx";
    }

    @Override
    protected String generateLink(String url, String resourceName, XWikiContext context)
    {
        StringBuilder result =
            new StringBuilder("<script src='").append(XMLUtils.escapeAttributeValue(url)).append("'");

        if (isDefer(resourceName, context)) {
            result.append(" defer='defer'");
        }

        result.append("></script>\n");
        return result.toString();
    }

    /**
     * {@inheritDoc}
     * <p>
     * We must override this method since the plugin manager only calls it for classes that provide their own
     * implementation, and not an inherited one.
     * </p>
     *
     * @see AbstractSkinExtensionPlugin#endParsing(String, XWikiContext)
     */
    @Override
    public String endParsing(String content, XWikiContext context)
    {
        return super.endParsing(content, context);
    }
}
