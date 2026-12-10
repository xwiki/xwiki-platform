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
package org.xwiki.search.solr.internal.version;

import java.util.Locale;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.search.solr.SolrIndexVersionContributor;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;

/**
 * The default locale and the available locales of the wiki.
 * <p>
 * Every indexed entity depends on them: they determine the locales an entry is listed under and the locales of the
 * analyzed copies of the text of objects, object properties and attachments, and the real locale of the default
 * translation of a document is the default locale of its wiki. The value is the default locale followed by the sorted
 * available locales, e.g. {@code en;de,en,fr}.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Named(LocalesSolrIndexVersionContributor.NAME)
@Singleton
public class LocalesSolrIndexVersionContributor implements SolrIndexVersionContributor
{
    /**
     * The name of this part of the index version.
     */
    public static final String NAME = "locales";

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Override
    public String getVersion(WikiReference wiki)
    {
        XWikiContext xcontext = this.xcontextProvider.get();
        String currentWiki = xcontext.getWikiId();
        try {
            xcontext.setWikiId(wiki.getName());

            XWiki xwiki = xcontext.getWiki();
            String availableLocales = xwiki.getAvailableLocales(xcontext).stream().map(Locale::toString).sorted()
                .distinct().collect(Collectors.joining(","));

            return xwiki.getDefaultLocale(xcontext) + ";" + availableLocales;
        } finally {
            xcontext.setWikiId(currentWiki);
        }
    }
}
