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
package org.xwiki.mail.internal.thread;

import java.util.Collections;
import java.util.Iterator;
import java.util.Properties;
import java.util.UUID;

import javax.inject.Provider;
import javax.mail.Message;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.InOrder;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.mail.ExtendedMimeMessage;
import org.xwiki.mail.MailContentStore;
import org.xwiki.mail.MailListener;
import org.xwiki.mail.MailSenderConfiguration;
import org.xwiki.mail.MailState;
import org.xwiki.mail.MailStatus;
import org.xwiki.mail.MailStoreException;
import org.xwiki.mail.internal.MemoryMailListener;
import org.xwiki.mail.internal.UpdateableMailStatusResult;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.xpn.xwiki.XWikiContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SendMailRunnable}.
 *
 * @version $Id$
 * @since 6.4
 */
@ComponentTest
@ComponentList({
    MemoryMailListener.class,
    SendMailQueueManager.class
})
class SendMailRunnableTest
{
    @InjectMockComponents
    private SendMailRunnable sendMailRunnable;

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @BeforeComponent
    void beforeInitializable() throws Exception
    {
        MailSenderConfiguration configuration =
            this.componentManager.registerMockComponent(MailSenderConfiguration.class);
        when(configuration.getSendQueueCapacity()).thenReturn(10);
    }

    @BeforeEach
    void setUp() throws Exception
    {
        Provider<XWikiContext> xwikiContextProvider =
            this.componentManager.registerMockComponent(XWikiContext.TYPE_PROVIDER);
        XWikiContext xWikiContextMock = mock(XWikiContext.class);
        when(xwikiContextProvider.get()).thenReturn(xWikiContextMock);
    }

    @Test
    void sendMailWhenSendingFails() throws Exception
    {
        // Create a Session with an invalid host so that it generates an error
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", "xwiki-unknown");
        Session session = Session.getDefaultInstance(properties);

        MimeMessage msg1 = new MimeMessage(session);
        msg1.setText("Content1");
        ExtendedMimeMessage message1 = new ExtendedMimeMessage(msg1);
        String id1 = message1.getUniqueMessageId();
        MimeMessage msg2 = new MimeMessage(session);
        msg2.setText("Content2");
        ExtendedMimeMessage message2 = new ExtendedMimeMessage(msg2);
        String id2 = message2.getUniqueMessageId();

        MemoryMailListener listener = this.componentManager.getInstance(MailListener.class, "memory");
        String batchId = UUID.randomUUID().toString();
        listener.onPrepareBegin(batchId, Collections.emptyMap());
        ((UpdateableMailStatusResult) listener.getMailStatusResult()).setTotalSize(2);

        SendMailQueueItem item1 = new SendMailQueueItem(id1, session, listener, batchId, "xwiki");
        SendMailQueueItem item2 = new SendMailQueueItem(id2, session, listener, batchId, "xwiki");

        MailQueueManager mailQueueManager = this.componentManager.getInstance(
            new DefaultParameterizedType(null, MailQueueManager.class, SendMailQueueItem.class));

        // Simulate loading the message from the content store
        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        when(contentStore.load(session, batchId, id1)).thenReturn(message1);
        when(contentStore.load(session, batchId, id2)).thenReturn(message2);

        // Send 2 mails. Both will fail but we want to verify that the second one is processed even though the first
        // one failed.
        mailQueueManager.addToQueue(item1);
        mailQueueManager.addToQueue(item2);

        Thread thread = new Thread(this.sendMailRunnable);
        thread.start();

        // Wait for the mails to have been processed.
        try {
            listener.getMailStatusResult().waitTillProcessed(10000L);
        } finally {
            this.sendMailRunnable.stopProcessing();
            thread.interrupt();
            thread.join();
        }

        // This is the real test: we verify that there's been an error while sending each email.
        Iterator<MailStatus> statuses = listener.getMailStatusResult().getByState(MailState.SEND_ERROR);
        int errorCount = 0;
        while (statuses.hasNext()) {
            MailStatus status = statuses.next();
            // Note: I would have liked to assert the exact message but it seems there can be different ones returned.
            // During my tests I got 2 different ones:
            // "UnknownHostException: xwiki-unknown"
            // "ConnectException: Connection refused"
            // Thus for now I only assert that there's an error set, but not its content.
            assertNotNull(status.getErrorSummary());
            errorCount++;
        }
        assertEquals(2, errorCount);
        verify(contentStore).delete(batchId, id1);
        verify(contentStore).delete(batchId, id2);
    }

    @Test
    void sendMailWhenMailRetrievalFails() throws Exception
    {
        // Create a Session with an invalid host so that it generates an error
        Properties properties = new Properties();
        Session session = Session.getDefaultInstance(properties);

        MimeMessage msg1 = new MimeMessage(session);
        msg1.setText("Content1");
        ExtendedMimeMessage message1 = new ExtendedMimeMessage(msg1);
        String id1 = message1.getUniqueMessageId();
        MimeMessage msg2 = new MimeMessage(session);
        msg2.setText("Content2");
        ExtendedMimeMessage message2 = new ExtendedMimeMessage(msg2);
        String id2 = message2.getUniqueMessageId();

        MemoryMailListener listener = this.componentManager.getInstance(MailListener.class, "memory");
        String batchId = UUID.randomUUID().toString();
        listener.onPrepareBegin(batchId, Collections.emptyMap());
        ((UpdateableMailStatusResult) listener.getMailStatusResult()).setTotalSize(2);

        listener.onPrepareMessageSuccess(message1, Collections.emptyMap());
        SendMailQueueItem item1 = new SendMailQueueItem(id1, session, listener, batchId, "xwiki");
        listener.onPrepareMessageSuccess(message2, Collections.emptyMap());
        SendMailQueueItem item2 = new SendMailQueueItem(id2, session, listener, batchId, "xwiki");

        MailQueueManager mailQueueManager = this.componentManager.getInstance(
            new DefaultParameterizedType(null, MailQueueManager.class, SendMailQueueItem.class));

        // Simulate loading the message from the content store
        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        when(contentStore.load(session, batchId, id1)).thenThrow(new MailStoreException("Store failure on message 1"));
        when(contentStore.load(session, batchId, id2)).thenThrow(new MailStoreException("Store failure on message 2"));

        // Send 2 mails. Both will fail but we want to verify that the second one is processed even though the first
        // one failed.
        mailQueueManager.addToQueue(item1);
        mailQueueManager.addToQueue(item2);

        Thread thread = new Thread(this.sendMailRunnable);
        thread.start();

        // Wait for the mails to have been processed.
        try {
            listener.getMailStatusResult().waitTillProcessed(10000L);
        } finally {
            this.sendMailRunnable.stopProcessing();
            thread.interrupt();
            thread.join();
        }

        // This is the real test: we verify that there's been an error while sending each email.
        Iterator<MailStatus> statuses = listener.getMailStatusResult().getByState(MailState.SEND_FATAL_ERROR);
        int errorCount = 0;
        while (statuses.hasNext()) {
            MailStatus status = statuses.next();
            // Note: I would have liked to assert the exact message but it seems there can be different ones returned.
            // During my tests I got 2 different ones:
            // "UnknownHostException: xwiki-unknown"
            // "ConnectException: Connection refused"
            // Thus for now I only assert that there's an error set, but not its content.
            assertEquals("MailStoreException: Store failure on message " + ++errorCount, status.getErrorSummary());
        }
        assertEquals(2, errorCount);
        verify(contentStore).delete(batchId, id1);
        verify(contentStore).delete(batchId, id2);
    }

    @Test
    void sendMailWhenSendingFailsAndListenerKeepsContent() throws Exception
    {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", "xwiki-unknown");
        Session session = Session.getInstance(properties);

        MimeMessage msg = new MimeMessage(session);
        msg.setText("Content");
        ExtendedMimeMessage message = new ExtendedMimeMessage(msg);
        String id = message.getUniqueMessageId();
        String batchId = UUID.randomUUID().toString();

        MailListener listener = mock(MailListener.class);
        when(listener.shouldKeepMailContentOnError()).thenReturn(true);

        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        when(contentStore.load(session, batchId, id)).thenReturn(message);

        this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, listener, batchId, "xwiki"));

        verify(contentStore, never()).delete(any(), any());
        verify(listener).onSendMessageError(eq(message), any(Exception.class), anyMap());
    }

    @Test
    void sendMailWhenSendingFailsAndNoListener() throws Exception
    {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", "xwiki-unknown");
        Session session = Session.getInstance(properties);

        MimeMessage msg = new MimeMessage(session);
        msg.setText("Content");
        ExtendedMimeMessage message = new ExtendedMimeMessage(msg);
        String id = message.getUniqueMessageId();
        String batchId = UUID.randomUUID().toString();

        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        when(contentStore.load(session, batchId, id)).thenReturn(message);

        this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, null, batchId, "xwiki"));

        verify(contentStore).delete(batchId, id);
    }

    @Test
    void sendMailWhenMailRetrievalFailsAndListenerKeepsContent() throws Exception
    {
        Session session = Session.getInstance(new Properties());
        String id = "messageId";
        String batchId = UUID.randomUUID().toString();

        MailListener listener = mock(MailListener.class);
        when(listener.shouldKeepMailContentOnError()).thenReturn(true);

        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        MailStoreException storeException = new MailStoreException("Load failure");
        when(contentStore.load(session, batchId, id)).thenThrow(storeException);

        this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, listener, batchId, "xwiki"));

        verify(contentStore, never()).delete(any(), any());
        verify(listener).onSendMessageFatalError(eq(id), eq(storeException), anyMap());
    }

    @Test
    void sendMailWhenSendingFailsDeletesMailContentBeforeNotifyingListener() throws Exception
    {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", "xwiki-unknown");
        Session session = Session.getInstance(properties);

        MimeMessage msg = new MimeMessage(session);
        msg.setText("Content");
        ExtendedMimeMessage message = new ExtendedMimeMessage(msg);
        String id = message.getUniqueMessageId();
        String batchId = UUID.randomUUID().toString();

        MailListener listener = mock(MailListener.class);

        MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
        when(contentStore.load(session, batchId, id)).thenReturn(message);

        this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, listener, batchId, "xwiki"));

        InOrder inOrder = inOrder(contentStore, listener);
        inOrder.verify(contentStore).delete(batchId, id);
        inOrder.verify(listener).onSendMessageError(eq(message), any(Exception.class), anyMap());
    }

    @Test
    void sendMailWhenSendingSucceedsDeletesMailContentBeforeNotifyingListener() throws Exception
    {
        GreenMail greenMail = startGreenMail();
        try {
            Session session = createLocalSession(greenMail);
            ExtendedMimeMessage message = createValidMessage(session);
            String id = message.getUniqueMessageId();
            String batchId = UUID.randomUUID().toString();

            // Even when a listener keeps content on error (e.g. DatabaseMailListener), content must be deleted on
            // success before notifying the listener.
            MailListener listener = mock(MailListener.class);
            when(listener.shouldKeepMailContentOnError()).thenReturn(true);

            MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
            when(contentStore.load(session, batchId, id)).thenReturn(message);

            this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, listener, batchId, "xwiki"));

            InOrder inOrder = inOrder(contentStore, listener);
            inOrder.verify(contentStore).delete(batchId, id);
            inOrder.verify(listener).onSendMessageSuccess(eq(message), anyMap());
        } finally {
            greenMail.stop();
        }
    }

    @Test
    void sendMailWhenSendingSucceedsWithNullListener() throws Exception
    {
        GreenMail greenMail = startGreenMail();
        try {
            Session session = createLocalSession(greenMail);
            ExtendedMimeMessage message = createValidMessage(session);
            String id = message.getUniqueMessageId();
            String batchId = UUID.randomUUID().toString();

            MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
            when(contentStore.load(session, batchId, id)).thenReturn(message);

            this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, null, batchId, "xwiki"));

            verify(contentStore).delete(batchId, id);
        } finally {
            greenMail.stop();
        }
    }

    @Test
    void sendMailWhenSendingSucceedsAndDeletionFailsLogsWarning() throws Exception
    {
        GreenMail greenMail = startGreenMail();
        try {
            Session session = createLocalSession(greenMail);
            ExtendedMimeMessage message = createValidMessage(session);
            String id = message.getUniqueMessageId();
            String batchId = UUID.randomUUID().toString();

            MailListener listener = mock(MailListener.class);

            MailContentStore contentStore = this.componentManager.getInstance(MailContentStore.class, "filesystem");
            when(contentStore.load(session, batchId, id)).thenReturn(message);
            doThrow(new MailStoreException("error")).when(contentStore).delete(batchId, id);

            this.sendMailRunnable.sendMail(new SendMailQueueItem(id, session, listener, batchId, "xwiki"));

            verify(listener).onSendMessageSuccess(eq(message), anyMap());
            assertEquals("Failed to remove message [" + id + "] (batch id [" + batchId
                + "]) from the mail content store. Reason [MailStoreException: error].",
                this.logCapture.getMessage(0));
        } finally {
            greenMail.stop();
        }
    }

    private GreenMail startGreenMail()
    {
        ServerSetup setup = ServerSetupTest.SMTP.dynamicPort();
        setup.setServerStartupTimeout(5000L);
        GreenMail greenMail = new GreenMail(setup);
        greenMail.start();
        return greenMail;
    }

    private Session createLocalSession(GreenMail greenMail)
    {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.host", "localhost");
        properties.setProperty("mail.smtp.port", Integer.toString(greenMail.getSmtp().getPort()));
        return Session.getInstance(properties);
    }

    private ExtendedMimeMessage createValidMessage(Session session) throws Exception
    {
        MimeMessage msg = new MimeMessage(session);
        msg.setFrom("from@doe.com");
        msg.setRecipients(Message.RecipientType.TO, "to@doe.com");
        msg.setSubject("Subject");
        msg.setText("Content");
        return new ExtendedMimeMessage(msg);
    }
}
