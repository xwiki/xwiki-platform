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

import javax.inject.Inject;
import javax.inject.Named;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.context.Execution;
import org.xwiki.mail.MailContentStore;
import org.xwiki.mail.MailListener;
import org.xwiki.mail.MailSenderConfiguration;
import org.xwiki.mail.MailStoreException;

/**
 * Common code that sets up a XWiki Context in a Thread.
 *
 * @version $Id$
 * @since 6.4
 */
public abstract class AbstractMailRunnable implements MailRunnable
{
    @Inject
    protected Logger logger;

    @Inject
    protected MailSenderConfiguration configuration;

    /**
     * Allows to stop this thread, used in {@link #stopProcessing()}.
     */
    protected volatile boolean shouldStop;

    @Inject
    protected Execution execution;

    @Inject
    @Named("filesystem")
    protected MailContentStore mailContentStore;

    protected void removeContext()
    {
        this.execution.removeContext();
    }

    protected void deleteMailContentOnError(MailListener listener, String batchId, String uniqueMessageId)
    {
        if (listener == null || !listener.shouldKeepMailContentOnError()) {
            deleteMailContent(batchId, uniqueMessageId);
        }
    }

    protected void deleteMailContent(String batchId, String uniqueMessageId)
    {
        try {
            this.mailContentStore.delete(batchId, uniqueMessageId);
        } catch (MailStoreException e) {
            // Failed to delete saved mail, raise a warning but continue since it's not critical
            this.logger.warn("Failed to remove message [{}] (batch id [{}]) from the mail content store. Reason [{}].",
                uniqueMessageId, batchId, ExceptionUtils.getRootCauseMessage(e));
        }
    }

    @Override
    public void stopProcessing()
    {
        this.shouldStop = true;
    }
}
