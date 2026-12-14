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

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.cache.CacheManager;
import org.xwiki.cache.config.CacheConfiguration;
import org.xwiki.cache.eviction.EntryEvictionConfiguration;
import org.xwiki.cache.eviction.LRUEvictionConfiguration;
import org.xwiki.cache.internal.MapCache;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.skinx.SkinExtensionConfiguration;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.web.sx.Extension;
import com.xpn.xwiki.web.sx.JsExtension.JsCompressor;
import com.xpn.xwiki.web.sx.SxCompressor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SkinExtensionMinifier}.
 *
 * @version $Id$
 */
@ComponentTest
class SkinExtensionMinifierTest
{
    private static final String SOURCE = "var answer = 42;";

    private static final String MINIFIED = "var answer=42;";

    @InjectMockComponents
    private SkinExtensionMinifier minifier;

    @MockComponent
    private CacheManager cacheManager;

    @MockComponent
    private SkinExtensionConfiguration configuration;

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private CacheConfiguration cacheConfiguration;

    /**
     * The thread running the minifier, set by the tests that minify in parallel.
     */
    private final AtomicReference<Thread> minifyingThread = new AtomicReference<>();

    /**
     * Completed when another thread than the one running the minifier doesn't find the result in the cache.
     */
    private final CompletableFuture<Void> cacheMissOnOtherThread = new CompletableFuture<>();

    private XWikiDocument document;

    private Extension extension;

    private SxCompressor compressor;

    @BeforeComponent
    void beforeComponent() throws Exception
    {
        when(this.cacheManager.<MinifiedSkinExtension>createNewCache(any())).thenAnswer(invocation -> {
            this.cacheConfiguration = invocation.getArgument(0);
            return new MapCache<MinifiedSkinExtension>()
            {
                @Override
                public synchronized void set(String key, MinifiedSkinExtension value)
                {
                    super.set(key, value);
                }

                @Override
                public synchronized MinifiedSkinExtension get(String key)
                {
                    MinifiedSkinExtension value = super.get(key);
                    Thread thread = SkinExtensionMinifierTest.this.minifyingThread.get();
                    if (value == null && thread != null && thread != Thread.currentThread()) {
                        SkinExtensionMinifierTest.this.cacheMissOnOtherThread.complete(null);
                    }
                    return value;
                }
            };
        });
    }

    @BeforeEach
    void setUp()
    {
        XWikiContext xcontext = mock();
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        this.document = mock();
        when(xcontext.getDoc()).thenReturn(this.document);
        when(this.document.getDocumentReference()).thenReturn(new DocumentReference("wiki", "Space", "Page"));

        this.compressor = mock();
        when(this.compressor.compress(SOURCE)).thenReturn(MINIFIED);
        this.extension = mock();
        when(this.extension.getClassName()).thenReturn("XWiki.JavaScriptExtension");
        when(this.extension.getCompressor()).thenReturn(this.compressor);
    }

    @Test
    void cacheConfiguration()
    {
        assertEquals(SkinExtensionMinifier.CACHE_ID, this.cacheConfiguration.getConfigurationId());
        LRUEvictionConfiguration eviction =
            (LRUEvictionConfiguration) this.cacheConfiguration.get(EntryEvictionConfiguration.CONFIGURATIONID);
        assertEquals(500, eviction.getMaxEntries());
        assertEquals(20 * 60 * 60, eviction.getMaxIdle());
    }

    @Test
    void minifySameSourceOnlyOnce()
    {
        assertEquals(new MinifiedSkinExtension(MINIFIED, null), this.minifier.minify(SOURCE, this.extension));
        assertEquals(new MinifiedSkinExtension(MINIFIED, null), this.minifier.minify(SOURCE, this.extension));

        verify(this.compressor).compress(SOURCE);
    }

    @Test
    void minifyKeepsSourceMap()
    {
        JsCompressor jsCompressor = mock();
        when(jsCompressor.compress(SOURCE)).thenReturn(MINIFIED);
        when(jsCompressor.getSourceMap()).thenReturn("{\"version\":3}");
        when(this.extension.getCompressor()).thenReturn(jsCompressor);

        MinifiedSkinExtension expected = new MinifiedSkinExtension(MINIFIED, "{\"version\":3}");
        assertEquals(expected, this.minifier.minify(SOURCE, this.extension));
        // The source map comes from the cache the second time as the compressor doesn't run again.
        assertEquals(expected, this.minifier.minify(SOURCE, this.extension));

        verify(jsCompressor).compress(SOURCE);
    }

    @Test
    void minifyAgainWhenTheResultCanDiffer()
    {
        when(this.compressor.compress("var other = 1;")).thenReturn("var other=1;");

        this.minifier.minify(SOURCE, this.extension);
        assertEquals("var other=1;", this.minifier.minify("var other = 1;", this.extension).code());

        // The strict mode changes the output of the JavaScript minifier.
        when(this.configuration.shouldRunJavaScriptInStrictMode()).thenReturn(true);
        this.minifier.minify(SOURCE, this.extension);

        // The document reference is used as source file name in the source map.
        when(this.document.getDocumentReference()).thenReturn(new DocumentReference("wiki", "Space", "Other"));
        this.minifier.minify(SOURCE, this.extension);

        // A stylesheet with the same code uses another minifier.
        when(this.extension.getClassName()).thenReturn("XWiki.StyleSheetExtension");
        this.minifier.minify(SOURCE, this.extension);

        verify(this.compressor, times(4)).compress(SOURCE);

        // All results are cached separately.
        this.minifier.minify(SOURCE, this.extension);
        when(this.extension.getClassName()).thenReturn("XWiki.JavaScriptExtension");
        this.minifier.minify(SOURCE, this.extension);
        when(this.document.getDocumentReference()).thenReturn(new DocumentReference("wiki", "Space", "Page"));
        this.minifier.minify(SOURCE, this.extension);
        when(this.configuration.shouldRunJavaScriptInStrictMode()).thenReturn(false);
        this.minifier.minify(SOURCE, this.extension);
        verify(this.compressor, times(4)).compress(SOURCE);
    }

    @Test
    void concurrentMinificationsOfTheSameSourceRunTheMinifierOnce() throws Exception
    {
        CompletableFuture<Void> minificationStarted = new CompletableFuture<>();
        CompletableFuture<Void> finishMinification = new CompletableFuture<>();
        when(this.compressor.compress(SOURCE)).thenAnswer(invocation -> {
            this.minifyingThread.set(Thread.currentThread());
            minificationStarted.complete(null);
            finishMinification.get(10, TimeUnit.SECONDS);
            return MINIFIED;
        });

        CompletableFuture<MinifiedSkinExtension> first =
            CompletableFuture.supplyAsync(() -> this.minifier.minify(SOURCE, this.extension));
        minificationStarted.get(10, TimeUnit.SECONDS);

        CompletableFuture<MinifiedSkinExtension> second =
            CompletableFuture.supplyAsync(() -> this.minifier.minify(SOURCE, this.extension));
        // Let the first minification finish only once the second call has missed the cache, so that both calls
        // overlap.
        this.cacheMissOnOtherThread.get(10, TimeUnit.SECONDS);
        finishMinification.complete(null);

        assertEquals(MINIFIED, first.get(10, TimeUnit.SECONDS).code());
        assertEquals(MINIFIED, second.get(10, TimeUnit.SECONDS).code());
        verify(this.compressor).compress(anyString());
    }

    @Test
    void minifyWithoutCurrentDocument()
    {
        when(this.xcontextProvider.get().getDoc()).thenReturn(null);
        when(this.extension.getClassName()).thenReturn("XWiki.StyleSheetExtension");

        assertEquals(new MinifiedSkinExtension(MINIFIED, null), this.minifier.minify(SOURCE, this.extension));
        assertEquals(new MinifiedSkinExtension(MINIFIED, null), this.minifier.minify(SOURCE, this.extension));

        verify(this.compressor).compress(SOURCE);
    }

    @Test
    void minifyFailureReturnsTheSource()
    {
        when(this.compressor.compress(SOURCE)).thenThrow(new IllegalStateException("Broken minifier"));

        assertEquals(new MinifiedSkinExtension(SOURCE, null), this.minifier.minify(SOURCE, this.extension));

        assertEquals("Failed to minify the skin extension [wiki:Space.Page]. "
            + "Root cause is [IllegalStateException: Broken minifier].", this.logCapture.getMessage(0));

        // A failure isn't cached, the next request tries again.
        this.minifier.minify(SOURCE, this.extension);
        verify(this.compressor, times(2)).compress(SOURCE);
        assertEquals(this.logCapture.getMessage(0), this.logCapture.getMessage(1));
    }
}
