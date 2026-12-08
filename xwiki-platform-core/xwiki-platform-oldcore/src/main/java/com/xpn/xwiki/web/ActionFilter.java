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
import java.util.Enumeration;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.configuration.ConfigurationSource;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.internal.XWikiCfgConfigurationSource;

/**
 * A filter that dispatches requests to the right action, depending on the button that was pressed in the editing form.
 * This is needed since the browser cannot send the form data to different URLs depending on the button pressed, and an
 * XHTML form has only one target URL. In previous versions of XWiki this was accomplished using javascript code, with a
 * fall-back on a pseudo-dispatcher inside the {@link PreviewAction}, which was on obvious case of bad code design.
 * <p>
 * The filter dispatches requests based on the presence of a request parameter starting with {@code action_} followed by
 * the name of the action that should actually process the request. For example, the button that does
 * {@code Save and Continue} looks like:
 *
 * <pre>
 * &lt;input type=&quot;submit&quot; name=&quot;action_saveandcontinue&quot; value=&quot;...&quot;/&gt;
 * </pre>
 *
 * As a result, when clicking the button, the request is not sent to the form's target ({@code preview}), but is
 * actually forwarded internally to {@code /bin/saveandcontinue/The/Document}.
 * <p>
 * While the class is much older, the since annotation was moved to 17.0.0RC1 because it implement a completely
 * different API from Java point of view.
 *
 * @version $Id$
 * @since 1.8M1
 * @since 17.0.0RC1
 */
public class ActionFilter implements Filter
{
    /**
     * Logging helper.
     */
    private static final Logger LOGGER = LoggerFactory.getLogger(ActionFilter.class);

    /**
     * The query property name prefix that indicates the target action.
     */
    private static final String ACTION_PREFIX = "action_";

    /**
     * The allowed action names. The action name is taken from a request parameter name, which is decoded by the
     * servlet container, and is injected in the path passed to {@link HttpServletRequest#getRequestDispatcher(String)}.
     * Accepting characters like {@code /}, {@code .}, {@code ?} or {@code %} would allow forwarding the request to any
     * resource of the web application (including the content of {@code WEB-INF}), bypassing the container protections
     * which are not applied to forwarded requests, so only a single path segment made of safe characters is accepted.
     */
    private static final Pattern ACTION_NAME_PATTERN = Pattern.compile("[a-zA-Z0-9_\\-]+");

    /**
     * URL path separator.
     */
    private static final String PATH_SEPARATOR = "/";

    /**
     * The name of the request attribute that specifies if the action has been already dispatched. This flag is required
     * to prevent recursive dispatch loop and allows us to map this filter to INCLUDE and FORWARD. The value of this
     * request attribute is a string. The associated boolean value is determined using {@link Boolean#valueOf(String)}.
     */
    private static final String ATTRIBUTE_ACTION_DISPATCHED = ActionFilter.class.getName() + ".actionDispatched";

    @Override
    public void init(FilterConfig filterConfig) throws ServletException
    {
        // Nothing to do, this filter has no configuration to read.
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
        throws IOException, ServletException
    {
        // Only HTTP requests can be dispatched.
        if (request instanceof HttpServletRequest hrequest
            && !Boolean.parseBoolean((String) request.getAttribute(ATTRIBUTE_ACTION_DISPATCHED))) {
            Enumeration<String> parameterNames = hrequest.getParameterNames();
            while (parameterNames.hasMoreElements()) {
                String parameter = parameterNames.nextElement();

                // If some xactions are passed as parameter, the parameters prefixed with 'action_' are only taken into
                // account if they are part of the xaction list. Otherwise, all the parameters prefixed with 'action_'
                // are accepted.
                String[] xactions = request.getParameterValues("xaction");
                if (isValidActionParameter(parameter) && (xactions == null
                    || Stream.of(xactions).anyMatch(it -> Objects.equals(parameter, String.format("action_%s", it))))) {
                    String targetURL = getTargetURL(hrequest, parameter);
                    RequestDispatcher dispatcher = hrequest.getRequestDispatcher(targetURL);
                    if (dispatcher != null) {
                        LOGGER.debug("Forwarding request to [{}]", targetURL);

                        request.setAttribute(ATTRIBUTE_ACTION_DISPATCHED, "true");
                        dispatcher.forward(hrequest, response);
                        // Allow multiple calls to this filter as long as they are not nested.
                        request.removeAttribute(ATTRIBUTE_ACTION_DISPATCHED);
                        // If the request was forwarder to another path, don't continue the normal processing chain.
                        return;
                    }
                }
            }
        }
        // Let the request pass through unchanged.
        chain.doFilter(request, response);
    }

    private boolean isValidActionParameter(String parameter)
    {
        return parameter.startsWith(ACTION_PREFIX)
            && ACTION_NAME_PATTERN.matcher(parameter.substring(ACTION_PREFIX.length())).matches();
    }

    @Override
    public void destroy()
    {
        // No finalization needed.
    }

    /**
     * Compose a new URL path based on the original request and the specified action. The result is relative to the
     * application context, so that it can be used with {@link HttpServletRequest#getRequestDispatcher(String)}. For
     * example, calling this method with a request for {@code /xwiki/bin/edit/Some/Document} and {@code action_save},
     * the result is {@code /bin/save/Some/Document}.
     *
     * @param request the original request
     * @param action the action parameter, starting with {@code action_}
     * @return The rebuilt URL path, with the specified action in place of the original action. Note that unlike the
     *         HTTP path, this does not contain the application context part.
     */
    private String getTargetURL(HttpServletRequest request, String action)
    {
        String newAction = PATH_SEPARATOR + action.substring(ACTION_PREFIX.length());

        // Extract the document name from the requested path. We don't use getPathInfo() since it is decoded
        // by the container, thus it will not work when XWiki uses a non-UTF-8 encoding.
        String path = request.getRequestURI();

        // First step, remove the context path, if any.
        path = XWiki.stripSegmentFromPath(path, request.getContextPath());

        // Second step, remove the servlet path, if any.
        String servletPath = request.getServletPath();
        path = XWiki.stripSegmentFromPath(path, servletPath);

        // Third step, remove the action name. This step is mandatory, so this filter will fail if the requested
        // action was a hidden (default) 'view', like in '/bin/Main/'. This is OK, since forms don't use 'view' as a
        // target.
        int index = path.indexOf(PATH_SEPARATOR, 1);

        // We need to also get rid of the wiki name in case of a XWiki instance in path-based mode.
        ConfigurationSource configuration =
            Utils.getComponent(ConfigurationSource.class, XWikiCfgConfigurationSource.ROLEHINT);
        if ("1".equals(configuration.getProperty("xwiki.virtual.usepath", "1"))
            && (PATH_SEPARATOR + configuration.getProperty("xwiki.virtual.usepath.servletpath", "wiki")).equals(
                servletPath)) {
            // Move the wiki name together with the servlet path
            servletPath += path.substring(0, index);
            index = path.indexOf(PATH_SEPARATOR, index + 1);
        }

        String document = path.substring(index);

        // Compose the target URL starting with the servlet path.
        return servletPath + newAction + document;
    }
}
