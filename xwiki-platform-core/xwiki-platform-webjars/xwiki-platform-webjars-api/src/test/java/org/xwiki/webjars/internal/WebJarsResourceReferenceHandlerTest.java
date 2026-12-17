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
package org.xwiki.webjars.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.inject.Named;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.io.input.CharSequenceInputStream;
import org.apache.velocity.exception.VelocityException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.xwiki.classloader.ClassLoaderManager;
import org.xwiki.classloader.NamespaceURLClassLoader;
import org.xwiki.configuration.ConfigurationSource;
import org.xwiki.container.Container;
import org.xwiki.container.servlet.ServletRequest;
import org.xwiki.container.servlet.ServletResponse;
import org.xwiki.container.servlet.internal.CrossOriginFontManager;
import org.xwiki.resource.ResourceReferenceHandlerChain;
import org.xwiki.resource.ResourceReferenceHandlerException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.webjars.internal.filter.WebJarsResourceFilter;

import static ch.qos.logback.classic.Level.ERROR;
import static java.util.Arrays.asList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WebJarsResourceReferenceHandler}.
 *
 * @version $Id$
 * @since 6.1M2
 */
@ComponentTest
@ComponentList(CrossOriginFontManager.class)
class WebJarsResourceReferenceHandlerTest
{
    @InjectMockComponents
    private WebJarsResourceReferenceHandler handler;

    @MockComponent
    private ClassLoaderManager classLoaderManager;

    @MockComponent
    @Named("less")
    private WebJarsResourceFilter lessFilter;

    @MockComponent
    @Named("velocity")
    private WebJarsResourceFilter velocityFilter;

    @MockComponent
    private Container container;

    @MockComponent
    @Named("xwikiproperties")
    private ConfigurationSource xwikiProperties;

    @Mock
    private ServletRequest request;

    @Mock
    private ServletResponse response;

    @Mock
    private ResourceReferenceHandlerChain chain;

    @Mock
    private NamespaceURLClassLoader classLoader;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO);

    @BeforeComponent
    void configure()
    {
        // The default font extensions, as when xwiki.properties doesn't set them.
        when(this.xwikiProperties.getProperty(eq(CrossOriginFontManager.CONFIGURATION_KEY), anyList()))
            .thenAnswer(invocation -> invocation.getArgument(1));
    }

    @BeforeEach
    void setUp() throws Exception
    {
        ByteArrayOutputStream responseOutputStream = new ByteArrayOutputStream();
        when(this.response.getOutputStream()).thenReturn(responseOutputStream);

        HttpServletResponse httpResponse = mock(HttpServletResponse.class);
        when(this.response.getResponse()).thenReturn(httpResponse);
        when(this.container.getResponse()).thenReturn(this.response);

        HttpServletRequest httpRequest = mock(HttpServletRequest.class);
        when(this.request.getRequest()).thenReturn(httpRequest);
        when(this.container.getRequest()).thenReturn(this.request);

        when(this.classLoaderManager.getURLClassLoader("wiki:wiki", false)).thenReturn(this.classLoader);
    }

    @Test
    void executeWhenResourceDoesntExist() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("angular", "2.1.11", "angular.js"));

        this.handler.handle(reference, this.chain);

        verify(this.classLoader).getResourceAsStream("META-INF/resources/webjars/angular/2.1.11/angular.js");
        verify(this.response.getResponse()).sendError(404,
            "Resource not found [angular/2.1.11/angular.js].");
        verify(this.chain).handleNext(reference);
    }

    @Test
    void executeWhenResourceExists() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("angular", "2.1.11", "angular.js"));

        ByteArrayInputStream resourceStream = new ByteArrayInputStream("content".getBytes());
        when(this.classLoader.getResourceAsStream("META-INF/resources/webjars/angular/2.1.11/angular.js"))
            .thenReturn(resourceStream);

        long now = new Date().getTime();
        this.handler.handle(reference, this.chain);

        assertEquals(1, this.handler.getSupportedResourceReferences().size());
        assertEquals(WebJarsResourceReference.TYPE, this.handler.getSupportedResourceReferences().get(0));

        // Verify that the resource content has been copied to the Response output stream.
        assertEquals("content", this.response.getOutputStream().toString());
        // Verify that the correct Content Type has been set.
        verify(this.response).setContentType("text/javascript");

        // Verify that the static resource is cached permanently.
        verify(this.response.getResponse()).setHeader("Cache-Control", "public");
        ArgumentCaptor<Long> expireDate = ArgumentCaptor.forClass(Long.class);
        verify(this.response.getResponse()).setDateHeader(eq("Expires"), expireDate.capture());
        // The expiration date should be in one year from now.
        assertTrue(expireDate.getValue() >= (now + 365 * 24 * 3600 * 1000L));

        // Also verify that the "Last-Modified" header has been set in the response so that the browser will send
        // an If-Modified-Since header for the next request and we can tell it to use its cache.
        verify(this.response.getResponse()).setDateHeader(eq("Last-Modified"), anyLong());

        // Only fonts can be read by pages of other origins.
        verify(this.response.getResponse(), never()).setHeader(eq("Access-Control-Allow-Origin"), any());

        verify(this.chain).handleNext(reference);
    }

    @Test
    void executeWhenResourceIsFont() throws Exception
    {
        WebJarsResourceReference reference = new WebJarsResourceReference("wiki:wiki",
            asList("font-awesome", "7.2.0", "webfonts", "fa-solid-900.woff2"));

        when(this.classLoader
            .getResourceAsStream("META-INF/resources/webjars/font-awesome/7.2.0/webfonts/fa-solid-900.woff2"))
            .thenReturn(new ByteArrayInputStream("font".getBytes()));

        this.handler.handle(reference, this.chain);

        assertEquals("font", this.response.getOutputStream().toString());
        // Style sheets of other origins (for example of another wiki on another domain) can use the font.
        verify(this.response.getResponse()).setHeader("Access-Control-Allow-Origin", "*");
    }

    @Test
    void executeWhenEvaluatedResourceIsFont() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("somefont", "1.0", "font.ttf"));
        reference.addParameter("evaluate", "true");

        when(this.classLoader.getResourceAsStream("META-INF/resources/webjars/somefont/1.0/font.ttf"))
            .thenReturn(new ByteArrayInputStream("font".getBytes()));
        when(this.velocityFilter.filter(any(), any()))
            .thenAnswer(invocation -> new ByteArrayInputStream("evaluated font".getBytes()));

        this.handler.handle(reference, this.chain);

        assertEquals("evaluated font", this.response.getOutputStream().toString());
        // The evaluated content depends on the current request, so pages of other origins can't read it.
        verify(this.response.getResponse(), never()).setHeader(eq("Access-Control-Allow-Origin"), any());
    }

    @Test
    void return304WhenIfModifiedSinceHeader() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("angular", "2.1.11", "angular.js"));

        when(this.request.getRequest().getHeader("If-Modified-Since")).thenReturn("some value");

        this.handler.handle(reference, this.chain);

        // This the test: we verify that 304 is returned when the "If-Modified-Since" header is found in the request
        verify(this.response.getResponse()).setStatus(304);

        verify(this.chain).handleNext(reference);
    }

    @Test
    void evaluateResource() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("angular", "2.1.11", "angular.js"));
        reference.addParameter("evaluate", true);

        try (ByteArrayInputStream resourceStream = new ByteArrayInputStream("content".getBytes())) {
            when(this.classLoader.getResourceAsStream("META-INF/resources/webjars/angular/2.1.11/angular.js"))
                .thenReturn(resourceStream);
        }

        when(this.velocityFilter.filter(any(), any()))
            .thenAnswer(invocation -> new ByteArrayInputStream("evaluated content".getBytes()));

        this.handler.handle(reference, this.chain);

        // Verify that the resource content has been evaluated and copied to the Response output stream.
        assertEquals("evaluated content", this.response.getOutputStream().toString());

        // Verify that the correct Content Type has been set.
        verify(this.response).setContentType("text/javascript");

        // Verify that the dynamic resource is not cached.
        verify(this.response.getResponse(), never()).setHeader(any(), any());
        verify(this.response.getResponse(), never()).setDateHeader(any(), anyLong());
    }

    @Test
    void failingResourceEvaluation() throws Exception
    {
        WebJarsResourceReference reference =
            new WebJarsResourceReference("wiki:wiki", asList("angular", "2.1.11", "angular.js"));
        reference.addParameter("evaluate", "true");

        try (ByteArrayInputStream resourceStream = new ByteArrayInputStream("content".getBytes())) {
            when(this.classLoader.getResourceAsStream("META-INF/resources/webjars/angular/2.1.11/angular.js"))
                .thenReturn(resourceStream);
        }

        when(this.velocityFilter.filter(any(), any())).thenThrow(new ResourceReferenceHandlerException(
            "Failed to evaluate the Velocity code from WebJar resource [angular/2.1.11/angular.js]",
            new VelocityException("Bad code!")));

        this.handler.handle(reference, this.chain);

        // Verify the exception is logged.
        assertEquals(1, this.logCapture.size());
        assertEquals(ERROR, this.logCapture.getLogEvent(0).getLevel());
        assertEquals("Failed to serve the resource [angular/2.1.11/angular.js]", this.logCapture.getMessage(0));

        // Verify that the client is properly notified about the failure.
        verify(this.response.getResponse()).sendError(500,
            "Failed to evaluate the Velocity code from WebJar resource [angular/2.1.11/angular.js]");

        // The next handlers are still called.
        verify(this.chain).handleNext(reference);
    }

    @Test
    void filterResourceLessNoEvaluate() throws Exception
    {
        WebJarsResourceReference resourceReference =
            new WebJarsResourceReference("testNamespace", asList("testdirectory", "testfile.less"));
        InputStream resourceStream = mock(InputStream.class);
        try (InputStream stream = this.handler.filterResource(resourceReference, resourceStream)) {
            assertSame(resourceStream, stream);
        }
        verify(resourceStream).close();
        verifyNoInteractions(this.lessFilter);
    }

    @Test
    void filterResourceLessAndEvaluate() throws Exception
    {
        WebJarsResourceReference resourceReference =
            new WebJarsResourceReference("testNamespace", asList("testdirectory", "testfile.less"));
        resourceReference.addParameter("evaluate", "true");
        InputStream resourceStream = mock(InputStream.class);

        try (InputStream stream = this.handler.filterResource(resourceReference, resourceStream)) {
            assertNotSame(resourceStream, stream);
        }
        verifyNoInteractions(resourceStream);
        verify(this.lessFilter).filter(resourceStream, "testdirectory/testfile.less");
    }

    @Test
    void getContentType() throws Exception
    {
        WebJarsResourceReference resourceReference =
            new WebJarsResourceReference("testNamespace", asList("testdirectory", "testfile.less"));

        String mimeType = this.handler.getContentType(
            new CharSequenceInputStream("a:\n color: #f00;", StandardCharsets.UTF_8), resourceReference);
        assertEquals("text/x-less", mimeType);
    }

    @Test
    void getContentTypeLessAndEvaluate() throws Exception
    {
        WebJarsResourceReference resourceReference =
            new WebJarsResourceReference("testNamespace", asList("testdirectory", "testfile.less"));
        resourceReference.addParameter("evaluate", "true");

        String mimeType = this.handler.getContentType(
            new CharSequenceInputStream("a:\n color: #f00;", StandardCharsets.UTF_8), resourceReference);
        assertEquals("text/css", mimeType);
    }

    @Test
    void handleVerifyResourceIsClosed() throws Exception
    {
        NamespaceURLClassLoader classLoaderMock = mock(NamespaceURLClassLoader.class);
        InputStream inputStream = mock(InputStream.class);

        when(this.classLoaderManager.getURLClassLoader("nsTest", false)).thenReturn(classLoaderMock);
        when(classLoaderMock.getResourceAsStream("META-INF/resources/webjars/seg1/seg2")).thenReturn(inputStream);

        this.handler.handle(new WebJarsResourceReference("nsTest", asList("seg1", "seg2")),
            mock(ResourceReferenceHandlerChain.class));

        verify(inputStream, times(2)).close();
    }

    @Test
    void handleDoesNotCreateClassLoaderForUnknownNamespace() throws Exception
    {
        // The namespace is taken verbatim from the URL, so the handler must only ever look up an existing class
        // loader and never ask for one to be created, otherwise any caller could grow the class loader map at will.
        NamespaceURLClassLoader rootClassLoader = mock(NamespaceURLClassLoader.class);
        when(this.classLoaderManager.getURLClassLoader("unknown", false)).thenReturn(rootClassLoader);

        WebJarsResourceReference reference = new WebJarsResourceReference("unknown", asList("angular", "angular.js"));

        this.handler.handle(reference, this.chain);

        verify(this.classLoaderManager).getURLClassLoader("unknown", false);
        verify(this.classLoaderManager, never()).getURLClassLoader(any(), eq(true));
        // The lookup still happens, on the class loader the manager returned as a fallback.
        verify(rootClassLoader).getResourceAsStream("META-INF/resources/webjars/angular/angular.js");
    }
}
