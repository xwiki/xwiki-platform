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
package com.xpn.xwiki.web;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;

import jakarta.inject.Named;

import org.apache.commons.io.output.WriterOutputStream;
import org.apache.velocity.VelocityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.job.event.status.JobProgressManager;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.async.AsyncContext;
import org.xwiki.resource.NotFoundResourceHandlerException;
import org.xwiki.resource.ResourceReferenceHandler;
import org.xwiki.resource.ResourceReferenceManager;
import org.xwiki.resource.ResourceReferenceResolver;
import org.xwiki.resource.ResourceType;
import org.xwiki.resource.ResourceTypeResolver;
import org.xwiki.resource.entity.EntityResourceAction;
import org.xwiki.resource.entity.EntityResourceReference;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.url.ExtendedURL;
import org.xwiki.velocity.VelocityManager;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.plugin.XWikiPluginManager;
import com.xpn.xwiki.test.MockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.InjectMockitoOldcore;
import com.xpn.xwiki.test.junit5.mockito.OldcoreTest;
import com.xpn.xwiki.test.reference.ReferenceComponentList;

import ch.qos.logback.classic.spi.ThrowableProxyUtil;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link CommentAddAction} and for {@link CommentSaveAction}, which extends it.
 *
 * @version $Id$
 */
@ComponentList
@ReferenceComponentList
@OldcoreTest
class CommentAddActionTest
{
    private static final DocumentReference USER_REFERENCE = new DocumentReference("xwiki", "XWiki", "Alice");

    private static final DocumentReference COMMENTS_CLASS_REFERENCE =
        new DocumentReference("xwiki", "XWiki", "XWikiComments");

    private static final String REASON = "Your change looks like spam";

    private static final String REFUSED_COMMENT = "buy spamword now";

    /**
     * Records what the client receives.
     */
    private static class RecordingResponse extends XWikiServletResponseStub
    {
        private final StringWriter body = new StringWriter();

        private final PrintWriter writer = new PrintWriter(this.body, true);

        private int status = SC_OK;

        RecordingResponse() throws IOException
        {
            setOutpuStream(WriterOutputStream.builder().setWriter(this.body).setCharset(StandardCharsets.UTF_8)
                .setWriteImmediately(true).get());
        }

        @Override
        public void setStatus(int status)
        {
            this.status = status;
        }

        @Override
        public int getStatus()
        {
            return this.status;
        }

        @Override
        public void sendError(int status) throws IOException
        {
            this.status = status;
        }

        @Override
        public void sendError(int status, String message) throws IOException
        {
            this.status = status;
            this.writer.print(message);
        }

        @Override
        public PrintWriter getWriter() throws IOException
        {
            return this.writer;
        }

        String getBody()
        {
            this.writer.flush();
            return this.body.toString();
        }
    }

    @InjectMockitoOldcore
    private MockitoOldcore oldcore;

    @InjectMockComponents
    private CommentAddAction commentAddAction;

    @InjectMockComponents
    private CommentSaveAction commentSaveAction;

    /**
     * Captures what XWiki logs by default (from the warning level), whichever action class logs it.
     */
    @RegisterExtension
    private LogCaptureExtension logCapture =
        new LogCaptureExtension(LogLevel.WARN, XWikiAction.class.getPackageName());

    @MockComponent
    private CSRFToken csrfToken;

    @MockComponent
    private ContextualLocalizationManager localization;

    @MockComponent
    private ResourceTypeResolver<ExtendedURL> resourceTypeResolver;

    @MockComponent
    private ResourceReferenceResolver<ExtendedURL> resourceReferenceResolver;

    @MockComponent
    private ResourceReferenceManager resourceReferenceManager;

    @MockComponent
    @Named("bin")
    private ResourceReferenceHandler<ResourceType> entityResourceReferenceHandler;

    @MockComponent
    private AsyncContext asyncContext;

    @MockComponent
    private JobProgressManager progress;

    @MockComponent
    private VelocityManager velocityManager;

    @Mock
    private XWikiRequest request;

    @Mock
    private XWikiEngineContext engineContext;

    private RecordingResponse response;

    private final Map<String, String[]> parameters = new HashMap<>();

    private XWikiDocument document;

    @BeforeEach
    void beforeEach() throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();
        XWiki xwiki = this.oldcore.getSpyXWiki();

        XWikiDocument commentsClass = new XWikiDocument(COMMENTS_CLASS_REFERENCE);
        commentsClass.getXClass().addTextField("author", "Author", 30);
        commentsClass.getXClass().addTextAreaField("comment", "Comment", 40, 5);
        xwiki.saveDocument(commentsClass, context);
        doReturn(commentsClass.getXClass()).when(xwiki).getCommentsClass(any());

        // A page that already has a comment.
        DocumentReference documentReference = new DocumentReference("xwiki", "Space", "Page");
        XWikiDocument newDocument = new XWikiDocument(documentReference);
        BaseObject comment = newDocument.newXObject(COMMENTS_CLASS_REFERENCE, context);
        comment.setStringValue("author", "XWiki.Alice");
        comment.setLargeStringValue("comment", "first comment");
        xwiki.saveDocument(newDocument, context);
        this.document = xwiki.getDocument(documentReference, context);

        this.response = new RecordingResponse();
        context.setRequest(this.request);
        context.setResponse(this.response);
        context.setEngineContext(this.engineContext);
        context.setDoc(this.document);
        context.setUserReference(USER_REFERENCE);

        // What comments.js sends to get the updated list of comments in the response.
        setParameter("xpage", "xpart");
        setParameter("vm", "commentsinline.vm");
        // Prototype.js adds this header, which is all that identifies the request as an AJAX one: comments.js doesn't
        // send the "ajax" parameter.
        when(this.request.getHeader("X-Requested-With")).thenReturn("XMLHttpRequest");
        when(this.request.getParameterMap()).thenReturn(this.parameters);
        when(this.request.getParameterNames()).then(
            invocation -> Collections.enumeration(this.parameters.keySet()));
        when(this.request.getParameterValues(any())).then(
            invocation -> this.parameters.get(invocation.<String>getArgument(0)));
        when(this.request.getParameter(any())).then(invocation -> getParameter(invocation.getArgument(0)));
        when(this.request.get(any())).then(invocation -> getParameter(invocation.getArgument(0)));
        HttpServletRequest httpServletRequest = mock(HttpServletRequest.class);
        when(this.request.getHttpServletRequest()).thenReturn(httpServletRequest);

        when(this.csrfToken.isTokenValid(any())).thenReturn(true);
        when(this.localization.getTranslationPlain(anyString(), any(Object[].class))).then(
            invocation -> Arrays.toString(invocation.getArguments()));
        VelocityContext velocityContext = new VelocityContext();
        when(this.velocityManager.getVelocityContext()).thenReturn(velocityContext);
        when(this.engineContext.getAttribute("xwiki")).thenReturn(xwiki);

        XWikiURLFactoryService urlFactoryService = mock(XWikiURLFactoryService.class);
        XWikiURLFactory urlFactory = mock(XWikiURLFactory.class);
        when(urlFactoryService.createURLFactory(anyInt(), any())).thenReturn(urlFactory);
        doReturn(urlFactoryService).when(xwiki).getURLFactoryService();
        doReturn(true).when(xwiki).prepareDocuments(any(), any(), any());
        XWikiPluginManager pluginManager = new XWikiPluginManager();
        pluginManager.initInterface();
        doReturn(pluginManager).when(xwiki).getPluginManager();

        // The templates: the list of comments displays the comments of the current document, as commentsinline.vm does,
        // and the other ones display the error.
        doAnswer(invocation -> "xpart.vm".equals(invocation.getArgument(0)) ? displayComments()
            : String.valueOf(velocityContext.get("exp"))).when(xwiki).evaluateTemplate(anyString(), any());

        // What XWiki#saveDocument does when a listener cancels the DocumentUpdatingEvent.
        doThrow(new XWikiException(XWikiException.MODULE_XWIKI_STORE,
            XWikiException.ERROR_XWIKI_STORE_HIBERNATE_SAVING_DOC,
            String.format("An Event Listener has cancelled the document save for [%s]. Reason: [%s]",
                documentReference, REASON)))
            .when(xwiki).saveDocument(any(), anyString(), anyBoolean(), anyBoolean(), any());
    }

    @Test
    void addCommentWhenTheSaveIsCancelled() throws Exception
    {
        setParameter("XWiki.XWikiComments_comment", REFUSED_COMMENT);
        ObjectAddForm form = new ObjectAddForm();
        form.reset(this.request);
        this.oldcore.getXWikiContext().setForm(form);

        execute(this.commentAddAction, "commentadd");

        assertRefused();
    }

    @Test
    void editCommentWhenTheSaveIsCancelled() throws Exception
    {
        setParameter("XWiki.XWikiComments_0_comment", REFUSED_COMMENT);

        execute(this.commentSaveAction, "commentsave");

        assertRefused();
    }

    @Test
    void addCommentWhenTheSaveFailsWithAnUnexpectedException() throws Exception
    {
        doThrow(new IllegalStateException(REASON)).when(this.oldcore.getSpyXWiki())
            .saveDocument(any(), anyString(), anyBoolean(), anyBoolean(), any());
        setParameter("XWiki.XWikiComments_comment", REFUSED_COMMENT);
        ObjectAddForm form = new ObjectAddForm();
        form.reset(this.request);
        this.oldcore.getXWikiContext().setForm(form);

        execute(this.commentAddAction, "commentadd");

        assertRefused();
    }

    @Test
    void editCommentWhenTheSaveIsCancelledWithoutXPage() throws Exception
    {
        this.parameters.remove("xpage");
        setParameter("XWiki.XWikiComments_0_comment", REFUSED_COMMENT);

        execute(this.commentSaveAction, "commentsave");

        // The exception template displays the exception itself, not the message written for the comment form.
        String body = this.response.getBody();
        assertTrue(body.contains(REASON), body);
        assertFalse(body.contains("exceptionWhileSaving"), body);
    }

    private void execute(XWikiAction action, String actionName) throws Exception
    {
        XWikiContext context = this.oldcore.getXWikiContext();
        context.setAction(actionName);
        context.setURL(new URL("http://localhost:8080/xwiki/bin/" + actionName + "/Space/Page"));
        EntityResourceReference resourceReference = mock(EntityResourceReference.class);
        when(resourceReference.getAction()).thenReturn(new EntityResourceAction(actionName));
        when(this.resourceReferenceManager.getResourceReference()).thenReturn(resourceReference);
        doThrow(new NotFoundResourceHandlerException(resourceReference)).when(this.entityResourceReferenceHandler)
            .handle(eq(resourceReference), any());

        action.execute(context);
        assertFailureLogged();
    }

    /**
     * The administrator must find the cause of the failed save in the log, once.
     */
    private void assertFailureLogged()
    {
        assertEquals(1, this.logCapture.size(), "The failed save must be logged once");
        String stackTrace = ThrowableProxyUtil.asString(this.logCapture.getLogEvent(0).getThrowableProxy());
        assertTrue(stackTrace.contains(REASON), stackTrace);
    }

    private void assertRefused()
    {
        String body = this.response.getBody();
        assertAll(
            () -> assertTrue(this.response.getStatus() >= 400,
                String.format("The save was cancelled, so the response must have an error status but was [%s]",
                    this.response.getStatus())),
            () -> assertTrue(body.contains(REASON),
                String.format("The response must give the reason [%s] but was [%s]", REASON, body)),
            () -> assertFalse(body.contains(REFUSED_COMMENT),
                String.format("The response must not display the comment that was not saved but was [%s]", body)));
    }

    private String displayComments()
    {
        return this.document.getXObjects(COMMENTS_CLASS_REFERENCE).stream().filter(Objects::nonNull)
            .map(comment -> comment.getLargeStringValue("comment")).collect(Collectors.joining(", ", "Comments: ", ""));
    }

    private void setParameter(String name, String value)
    {
        this.parameters.put(name, new String[] {value});
    }

    private String getParameter(String name)
    {
        String[] values = this.parameters.get(name);
        return values == null ? null : values[0];
    }
}
