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
package org.xwiki.rendering.async.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.reflect.Array;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.bridge.DocumentAccessBridge;
import org.xwiki.cache.CacheControl;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.context.concurrent.ContextStoreManager;
import org.xwiki.job.Job;
import org.xwiki.job.JobException;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.event.status.JobStatus.State;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.rendering.RenderingException;
import org.xwiki.rendering.async.AsyncContext;
import org.xwiki.rendering.async.AsyncContextHandler;
import org.xwiki.rendering.async.internal.DefaultAsyncContext.ContextUse;
import org.xwiki.rendering.transformation.RenderingContext;
import org.xwiki.security.authorization.AuthorExecutor;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.context.XWikiContextContextStore;

/**
 * Default implementation of {@link AsyncRendererExecutor}.
 * 
 * @version $Id$
 * @since 10.10RC1
 */
@Component
@Singleton
public class DefaultAsyncRendererExecutor implements AsyncRendererExecutor
{
    /**
     * Cache, per class, if the {@code toString()} implementation is the one of {@link AbstractMap}.
     */
    private static final ClassValue<Boolean> ABSTRACTMAP_TOSTRING = new ClassValue<>()
    {
        @Override
        protected Boolean computeValue(Class<?> type)
        {
            return isToStringDeclaredBy(type, AbstractMap.class);
        }
    };

    /**
     * Cache, per class, if the {@code toString()} implementation is the one of {@link AbstractCollection}.
     */
    private static final ClassValue<Boolean> ABSTRACTCOLLECTION_TOSTRING = new ClassValue<>()
    {
        @Override
        protected Boolean computeValue(Class<?> type)
        {
            return isToStringDeclaredBy(type, AbstractCollection.class);
        }
    };

    /**
     * Cache, per class, if the {@code toString()} implementation is the one of {@link Object}.
     */
    private static final ClassValue<Boolean> OBJECT_TOSTRING = new ClassValue<>()
    {
        @Override
        protected Boolean computeValue(Class<?> type)
        {
            return isToStringDeclaredBy(type, Object.class);
        }
    };

    private static final int CLIENT_ID_RANDOM_LENGTH = 8;

    @Inject
    @Named(AsyncRendererJobStatus.JOBTYPE)
    private Provider<Job> jobProvider;

    @Inject
    private JobExecutor executor;

    @Inject
    private ContextStoreManager contextStore;

    @Inject
    private AsyncRendererCache cache;

    @Inject
    private AsyncContext asyncContext;

    @Inject
    protected AuthorExecutor authorExecutor;

    @Inject
    @Named("context")
    private ComponentManager componentManager;

    @Inject
    private CacheControl cacheControl;

    @Inject
    private DocumentAccessBridge documentAccessBridge;

    @Inject
    @Named("readonly")
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private RenderingContext renderingContext;

    @Inject
    private Logger logger;

    private AtomicLong clientIdCount = new AtomicLong();

    private String newClientId()
    {
        return String.format("%s%s", RandomStringUtils.secure().nextAlphanumeric(CLIENT_ID_RANDOM_LENGTH),
            this.clientIdCount.incrementAndGet());
    }

    @Override
    public AsyncRendererJobStatus getAsyncStatus(List<String> id, String clientId)
    {
        // Try running job

        Job job = this.executor.getJob(id);

        if (job != null) {
            AsyncRendererJobStatus status = (AsyncRendererJobStatus) job.getStatus();

            if (status.getClients().contains(clientId)) {
                return status;
            }
        }

        // Try cache

        AsyncRendererJobStatus status = this.cache.getAsync(clientId);

        if (status != null) {
            return status;
        }

        return null;
    }

    @Override
    public AsyncRendererJobStatus getAsyncStatus(List<String> id, String clientId, long time, TimeUnit unit)
        throws InterruptedException
    {
        AsyncRendererJobStatus status = getAsyncStatus(id, clientId);

        if (status != null && status.getState() != State.FINISHED) {
            Job job = this.executor.getJob(id);

            if (job != null) {
                // Wait for the job to be finished (or until the timeout is reached)
                job.join(time, unit);
            }
        }

        return status;
    }

    @Override
    public AsyncRendererExecutorResponse render(AsyncRenderer renderer, AsyncRendererConfiguration configuration)
        throws JobException, RenderingException
    {
        // if placeholder is forced, then we always consider it as async.
        boolean asyncAllowed = (configuration.isPlaceHolderForced()
            || (renderer.isAsyncAllowed() && this.asyncContext.isEnabled())) && isAsyncSupported(configuration);
        boolean cacheAllowed = renderer.isCacheAllowed();

        // Get context and job id
        Map<String, Serializable> context = getContext(asyncAllowed, cacheAllowed, configuration);

        // Generate job id
        List<String> jobId = getJobId(renderer, context);

        if (cacheAllowed) {
            AsyncRendererExecutorResponse cachedResponse = getCachedResponse(jobId, asyncAllowed, configuration);

            if (cachedResponse != null) {
                return cachedResponse;
            }
        }

        // Execute the renderer

        AsyncRendererExecutorResponse response;

        AsyncRendererJobRequest request = new AsyncRendererJobRequest();
        request.setRenderer(renderer);
        request.setJobGroupPath(renderer.getJobGroupPath());

        if (asyncAllowed) {
            if (context != null) {
                request.setContext(context);
            }

            String asyncClientId = newClientId();

            // If cache is disabled make sure the id is unique
            if (!renderer.isCacheAllowed()) {
                jobId.add(asyncClientId);
            }

            request.setId(jobId);

            Job job = this.executor.execute(AsyncRendererJobStatus.JOBTYPE, request);

            AsyncRendererJobStatus status = (AsyncRendererJobStatus) job.getStatus();

            // The job might already be finished and its status stored in the cache, which is handled by #addClient.
            this.cache.addClient(status, asyncClientId);

            response = new AsyncRendererExecutorResponse(status, asyncClientId);
        } else {
            AsyncRendererJobStatus status;

            // If async is disabled run the renderer in the current thread
            if (renderer.isCacheAllowed() || configuration.isPlaceHolderForced()) {
                // Prepare to catch stuff to invalidate the cache
                if (this.asyncContext instanceof DefaultAsyncContext defaultAsyncContext) {
                    defaultAsyncContext.pushContextUse();
                }

                // Mark the context document as used if it was explicitly set in the context, unless the context 
                // document is null.
                if (configuration.getContextEntries() != null && configuration.getContextEntries()
                    .contains(XWikiContextContextStore.PROP_DOCUMENT_REFERENCE))
                {
                    DocumentReference currentDocumentReference =
                        this.documentAccessBridge.getCurrentDocumentReference();
                    if (currentDocumentReference != null) {
                        this.asyncContext.useEntity(currentDocumentReference);
                    }
                }

                AsyncRendererResult result = syncRender(renderer, renderer.isCacheAllowed(), configuration);

                // Get suff to invalidate the cache
                if (this.asyncContext instanceof DefaultAsyncContext defaultAsyncContext) {
                    ContextUse contextUse = defaultAsyncContext.popContextUse();

                    // Create a pseudo job status
                    status = new AsyncRendererJobStatus(request, result, contextUse.getReferences(),
                        contextUse.getRoleTypes(), contextUse.getRoles(), contextUse.getRights(), contextUse.getUses());
                } else {
                    // Create a pseudo job status
                    status = new AsyncRendererJobStatus(request, result, null, null, null, null, null);
                }

                if (configuration.isPlaceHolderForced()) {
                    // The caller expects a placeholder, so make the result available to the client resolving it, as
                    // for an asynchronous execution
                    String asyncClientId = newClientId();

                    // If cache is disabled make sure the id is unique
                    if (!renderer.isCacheAllowed()) {
                        jobId = new ArrayList<>(jobId);
                        jobId.add(asyncClientId);
                    }

                    response = new AsyncRendererExecutorResponse(status, asyncClientId);
                } else {
                    response = new AsyncRendererExecutorResponse(status);
                }

                request.setId(jobId);

                this.cache.put(status);
            } else {
                AsyncRendererResult result = syncRender(renderer, false, configuration);

                // Create a pseudo job status
                status = new AsyncRendererJobStatus(request, result);

                response = new AsyncRendererExecutorResponse(status);
            }
        }

        return response;
    }

    /**
     * Look for a running job or a cached result. This is executed without lock as it's executed for every cached
     * element of every page: the caches and the job executor are thread-safe, the result of a status is set last and
     * the registration of a new client is safe even when the job finishes concurrently (see
     * {@link AsyncRendererCache#addClient(AsyncRendererJobStatus, String)}).
     */
    private AsyncRendererExecutorResponse getCachedResponse(List<String> jobId, boolean asyncAllowed,
        AsyncRendererConfiguration configuration)
    {
        AsyncRendererJobStatus status = getCurrent(jobId);

        if (status != null
            && (status.getEndDate() == null || this.cacheControl.isCacheReadAllowed(status.getEndDate()))) {
            if (status.getResult() != null && !configuration.isPlaceHolderForced()) {
                // Available cached result, return it
                injectUses(status);

                return new AsyncRendererExecutorResponse(status);
            } else if (asyncAllowed) {
                // Already running job (or finished one when the placeholder is forced), associate it with another
                // client
                String clientId = newClientId();
                this.cache.addClient(status, clientId);

                return new AsyncRendererExecutorResponse(status, clientId);
            }
        }

        return null;
    }

    private AsyncRendererResult syncRender(AsyncRenderer renderer, boolean cached,
        AsyncRendererConfiguration configuration) throws RenderingException
    {
        if (configuration.isSecureReferenceSet()) {
            try {
                return this.authorExecutor.call(() -> renderer.render(false, cached),
                    configuration.getSecureAuthorReference(), configuration.getSecureDocumentReference());
            } catch (Exception e) {
                throw new RenderingException("Failed to execute renderer", e);
            }
        } else {
            return renderer.render(false, cached);
        }
    }

    private void injectUses(AsyncRendererJobStatus status)
    {
        Map<String, Collection<Object>> uses = status.getUses();

        if (uses != null) {
            for (Map.Entry<String, Collection<Object>> entry : uses.entrySet()) {
                AsyncContextHandler handler;
                try {
                    handler = this.componentManager.getInstance(AsyncContextHandler.class, entry.getKey());
                } catch (ComponentLookupException e) {
                    this.logger.error("Failed to get AsyncContextHandler with type [{}]", entry.getKey(), e);

                    continue;
                }

                handler.use(entry.getValue());
            }
        }
    }

    private Map<String, Serializable> getContext(boolean asyncAllowed, boolean cacheAllowed,
        AsyncRendererConfiguration configuration) throws JobException
    {
        Map<String, Serializable> savedContext = null;

        if (asyncAllowed || cacheAllowed) {
            if (configuration.getContextEntries() != null) {
                try {
                    savedContext = this.contextStore.save(configuration.getContextEntries());
                } catch (ComponentLookupException e) {
                    throw new JobException("Failed to save the context", e);
                }
            }

            // Inject the configured author, or the current one, so that the asynchronous execution is done with the same
            // rights as a synchronous execution. The result depends on the rights of that author on both paths, so the
            // author and its document are also part of the identifier of a cached result.
            savedContext = saveSecureContext(savedContext, configuration);
        }

        return savedContext;
    }

    /**
     * Without an explicit secure reference, the asynchronous execution reproduces the current secure context, which is
     * not possible when the current context is restricted or has dropped permissions.
     */
    private boolean isAsyncSupported(AsyncRendererConfiguration configuration)
    {
        if (configuration.isSecureReferenceSet()) {
            return true;
        }

        if (this.renderingContext.isRestricted()) {
            return false;
        }

        XWikiContext xcontext = this.xcontextProvider.get();
        if (xcontext != null) {
            XWikiDocument secureDocument = xcontext.getSecureDocument();

            return !xcontext.hasDroppedPermissions() && (secureDocument == null || !secureDocument.isRestricted());
        }

        return true;
    }

    private Map<String, Serializable> saveSecureContext(Map<String, Serializable> savedContext,
        AsyncRendererConfiguration configuration)
    {
        DocumentReference authorReference;
        DocumentReference documentReference;
        if (configuration.isSecureReferenceSet()) {
            authorReference = configuration.getSecureAuthorReference();
            documentReference = configuration.getSecureDocumentReference();
        } else {
            XWikiContext xcontext = this.xcontextProvider.get();
            if (xcontext == null) {
                return savedContext;
            }

            authorReference = xcontext.getAuthorReference();
            XWikiDocument secureDocument = xcontext.getSecureDocument();
            documentReference = secureDocument != null ? secureDocument.getDocumentReference() : null;
        }

        // The map generated by #save might not be modifiable
        Map<String, Serializable> result = savedContext != null ? new HashMap<>(savedContext) : new HashMap<>();

        result.put(XWikiContextContextStore.PROP_SECURE_AUTHOR, authorReference);
        result.put(XWikiContextContextStore.PROP_SECURE_DOCUMENT, documentReference);

        return result;
    }

    private AsyncRendererJobStatus getCurrent(List<String> jobId)
    {
        // Try to find the job status in a running job
        Job job = this.executor.getJob(jobId);

        // Found a running job, return it
        if (job instanceof AsyncRendererJob) {
            return (AsyncRendererJobStatus) job.getStatus();
        }

        // Try to find the job status in the cache
        AsyncRendererJobStatus status = this.cache.getSync(jobId);

        // Found a cache entry, return it
        if (status != null) {
            return status;
        }

        return null;
    }

    private List<String> getJobId(AsyncRenderer renderer, Map<String, Serializable> context)
    {
        List<String> rendererId = renderer.getId();

        if (MapUtils.isEmpty(context)) {
            return rendererId;
        }

        // Order context key to have a reliable job id
        Map<String, Serializable> orderedMap = new TreeMap<>(context);

        // The job id ends up in the HTML and in URLs, so the context is represented by a single digest, which keeps the
        // job id short whatever the number and the size of the context entries.
        List<String> id = new ArrayList<>(rendererId.size() + 1);
        id.addAll(rendererId);
        id.add(encode(DigestUtils.sha256(toIdString(orderedMap))));

        return id;
    }

    /**
     * Produce a string representation of a context value which only depends on its content, so that the same context
     * always produces the same job identifier (and thus the same key for the cached result). {@link String#valueOf}
     * is not enough because the string representation of an array is based on its identity, and arrays can be found
     * in context values (e.g. the values of the request parameters).
     * <p>
     * The string representation of the leaf values is URL encoded, so that it cannot contain the characters used to
     * separate the elements of arrays, maps and collections, and two different values cannot produce the same string
     * representation (e.g. a map with the entries {@code a=b} and {@code c=d}, and a map with the single entry
     * {@code a="b, c=d"}).
     */
    private String toIdString(Object value)
    {
        if (value != null && value.getClass().isArray()) {
            int length = Array.getLength(value);
            List<String> elements = new ArrayList<>(length);
            for (int i = 0; i < length; ++i) {
                elements.add(toIdString(Array.get(value, i)));
            }

            return elements.toString();
        } else if (value instanceof Map<?, ?> map && Boolean.TRUE.equals(ABSTRACTMAP_TOSTRING.get(map.getClass()))) {
            // Same format as AbstractMap#toString(), but applied recursively to the keys and values
            return map.entrySet().stream()
                .map(entry -> toIdString(entry.getKey()) + '=' + toIdString(entry.getValue()))
                .collect(Collectors.joining(", ", "{", "}"));
        } else if (value instanceof Collection<?> collection
            && Boolean.TRUE.equals(ABSTRACTCOLLECTION_TOSTRING.get(collection.getClass()))) {
            // Same format as AbstractCollection#toString(), but applied recursively to the elements
            return collection.stream().map(this::toIdString)
                .collect(Collectors.joining(", ", "[", "]"));
        } else if (value instanceof Serializable serializable
            && Boolean.TRUE.equals(OBJECT_TOSTRING.get(serializable.getClass()))) {
            // The default toString() implementation is based on the identity of the object, so rely on its serialized
            // form instead
            return URLEncoder.encode(toSerializedString(serializable), StandardCharsets.UTF_8);
        }

        // Respect any custom toString() implementation
        return URLEncoder.encode(String.valueOf(value), StandardCharsets.UTF_8);
    }

    private String toSerializedString(Serializable value)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream stream = new ObjectOutputStream(bytes)) {
            stream.writeObject(value);
        } catch (IOException e) {
            // Not much we can do (the value is probably not fully serializable)
            this.logger.debug("Failed to serialize a context value of type [{}], the job id will depend on its"
                + " identity, so the cached result won't be reused: {}", value.getClass().getName(),
                ExceptionUtils.getRootCauseMessage(e));

            return String.valueOf(value);
        }

        return value.getClass().getName() + '@' + encode(DigestUtils.sha256(bytes.toByteArray()));
    }

    private static String encode(byte[] digest)
    {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private static boolean isToStringDeclaredBy(Class<?> type, Class<?> declaringClass)
    {
        try {
            return type.getMethod("toString").getDeclaringClass() == declaringClass;
        } catch (NoSuchMethodException e) {
            // Cannot happen since toString() is declared by Object
            return false;
        }
    }
}
