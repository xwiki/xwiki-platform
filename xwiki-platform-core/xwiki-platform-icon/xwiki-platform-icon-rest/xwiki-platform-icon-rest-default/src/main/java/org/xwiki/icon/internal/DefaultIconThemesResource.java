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
package org.xwiki.icon.internal;

import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.Response;

import jakarta.inject.Provider;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.icon.IconException;
import org.xwiki.icon.IconManager;
import org.xwiki.icon.IconRenderer;
import org.xwiki.icon.IconSet;
import org.xwiki.icon.IconSetManager;
import org.xwiki.icon.rest.IconThemesResource;
import org.xwiki.icon.rest.model.jaxb.Icon;
import org.xwiki.icon.rest.model.jaxb.Icons;
import org.xwiki.icon.rest.model.jaxb.ObjectFactory;
import org.xwiki.model.ModelContext;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.rest.XWikiRestComponent;
import org.xwiki.skinx.RequiredSkinExtensionsRecorder;
import org.xwiki.wiki.descriptor.WikiDescriptorManager;
import org.xwiki.wiki.manager.WikiManagerException;

import static org.xwiki.icon.IconManager.META_DATA_CSS_CLASS;
import static org.xwiki.icon.IconManager.META_DATA_ICON_SET_TYPE;
import static org.xwiki.icon.IconManager.META_DATA_URL;

/**
 * Default implementation of {@link IconThemesResource}.
 *
 * @version $Id$
 * @since 13.4RC1
 */
@Component
@Named("org.xwiki.icon.internal.DefaultIconThemesResource")
@Singleton
public class DefaultIconThemesResource implements IconThemesResource, XWikiRestComponent
{
    @Inject
    private ModelContext modelContext;

    @Inject
    private IconManager iconManager;

    @Inject
    private IconSetManager iconSetManager;
    
    @Inject
    private WikiDescriptorManager wikiDescriptorManager;

    // We have to rely on a provider as we want to get a different instance per request.
    @Inject
    private Provider<RequiredSkinExtensionsRecorder> skinExtensionsRecorderProvider;

    @Inject
    private IconRenderer iconRenderer;

    @Override
    public Response getIconsByTheme(String wikiId, String iconTheme, List<String> names)
    {
        return iconsByTheme(wikiId, iconTheme, names);
    }

    @Override
    public Response getIcons(String wikiName, List<String> names)
    {
        return iconsByTheme(wikiName, null, names);
    }

    private Response iconsByTheme(String wikiId, String iconTheme, List<String> iconNames)
    {
        wikiExists(wikiId);

        // Save the current entity reference. It will be restored on the method is finished.
        EntityReference oldEntityReference = this.modelContext.getCurrentEntityReference();
        try {
            // Set the requested wiki.
            this.modelContext.setCurrentEntityReference(new WikiReference(wikiId));
            RequiredSkinExtensionsRecorder skinExtensionsRecorder = this.skinExtensionsRecorderProvider.get();
            skinExtensionsRecorder.start();
            IconSet iconSet = getIconSet(iconTheme);
            if (iconSet == null) {
                throw new WebApplicationException(Response.Status.NOT_FOUND);
            }
            this.iconRenderer.use(iconSet);
            Icons icons = getIcons(iconSet, iconNames);
            String skinExtensions = skinExtensionsRecorder.stop();
            return Response.ok(icons)
                .header(RequiredSkinExtensionsRecorder.XWIKI_SKIN_EXTENSIONS_DEFAULT_HEADER, skinExtensions)
                .build();
        } catch (IconException e) {
            throw new WebApplicationException(e, Response.Status.INTERNAL_SERVER_ERROR);
        } finally {
            // Restore the old entity reference in the context.
            this.modelContext.setCurrentEntityReference(oldEntityReference);
        }
    }

    private Icons getIcons(IconSet iconSet, List<String> iconNames) throws IconException
    {
        ObjectFactory objectFactory = new ObjectFactory();
        Icons icons = objectFactory.createIcons();
        // Loaded only when an icon is missing from the requested icon set, which is the uncommon case.
        IconSet fallbackIconSet = null;
        for (String iconName : iconNames) {
            // Icons missing from the requested icon set are taken from the default icon set, as the icon script and
            // Java APIs do, so that an icon theme defining only some icons still displays all of them.
            IconSet resolvedIconSet = null;
            if (this.iconManager.hasIcon(iconSet.getName(), iconName)) {
                resolvedIconSet = iconSet;
            } else if (iconName != null) {
                if (fallbackIconSet == null) {
                    fallbackIconSet = getFallbackIconSet(iconSet);
                }
                if (fallbackIconSet != iconSet && this.iconManager.hasIcon(fallbackIconSet.getName(), iconName)) {
                    resolvedIconSet = fallbackIconSet;
                }
            }
            if (resolvedIconSet != null) {
                String iconSetName = resolvedIconSet.getName();
                Map<String, Object> metaData = this.iconManager.getMetaData(iconName, iconSetName);
                icons.getIcons().add(convertMapToIcon(objectFactory, metaData, iconName, iconSetName));
            } else if (iconName != null) {
                // We only add non null icon names to the missing icons list.
                icons.getMissingIcons().add(iconName);
            }
        }
        return icons;
    }

    /**
     * @param iconSet the requested icon set
     * @return the default icon set, activated so that its resources (for example its CSS) are returned along with
     *     the icons taken from it, or the requested icon set when it is the default one
     */
    private IconSet getFallbackIconSet(IconSet iconSet) throws IconException
    {
        IconSet defaultIconSet = this.iconSetManager.getDefaultIconSet();
        if (defaultIconSet.getName().equals(iconSet.getName())) {
            return iconSet;
        }
        this.iconRenderer.use(defaultIconSet);
        return defaultIconSet;
    }

    private IconSet getIconSet(String iconSetName) throws IconException
    {
        IconSet iconSet;
        if (iconSetName == null) {
            iconSet = this.iconSetManager.getCurrentIconSet();
            // Fallback to the default icon set if no current icon set is defined.
            if (iconSet == null) {
                iconSet = this.iconSetManager.getDefaultIconSet();
            }
        } else {
            iconSet = this.iconSetManager.getIconSet(iconSetName);
        }
        return iconSet;
    }

    private Icon convertMapToIcon(ObjectFactory objectFactory, Map<String, Object> metaData, String iconName,
        String setName)
    {
        Icon icon = objectFactory.createIcon();
        icon.setName(iconName);
        icon.setIconSetName(setName);
        icon.setIconSetType((String) metaData.get(META_DATA_ICON_SET_TYPE));
        String cssClass = (String) metaData.get(META_DATA_CSS_CLASS);
        if (StringUtils.isNotEmpty(cssClass)) {
            icon.setCssClass(cssClass);
        }
        String url = (String) metaData.get(META_DATA_URL);
        if (StringUtils.isNotEmpty(url)) {
            icon.setUrl(url);
        }
        return icon;
    }

    /**
     * Throw an exception if the wiki does not exist.
     *
     * @param wikiId a wiki id to validate
     */
    private void wikiExists(String wikiId)
    {
        try {
            if (!this.wikiDescriptorManager.exists(wikiId)) {
                throw new WebApplicationException(Response.Status.NOT_FOUND);
            }
        } catch (WikiManagerException e) {
            throw new WebApplicationException(e, Response.Status.INTERNAL_SERVER_ERROR);
        }
    }
}
