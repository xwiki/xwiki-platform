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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Predicate;

import org.apache.commons.lang3.math.NumberUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.store.TemporaryAttachmentSessionsManager;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.internal.web.ObjectParameterName;
import com.xpn.xwiki.util.Util;

/**
 * An object containing the information sent in an action request to perform changes on a document.
 *
 * @version $Id$
 */
public class EditForm extends XWikiForm
{
    private static final Logger LOGGER = LoggerFactory.getLogger(EditForm.class);

    // ---- Form fields -------------------------------------------------
    private String content;

    private String web;

    private String name;

    private String parent;

    private String creator;

    private String template;

    private String language;

    private String defaultLanguage;

    private String defaultTemplate;

    private String title;

    private String comment;

    private boolean isMinorEdit = false;

    private String tags;

    private boolean lockForce;

    private String syntaxId;

    private boolean convertSyntax;

    private String hidden;

    private String enforceRequiredRights;
    
    private ObjectPolicyType objectPolicy;

    private Map<String, List<Integer>> objectsToRemove;

    private Map<String, List<Integer>> objectsToAdd;

    private Map<String, SortedMap<Integer, Map<String, String[]>>> updateOrCreateMap;

    /**
     * The properties received through a parameter name in which an underscore of the class is escaped.
     */
    private Map<String, SortedMap<Integer, Map<String, String[]>>> escapedObjectProperties = Collections.emptyMap();

    private List<String> temporaryUploadedFiles;

    @Override
    public void readRequest()
    {
        XWikiRequest request = getRequest();
        setContent(request.getParameter("content"));
        setWeb(request.getParameter("web"));
        setName(request.getParameter("name"));
        setParent(request.getParameter("parent"));
        setTemplate(request.getParameter("template"));
        setDefaultTemplate(request.getParameter("default_template"));
        setCreator(request.getParameter("creator"));
        setLanguage(request.getParameter("language"));
        setTitle(request.getParameter("title"));
        setComment(request.getParameter("comment"));
        setDefaultLanguage(request.getParameter("defaultLanguage"));
        setTags(request.getParameterValues("tags"));
        setLockForce("1".equals(request.getParameter("force")));
        setMinorEdit(request.getParameter("minorEdit") != null);
        setSyntaxId(request.getParameter("syntaxId"));
        setConvertSyntax(Boolean.valueOf(request.getParameter("convertSyntax")));
        setHidden(request.getParameter("xhidden"));
        setEnforceRequiredRights(request.getParameter("enforceRequiredRights"));
        setObjectPolicy(request.getParameter("objectPolicy"));
        setUpdateOrCreateMap(request);
        this.escapedObjectProperties = parseObjectProperties(request, ObjectParameterName::isEscaped);
        setObjectsToRemove(request.getParameterValues("deletedObjects"));
        setObjectsToAdd(request.getParameterValues("addedObjects"));
        setTemporaryUploadedFiles(request.getParameterValues("uploadedFiles"));
    }

    public void setTags(String[] parameter)
    {
        if (parameter == null) {
            this.tags = null;
            return;
        }
        StringBuilder tagsBuilder = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < parameter.length; ++i) {
            if (!"".equals(parameter[i])) {
                if (first) {
                    first = false;
                } else {
                    tagsBuilder.append("|");
                }
                tagsBuilder.append(parameter[i]);
            }
        }
        this.tags = tagsBuilder.toString();
    }

    public String getTags()
    {
        return this.tags;
    }

    public String getContent()
    {
        return this.content;
    }

    public void setContent(String content)
    {
        this.content = content;
    }

    public String getWeb()
    {
        return this.web;
    }

    public void setWeb(String web)
    {
        this.web = web;
    }

    public String getName()
    {
        return this.name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public String getLanguage()
    {
        return this.language;
    }

    public void setLanguage(String language)
    {
        this.language = Util.normalizeLanguage(language);
    }

    public int getObjectNumbers(String prefix)
    {
        String nb = getRequest().getParameter(prefix + "_nb");
        return NumberUtils.toInt(nb);
    }

    /**
     * @param prefix the name of an object, with the format {@code <class>_<number>}
     * @return the values of the properties received for that object, by property name; a property received both with
     *     and without escaping the underscores of the class has the value received with the escaping
     */
    public Map<String, String[]> getObject(String prefix)
    {
        @SuppressWarnings("unchecked")
        Map<String, String[]> allParameters = getRequest().getParameterMap();
        Map<String, String[]> result = new HashMap<>();
        for (Map.Entry<String, String[]> entry : allParameters.entrySet()) {
            String parameterName = entry.getKey();
            if (parameterName.startsWith(prefix + "_")) {
                String newname = parameterName.substring(prefix.length() + 1);
                result.put(newname, entry.getValue());
            }
        }
        if (!this.escapedObjectProperties.isEmpty()) {
            ObjectParameterName.parseObject(prefix)
                .map(objectName -> this.escapedObjectProperties
                    .getOrDefault(objectName.className(), Collections.emptySortedMap())
                    .get(NumberUtils.toInt(objectName.number(), -1)))
                .ifPresent(result::putAll);
        }
        return result;
    }

    public String getParent()
    {
        return this.parent;
    }

    public void setParent(String parent)
    {
        this.parent = parent;
    }

    public String getCreator()
    {
        return this.creator;
    }

    public void setCreator(String creator)
    {
        this.creator = creator;
    }

    public String getTemplate()
    {
        return this.template;
    }

    public void setTemplate(String template)
    {
        this.template = template;
    }

    public String getDefaultTemplate()
    {
        return this.defaultTemplate;
    }

    public void setDefaultTemplate(String defaultTemplate)
    {
        this.defaultTemplate = defaultTemplate;
    }

    public String getDefaultLanguage()
    {
        return this.defaultLanguage;
    }

    public void setDefaultLanguage(String defaultLanguage)
    {
        this.defaultLanguage = Util.normalizeLanguage(defaultLanguage);
    }

    public String getTitle()
    {
        return this.title;
    }

    public void setTitle(String title)
    {
        this.title = title;
    }

    public String getComment()
    {
        return this.comment;
    }

    public void setComment(String comment)
    {
        this.comment = comment;
    }

    public boolean isMinorEdit()
    {
        return this.isMinorEdit;
    }

    public void setMinorEdit(boolean isMinorEdit)
    {
        this.isMinorEdit = isMinorEdit;
    }

    public boolean isLockForce()
    {
        return this.lockForce;
    }

    public void setLockForce(boolean lockForce)
    {
        this.lockForce = lockForce;
    }

    public String getSyntaxId()
    {
        return this.syntaxId;
    }

    public void setSyntaxId(String syntaxId)
    {
        this.syntaxId = syntaxId;
    }

    /**
     * @return {@code true} if the document content and meta data should be converted to the new syntax specified on the
     *         edit form, {@code false} otherwise
     * @see #syntaxId
     * @since 12.6.3
     * @since 12.9RC1
     */
    public boolean isConvertSyntax()
    {
        return this.convertSyntax;
    }

    /**
     * Sets whether to convert the document content and meta data to the new syntax specified on the edit form.
     * 
     * @param convertSyntax {@code true} to convert the document content and meta data to the new syntax, {@code false}
     *            to only change the syntax identifier
     * @since 12.6.3
     * @since 12.9RC1
     */
    public void setConvertSyntax(boolean convertSyntax)
    {
        this.convertSyntax = convertSyntax;
    }

    public String getHidden()
    {
        return this.hidden;
    }

    public void setHidden(String hidden)
    {
        this.hidden = hidden;
    }

    /**
     * @return the enforce required rights flag, see {@link XWikiDocument#isEnforceRequiredRights()}
     * @since 16.10.0RC1
     */
    public String getEnforceRequiredRights()
    {
        return this.enforceRequiredRights;
    }

    /**
     * @param enforceRequiredRights the enforce required rights flag, see {@link XWikiDocument#isEnforceRequiredRights()}
     * @since 16.10.0RC1
     */
    public void setEnforceRequiredRights(String enforceRequiredRights)
    {
        this.enforceRequiredRights = enforceRequiredRights;
    }

    /**
     * Return the object policy given in the HTTP request. See {@link com.xpn.xwiki.web.ObjectPolicyType
     * ObjectPolicyType} for more information about what is an object policy.
     *
     * @return the Object Policy type
     * @since 7.0RC1
     */
    public ObjectPolicyType getObjectPolicy() {
        return this.objectPolicy;
    }

    /**
     * see {@link #getObjectPolicy}
     *
     * @param objectPolicyName is a string converted to {@link com.xpn.xwiki.web.ObjectPolicyType ObjectPolicyType}
     * @since 7.0RC1
     */
    private void setObjectPolicy(String objectPolicyName)
    {
        this.objectPolicy = ObjectPolicyType.forName(objectPolicyName);
    }

    private void setObjectsToRemove(String[] objectsToRemove)
    {
        this.objectsToRemove = parseObjectNames(objectsToRemove, "removed");
    }

    public Map<String, List<Integer>> getObjectsToRemove()
    {
        return objectsToRemove;
    }

    private void setObjectsToAdd(String[] objectsToAdd)
    {
        this.objectsToAdd = parseObjectNames(objectsToAdd, "added");
    }

    private void setTemporaryUploadedFiles(String[] temporaryUploadedFiles)
    {
        if (temporaryUploadedFiles == null || temporaryUploadedFiles.length == 0) {
            this.temporaryUploadedFiles = Collections.emptyList();
        } else {
            this.temporaryUploadedFiles = Arrays.asList(temporaryUploadedFiles);
        }
    }

    /**
     * Retrieve the list of temporary uploaded files to add as attachment.
     *
     * @see TemporaryAttachmentSessionsManager
     * @return a list of filenames that should be attached.
     * @since 14.3RC1
     */
    public List<String> getTemporaryUploadedFiles()
    {
        return temporaryUploadedFiles;
    }

    public Map<String, List<Integer>> getObjectsToAdd()
    {
        return objectsToAdd;
    }

    /**
     * See {@link #getUpdateOrCreateMap()} for more information how the information are retrieved.
     */
    private void setUpdateOrCreateMap(XWikiRequest request)
    {
        if (ObjectPolicyType.UPDATE_OR_CREATE.equals(getObjectPolicy())) {
            this.updateOrCreateMap = parseObjectProperties(request, parameterName -> true);
        } else {
            this.updateOrCreateMap = Collections.emptyMap();
        }
    }

    private Map<String, List<Integer>> parseObjectNames(String[] objectNames, String action)
    {
        if (objectNames == null) {
            return Collections.emptyMap();
        }
        Map<String, List<Integer>> result = new HashMap<>();
        for (String objectName : objectNames) {
            Optional<ObjectParameterName> parsedName = ObjectParameterName.parseObject(objectName);
            if (parsedName.isPresent()) {
                ObjectParameterName parameterName = parsedName.get();
                try {
                    int number = Integer.parseInt(parameterName.number());
                    result.computeIfAbsent(parameterName.className(), key -> new ArrayList<>()).add(number);
                } catch (NumberFormatException e) {
                    LOGGER.warn("Invalid xobject number [{}], ignoring {} xobject [{}].", parameterName.number(),
                        action, objectName);
                }
            }
        }
        return result;
    }

    private Map<String, SortedMap<Integer, Map<String, String[]>>> parseObjectProperties(XWikiRequest request,
        Predicate<String> filter)
    {
        Map<String, SortedMap<Integer, Map<String, String[]>>> result = new HashMap<>();
        @SuppressWarnings("unchecked")
        Map<String, String[]> allParameters = request.getParameterMap();
        for (Map.Entry<String, String[]> parameter : allParameters.entrySet()) {
            Optional<ObjectParameterName> parsedName =
                Optional.of(parameter.getKey()).filter(filter).flatMap(ObjectParameterName::parseProperty);
            if (parsedName.isPresent()) {
                ObjectParameterName parameterName = parsedName.get();
                try {
                    int number = Integer.parseInt(parameterName.number());
                    result.computeIfAbsent(parameterName.className(), key -> new TreeMap<>())
                        .computeIfAbsent(number, key -> new HashMap<>())
                        .put(parameterName.propertyName(), parameter.getValue());
                } catch (NumberFormatException e) {
                    // If the number isn't valid, skip the property update
                    LOGGER.warn("Invalid xobject number [{}], ignoring property update [{}].", parameterName.number(),
                        parameter.getKey());
                }
            }
        }
        return result;
    }

    /**
     * If current objectPolicyType is {@link ObjectPolicyType#UPDATE_OR_CREATE}, retrieve a map from the request
     * parameters of the form {@code &lt;spacename&gt;.&lt;classname&gt;_&lt;number&gt;_<propertyname>'}
     * Keys of this map will be the reference {@code &lt;spacename&gt;.<classname>} to the Class
     * (for example, 'XWiki.XWikiRights'), the content is a list where each element describe property for the
     * object {@code &lt;number&gt;}. Element of the list is a map where key is {@code <propertyname>} and
     * content is the array of corresponding values.
     *
     * Example with a list of HTTP parameters:
     * <ul>
     * <li>XWiki.XWikiRights_0_users=XWiki.Admin</li>
     * <li>XWiki.XWikiRights_0_users=XWiki.Me</li>
     * <li>XWiki.XWikiRights_0_groups=XWiki.XWikiAllGroup</li>
     * <li>XWiki.XWikiRights_1_user=XWiki.Admin</li>
     * <li>XWiki.XWikiUsers_1_name=Spirou</li>
     * </ul>
     * will result in the following map <code>
     * {
     *   "XWiki.XWikiRights": {
     *     "0": {
     *       "users": ["XWiki.Admin", "XWiki.Me"],
     *       "groups": ["XWiki.XWikiAllGroup"]
     *     },
     *     "1": {
     *       "users": ["XWiki.Admin"]
     *     }
     *   ],
     *   "XWiki.XWikiUsers":
     *     "1": {
     *       "name": ["Spirou"]
     *     }
     *   ]
     * }
     * </code>
     * An underscore of the class name that would be taken for the start of {@code _<number>_} has to be escaped with a
     * backslash in the parameter name, e.g. {@code Space.My\_42_Class_0_title} for the class
     * {@code Space.My_42_Class}. The keys of the map don't contain that escaping.
     *
     * Note that the resulting map does not guarantee the consistency of the properties in regards with the actual
     * definition of the XClass. For example, the request could contain {@code XWiki.XWikiRights_0_foobar=value}: the
     * resulting map will always return a parameter "foobar" for XWiki.XWikiRights
     * even if the xclass does not define it or even if the xclass does not exist.
     *
     * If the current objectPolicyType is not {@link ObjectPolicyType#UPDATE_OR_CREATE}
     * it will return an empty map.
     *
     * @return a map containing ordered data or an empty map.
     */
    public Map<String, SortedMap<Integer, Map<String, String[]>>> getUpdateOrCreateMap()
    {
        return updateOrCreateMap;
    }
}
