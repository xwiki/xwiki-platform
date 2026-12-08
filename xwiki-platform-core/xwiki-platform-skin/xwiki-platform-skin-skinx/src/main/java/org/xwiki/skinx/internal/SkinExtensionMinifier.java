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
package org.xwiki.skinx.internal;

import java.util.concurrent.ExecutionException;

import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.cache.Cache;
import org.xwiki.cache.CacheException;
import org.xwiki.cache.CacheManager;
import org.xwiki.cache.config.CacheConfiguration;
import org.xwiki.cache.eviction.EntryEvictionConfiguration;
import org.xwiki.cache.eviction.LRUEvictionConfiguration;
import org.xwiki.cache.internal.CacheLoader;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentLifecycleException;
import org.xwiki.component.phase.Disposable;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.skinx.SkinExtensionConfiguration;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.web.sx.Extension;
import com.xpn.xwiki.web.sx.JsExtension.JsCompressor;
import com.xpn.xwiki.web.sx.SxCompressor;

/**
 * Minifies the code of skin extensions and caches the result, so that the same code is minified only once even when
 * it is requested by many clients that don't cache it, like crawlers. The cache key is computed from the code itself
 * (and everything else the minified code and its source map depend on), so the cache never needs to be invalidated
 * when a skin extension is modified, and it also works for skin extensions whose code is generated on each request.
 *
 * @version $Id$
 * @since 19.0.0RC1
 * @since 18.10.1
 */
@Component(roles = SkinExtensionMinifier.class)
@Singleton
public class SkinExtensionMinifier implements Initializable, Disposable
{
    /**
     * The identifier of the cache of minified skin extensions, which can be used to configure it.
     */
    public static final String CACHE_ID = "skinx.minified";

    private static final int CACHE_MAX_ENTRIES = 500;

    /**
     * Remove the minified code of skin extensions that weren't requested for 20 hours, like old versions of modified
     * skin extensions or code that is generated differently on each request.
     */
    private static final int CACHE_MAX_IDLE_SECONDS = 20 * 60 * 60;

    private static final char KEY_SEPARATOR = '/';

    @Inject
    private CacheManager cacheManager;

    @Inject
    private SkinExtensionConfiguration configuration;

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private Logger logger;

    private final CacheLoader<MinifiedSkinExtension, RuntimeException> cacheLoader = new CacheLoader<>();

    private Cache<MinifiedSkinExtension> cache;

    @Override
    public void initialize() throws InitializationException
    {
        LRUEvictionConfiguration eviction = new LRUEvictionConfiguration(CACHE_MAX_ENTRIES);
        eviction.setMaxIdle(CACHE_MAX_IDLE_SECONDS);
        CacheConfiguration cacheConfiguration = new CacheConfiguration(CACHE_ID);
        cacheConfiguration.put(EntryEvictionConfiguration.CONFIGURATIONID, eviction);

        try {
            this.cache = this.cacheManager.createNewCache(cacheConfiguration);
        } catch (CacheException e) {
            throw new InitializationException(
                String.format("Failed to create the cache of minified skin extensions [%s].", CACHE_ID), e);
        }
    }

    @Override
    public void dispose() throws ComponentLifecycleException
    {
        if (this.cache != null) {
            this.cache.dispose();
        }
    }

    /**
     * Minifies the given skin extension code, or returns the cached result of a previous minification of the same
     * code. When several threads minify the same code at the same time, only one of them runs the minifier and the
     * others wait for its result.
     *
     * @param source the code to minify
     * @param extensionType the type of skin extension, which provides the minifier
     * @return the minified code and its source map
     */
    public MinifiedSkinExtension minify(String source, Extension extensionType)
    {
        String sourceFileName = getSourceFileName();
        String key = getCacheKey(source, extensionType, sourceFileName);

        MinifiedSkinExtension result = this.cache.get(key);
        if (result == null) {
            try {
                result = this.cacheLoader.loadAndStoreInCache(key, k -> {
                    // Another thread may have stored the result since the lookup above, after its load finished and
                    // thus could no longer be shared.
                    MinifiedSkinExtension cached = this.cache.get(k);
                    return cached != null ? cached : minifyUncached(source, extensionType);
                }, this.cache::set);
            } catch (ExecutionException e) {
                this.logger.warn("Failed to minify the skin extension [{}]. Root cause is [{}].", sourceFileName,
                    ExceptionUtils.getRootCauseMessage(e));
                result = new MinifiedSkinExtension(source, null);
            }
        }

        return result;
    }

    private MinifiedSkinExtension minifyUncached(String source, Extension extensionType)
    {
        SxCompressor compressor = extensionType.getCompressor();
        String code = compressor.compress(source);
        String sourceMap = compressor instanceof JsCompressor jsCompressor ? jsCompressor.getSourceMap() : null;
        return new MinifiedSkinExtension(code, sourceMap);
    }

    private String getCacheKey(String source, Extension extensionType, String sourceFileName)
    {
        // Besides the code, the result depends on the minifier (the type of skin extension), on the strict mode (for
        // JavaScript) and on the source file name passed to the minifier, which ends up in the source map. The class
        // name is prefixed with its length and the source file name, which can contain any character, comes last, so
        // that two different combinations can't produce the same key.
        return DigestUtils.sha256Hex(source) + KEY_SEPARATOR
            + this.configuration.shouldRunJavaScriptInStrictMode() + KEY_SEPARATOR
            + extensionType.getClassName().length() + KEY_SEPARATOR + extensionType.getClassName() + KEY_SEPARATOR
            + sourceFileName;
    }

    private String getSourceFileName()
    {
        // Same name as the one the JavaScript minifier uses. The other minifiers don't need a current document.
        XWikiDocument document = this.xcontextProvider.get().getDoc();
        return document != null ? document.getDocumentReference().toString() : "";
    }
}
