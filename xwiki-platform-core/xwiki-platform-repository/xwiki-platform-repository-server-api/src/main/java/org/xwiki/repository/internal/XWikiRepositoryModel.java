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
package org.xwiki.repository.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.extension.Extension;
import org.xwiki.extension.RemoteExtension;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.rating.RatingExtension;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.RegexEntityReference;

import com.xpn.xwiki.objects.BaseObjectReference;

public final class XWikiRepositoryModel
{
    // References

    /**
     * @since 9.4RC1
     */
    public static final String EXTENSION_SPACENAME = "ExtensionCode";

    /**
     * @since 17.9.0RC1
     */
    public static final String EXTENSIONVERSIONS_SPACENAME = "Versions";

    public static final String EXTENSION_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionClass";

    public static final String AVERAGERATING_CLASSNAME = "XWiki.AverageRatingsClass";

    public static final String EXTENSIONVERSION_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionVersionClass";

    public static final String EXTENSIONDEPENDENCY_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionDependencyClass";

    public static final String EXTENSIONPROXY_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionProxyClass";

    /**
     * @since 16.8.0RC1
     */
    public static final String EXTENSIONSUPPORTER_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionSupporterClass";

    /**
     * @since 16.8.0RC1
     */
    public static final String EXTENSIONSUPPORTPLAN_CLASSNAME = EXTENSION_SPACENAME + ".ExtensionSupportPlanClass";

    public static final LocalDocumentReference EXTENSION_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionClass");

    /**
     * Used to match any extension object.
     * 
     * @since 9.4RC1
     */
    public static final RegexEntityReference EXTENSION_OBJECTREFERENCE = BaseObjectReference.any(EXTENSION_CLASSNAME);

    public static final LocalDocumentReference EXTENSIONVERSION_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionVersionClass");

    public static final LocalDocumentReference EXTENSIONDEPENDENCY_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionDependencyClass");

    public static final LocalDocumentReference EXTENSIONPROXY_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionProxyClass");

    /**
     * @since 16.8.0RC1
     */
    public static final LocalDocumentReference EXTENSIONSUPPORTER_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionSupporterClass");

    /**
     * @since 16.8.0RC1
     */
    public static final LocalDocumentReference EXTENSIONSUPPORTPLAN_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionSupportPlanClass");

    public static final LocalDocumentReference EXTENSION_TEMPLATEREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ExtensionTemplate");

    public static final String CONFIGURATION_CLASSNAME = "ExtensionCode.RepositoryConfigClass";

    public static final LocalDocumentReference CONFIGURATION_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "RepositoryConfigClass");

    public static final LocalDocumentReference CONFIGURATION_REFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "RepositoryConfig");

    /**
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public static final String PROJECT_CLASSNAME = EXTENSION_SPACENAME + ".ProjectClass";

    /**
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public static final LocalDocumentReference PROJECT_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ProjectClass");

    /**
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public static final String PROJECTVERSION_CLASSNAME = EXTENSION_SPACENAME + ".ProjectVersionClass";

    /**
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public static final LocalDocumentReference PROJECTVERSION_CLASSREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ProjectVersionClass");

    /**
     * @since 18.5.0RC1
     * @since 18.4.2
     */
    public static final LocalDocumentReference PROJECT_TEMPLATEREFERENCE =
        new LocalDocumentReference(EXTENSION_SPACENAME, "ProjectTemplate");

    // Tools

    /**
     * @since 8.4RC1
     */
    public static final String PROPSUFFIX_EMPTYCOLLECTION = "_empty";

    // Properties

    public static final String PROP_EXTENSION_ID = "id";

    /**
     * @since 18.7.0RC1
     * @since 18.4.4
     */
    public static final String PROP_PROJECT_ID = PROP_EXTENSION_ID;

    /**
     * @since 15.0RC1
     * @since 14.10.2
     */
    public static final String PROP_EXTENSION_PROJECT = "project";

    /**
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public static final String PROP_PROJECT_DEPRECATED = "deprecated";

    public static final String PROP_EXTENSION_TYPE = "type";

    public static final String PROP_EXTENSION_LICENSENAME = "licenseName";

    public static final String PROP_EXTENSION_SUMMARY = "summary";

    public static final String PROP_EXTENSION_DESCRIPTION = "description";

    public static final String PROP_EXTENSION_NAME = "name";

    public static final String PROP_EXTENSION_WEBSITE = "website";

    public static final String PROP_EXTENSION_AUTHORS = "authors";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_EXTENSION_SUPPORTPLANS = "supportPlans";

    /**
     * @since 15.0RC1
     * @since 14.10.2
     */
    public static final String PROP_EXTENSION_PREVIOUSIDS = "previousIds";

    /**
     * @since 15.0RC1
     * @since 14.10.2
     */
    public static final String PROP_EXTENSION_PREVIOUSIDS_EMPTY =
        PROP_EXTENSION_PREVIOUSIDS + PROPSUFFIX_EMPTYCOLLECTION;

    public static final String PROP_EXTENSION_FEATURES = "features";

    public static final String PROP_EXTENSION_CATEGORY = "category";

    /**
     * @since 8.3RC1
     */
    public static final String PROP_EXTENSION_RECOMMENDED = "recommended";

    /**
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    public static final String PROP_EXTENSION_DEPRECATED = "deprecated";

    public static final String PROP_EXTENSION_ALLOWEDNAMESPACES = "allowednamespaces";

    public static final String PROP_EXTENSION_ALLOWEDNAMESPACES_EMPTY = "allowednamespaces_empty";

    public static final String PROP_EXTENSION_SCMURL = "source";

    public static final String PROP_EXTENSION_SCMCONNECTION = "scmconnection";

    public static final String PROP_EXTENSION_SCMDEVCONNECTION = "scmdevconnection";

    /**
     * @since 18.6.0RC1
     */
    public static final String PROP_EXTENSION_SCMTAG = "scmtag";

    /**
     * @since 18.6.0RC1
     */
    public static final String PROP_EXTENSION_STAG = "scmtag";

    /**
     * @since 7.3M1
     */
    public static final String PROP_EXTENSION_ISSUEMANAGEMENT_SYSTEM = "issueManagementSystem";

    /**
     * @since 7.3M1
     */
    public static final String PROP_EXTENSION_ISSUEMANAGEMENT_URL = "issueManagementURL";

    public static final String PROP_EXTENSION_PROPERTIES = "properties";

    /**
     * @since 17.9.0RC1
     */
    public static final String PROP_EXTENSION_VERSIONPAGE = "versionPage";

    public static final String PROP_VERSION_ID = "id";

    public static final String PROP_VERSION_VERSION = "version";

    public static final String PROP_VERSION_DOWNLOAD = "download";

    /**
     * @since 7.3M1
     */
    public static final String PROP_VERSION_FEATURES = "features";

    /**
     * @since 17.9.0RC1
     */
    public static final String PROP_VERSION_INDEX = "index";

    /**
     * @since 18.1.0RC1
     * @since 17.10.4
     */
    public static final String PROP_VERSION_NOTES = "notes";

    /**
     * @since 7.3M1
     */
    public static final String PROP_VERSION_REPOSITORIES = "repositories";

    public static final String PROP_DEPENDENCY_EXTENSIONVERSION = "extensionVersion";

    public static final String PROP_DEPENDENCY_ID = "id";

    public static final String PROP_DEPENDENCY_CONSTRAINT = "constraint";

    /**
     * @since 18.1.0RC1
     * @since 17.10.4
     */
    public static final String PROP_DEPENDENCY_EXCLUSIONS = "exclusions";

    /**
     * @since 9.6RC1
     */
    public static final String PROP_DEPENDENCY_OPTIONAL = "optional";

    /**
     * @since 7.3M1
     */
    public static final String PROP_DEPENDENCY_REPOSITORIES = PROP_VERSION_REPOSITORIES;

    public static final String PROP_PROXY_REPOSITORYID = "repositoryId";

    public static final String PROP_PROXY_REPOSITORYTYPE = "repositoryType";

    public static final String PROP_PROXY_REPOSITORYURI = "repositoryURI";

    public static final String PROP_PROXY_AUTOUPDATE = "autoUpdate";

    public static final String PROP_PROXY_PROXYLEVEL = "proxyLevel";

    public static final String PROP_PROXY_PROXYLEVEL_VALUE_FILE = "file";

    public static final String PROP_PROXY_PROXYLEVEL_VALUE_VERSION = "history";

    public static final String PROP_CONFIGURATION_DEFAULTIDPREFIX = "defaultIdPrefix";

    public static final String PROP_CONFIGURATION_VALIDTYPES = "validTypes";

    /**
     * @since 19.0.0RC1
     * @since 18.10.2
     */
    public static final String PROP_CONFIGURATION_ALLOWMANUALDOWNLOADS = "allowManualDownloads";

    public static final String PROP_RATING_TOTALVOTES = "nbvotes";

    public static final String PROP_RATING_AVERAGEVOTE = "averagevote";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTER_ACTIVE = "active";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTER_URL = "url";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTPLAN_ACTIVE = "active";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTPLAN_SUPPORTER = "supporter";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTPLAN_URL = "url";

    /**
     * @since 16.8.0RC1
     */
    public static final String PROP_SUPPORTPLAN_PAYING = "paying";

    // Consolidation

    /**
     * @since 18.7.0RC1
     * @since 18.4.4
     */
    public static final String PROP_LASTVERSION = "lastVersion";

    public static final String PROP_EXTENSION_VALIDEXTENSION = "validExtension";

    // Solr

    public static final String SOLR_STRING = "string";

    public static final String SOLR_INTEGER = "int";

    public static final String SOLR_BOOLEAN = "boolean";

    public static final String SOLRPROP_EXTENSION_VALIDEXTENSION =
        toExtensionClassSolrPropertyName(PROP_EXTENSION_VALIDEXTENSION, SOLR_BOOLEAN);

    public static final String SOLRPROP_LASTVERSION = toExtensionClassSolrPropertyName(PROP_LASTVERSION, SOLR_STRING);

    public static final Map<String, SolrField> SOLR_FIELDS = new HashMap<>();

    public static class ExtensionSolrField extends SolrField
    {
        public ExtensionSolrField(String name, Float boostValue)
        {
            this(name, SOLR_STRING, boostValue);
        }

        public ExtensionSolrField(String name, String type, Float boostValue)
        {
            super(toExtensionClassSolrPropertyName(name, type), toExtensionClassSolrOrderPropertyName(name, type),
                type != null ? toExtensionClassSolrPropertyName(name) : null, boostValue);
        }
    }

    public static class RatingSolrField extends SolrField
    {
        public RatingSolrField(String name, Float boostValue)
        {
            this(name, SOLR_STRING, boostValue);
        }

        public RatingSolrField(String name, String type, Float boostValue)
        {
            super(toAverageRatingClassSolrPropertyName(name, type),
                toAverageRatingClassSolrOrderPropertyName(name, type),
                type != null ? toAverageRatingClassSolrPropertyName(name) : null, boostValue);
        }
    }

    public static class SolrField
    {
        public final String name;

        public final String orderName;

        public final String boostName;

        public final Float boostValue;

        public SolrField(String name, String orderName, String boostName, Float boostValue)
        {
            this.name = name;
            this.orderName = orderName;
            this.boostName = boostName;
            this.boostValue = boostValue;
        }
    }

    static {
        SOLR_FIELDS.put(Extension.FIELD_ID, new ExtensionSolrField(PROP_EXTENSION_ID, 10.0f));
        SOLR_FIELDS.put(Extension.FIELD_FEATURE, new ExtensionSolrField(PROP_EXTENSION_FEATURES, 9.0f));
        SOLR_FIELDS.put(Extension.FIELD_FEATURES, SOLR_FIELDS.get(Extension.FIELD_FEATURE));
        SOLR_FIELDS.put(Extension.FIELD_NAME, new ExtensionSolrField(PROP_EXTENSION_NAME, 8.0f));
        SOLR_FIELDS.put(Extension.FIELD_TYPE, new ExtensionSolrField(PROP_EXTENSION_TYPE, 8.0f));
        SOLR_FIELDS.put(Extension.FIELD_CATEGORY, new ExtensionSolrField(PROP_EXTENSION_CATEGORY, 7.0f));
        SOLR_FIELDS.put(Extension.FIELD_SUMMARY, new ExtensionSolrField(PROP_EXTENSION_SUMMARY, 6.0f));

        // We only search in the description but we don't retrieve it (because it's not stored in a stable field)
        SOLR_FIELDS.put(Extension.FIELD_DESCRIPTION, new SolrField(PROP_EXTENSION_DESCRIPTION, null, null, 5.0f));

        // Not very interesting for fulltext search
        SOLR_FIELDS.put(Extension.FIELD_AUTHOR, new ExtensionSolrField(PROP_EXTENSION_AUTHORS, null));
        SOLR_FIELDS.put(Extension.FIELD_AUTHORS, SOLR_FIELDS.get(Extension.FIELD_AUTHOR));
        SOLR_FIELDS.put(Extension.FIELD_VERSION, new ExtensionSolrField(PROP_LASTVERSION, null));
        SOLR_FIELDS.put(Extension.FIELD_LICENSE, new ExtensionSolrField(PROP_EXTENSION_LICENSENAME, null));
        SOLR_FIELDS.put(Extension.FIELD_LICENSES, SOLR_FIELDS.get(Extension.FIELD_LICENSE));
        SOLR_FIELDS.put(Extension.FIELD_SCM, new ExtensionSolrField(PROP_EXTENSION_SCMURL, null));
        SOLR_FIELDS.put(PROP_EXTENSION_SCMCONNECTION, new ExtensionSolrField(PROP_EXTENSION_SCMCONNECTION, null));
        SOLR_FIELDS.put(PROP_EXTENSION_SCMDEVCONNECTION, new ExtensionSolrField(PROP_EXTENSION_SCMDEVCONNECTION, null));
        SOLR_FIELDS.put(PROP_EXTENSION_STAG, new ExtensionSolrField(PROP_EXTENSION_STAG, null));
        SOLR_FIELDS.put(PROP_EXTENSION_ISSUEMANAGEMENT_SYSTEM,
            new ExtensionSolrField(PROP_EXTENSION_ISSUEMANAGEMENT_SYSTEM, null));
        SOLR_FIELDS.put(PROP_EXTENSION_ISSUEMANAGEMENT_URL,
            new ExtensionSolrField(PROP_EXTENSION_ISSUEMANAGEMENT_URL, null));
        SOLR_FIELDS.put(Extension.FIELD_WEBSITE, new ExtensionSolrField(PROP_EXTENSION_WEBSITE, null));
        SOLR_FIELDS.put(Extension.FIELD_NAMESPACES, new ExtensionSolrField(PROP_EXTENSION_ALLOWEDNAMESPACES, null));
        SOLR_FIELDS.put(PROP_EXTENSION_ALLOWEDNAMESPACES_EMPTY,
            new ExtensionSolrField(PROP_EXTENSION_ALLOWEDNAMESPACES_EMPTY, null));
        SOLR_FIELDS.put(Extension.FIELD_ALLOWEDNAMESPACE, SOLR_FIELDS.get(Extension.FIELD_NAMESPACES));
        SOLR_FIELDS.put(Extension.FIELD_ALLOWEDNAMESPACES, SOLR_FIELDS.get(Extension.FIELD_NAMESPACES));
        SOLR_FIELDS.put(Extension.FIELD_REPOSITORIES, new ExtensionSolrField(PROP_VERSION_REPOSITORIES, null));
        SOLR_FIELDS.put(Extension.FIELD_PROPERTIES, new ExtensionSolrField(PROP_EXTENSION_PROPERTIES, null));

        // Rating
        SOLR_FIELDS.put(RatingExtension.FIELD_TOTAL_VOTES, new RatingSolrField(PROP_RATING_TOTALVOTES, "int", null));
        SOLR_FIELDS.put("votes", SOLR_FIELDS.get(PROP_RATING_TOTALVOTES));
        SOLR_FIELDS.put(RatingExtension.FIELD_AVERAGE_VOTE,
            new RatingSolrField(PROP_RATING_AVERAGEVOTE, "float", null));
        SOLR_FIELDS.put("vote", SOLR_FIELDS.get(PROP_RATING_AVERAGEVOTE));

        // Support plans
        SOLR_FIELDS.put(RemoteExtension.FIELD_SUPPORT_PLANS, new ExtensionSolrField(PROP_EXTENSION_SUPPORTPLANS, null));

        // Recommended
        SOLR_FIELDS.put(RemoteExtension.FIELD_RECOMMENDED,
            new ExtensionSolrField(PROP_EXTENSION_RECOMMENDED, SOLR_BOOLEAN, null));

        // Fields not stored
        // Extension.FIELD_REPOSITORY
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(XWikiRepositoryModel.class);

    private static final String REPOSITORY_PROPERTY_SEPARATOR = ";";

    private XWikiRepositoryModel()
    {
        // Utility class, no instantiation.
    }

    public static String toExtensionClassSolrPropertyName(String propertyName)
    {
        return "property." + EXTENSION_CLASSNAME + '.' + propertyName;
    }

    public static String toExtensionClassSolrPropertyName(String propertyName, String type)
    {
        return toExtensionClassSolrPropertyName(propertyName) + '_' + type;
    }

    public static String toExtensionClassSolrOrderPropertyName(String propertyName, String type)
    {
        return toExtensionClassSolrPropertyName(propertyName) + "_sort" + StringUtils.capitalize(type);
    }

    public static String toAverageRatingClassSolrPropertyName(String propertyName)
    {
        return "property." + AVERAGERATING_CLASSNAME + '.' + propertyName;
    }

    public static String toAverageRatingClassSolrPropertyName(String propertyName, String type)
    {
        return toAverageRatingClassSolrPropertyName(propertyName) + '_' + type;
    }

    public static String toAverageRatingClassSolrOrderPropertyName(String propertyName, String type)
    {
        return toAverageRatingClassSolrPropertyName(propertyName) + "_sort" + StringUtils.capitalize(type);
    }

    public static String toSolrField(String restField)
    {
        SolrField field = SOLR_FIELDS.get(restField);

        if (field == null) {
            return null;
        }

        return field.name;
    }

    public static String toSolrOrderField(String restField)
    {
        SolrField field = SOLR_FIELDS.get(restField);

        if (field == null) {
            return null;
        }

        return field.orderName;
    }

    /**
     * @since 8.4
     */
    public static List<ExtensionRepositoryDescriptor> toRepositoryDescriptors(Collection<String> stringRepositories,
        ExtensionFactory factory)
    {
        if (stringRepositories == null) {
            return Collections.emptyList();
        }

        List<ExtensionRepositoryDescriptor> reposiories = new ArrayList<>(stringRepositories.size());

        for (String stringRepository : stringRepositories) {
            try {
                reposiories.add(toRepositoryDescriptor(stringRepository, factory));
            } catch (URISyntaxException e) {
                LOGGER.warn("Failed to parse repository descriptor [{}]. Root cause is [{}]", stringRepository,
                    ExceptionUtils.getRootCauseMessage(e));
            }
        }

        return reposiories;
    }

    /**
     * Parse a repository serialized with {@link #toString(ExtensionRepositoryDescriptor)}.
     * <p>
     * The format is {@code <id>:<type>[;<key>=<value>]*:<uri>} where property keys and values are URL encoded.
     *
     * @since 8.4
     */
    public static ExtensionRepositoryDescriptor toRepositoryDescriptor(String repository, ExtensionFactory factory)
        throws URISyntaxException
    {
        // Separators
        int idIndex = repository.indexOf(':');
        int typeIndex = repository.indexOf(':', idIndex + 1);
        if (idIndex == -1 || typeIndex == -1) {
            throw new URISyntaxException(repository, "The repository must respect the format <id>:<type>:<uri>");
        }

        // Id
        String id = repository.substring(0, idIndex);

        // Type and properties
        String[] typeElements = repository.substring(idIndex + 1, typeIndex).split(REPOSITORY_PROPERTY_SEPARATOR);
        String type = typeElements[0];
        Map<String, String> properties = new HashMap<>();
        for (int i = 1; i < typeElements.length; ++i) {
            String property = typeElements[i];
            int equalIndex = property.indexOf('=');
            if (equalIndex > 0) {
                properties.put(URLDecoder.decode(property.substring(0, equalIndex), StandardCharsets.UTF_8),
                    URLDecoder.decode(property.substring(equalIndex + 1), StandardCharsets.UTF_8));
            }
        }

        // URI
        URI uri = new URI(repository.substring(typeIndex + 1, repository.length()));

        return factory.getExtensionRepositoryDescriptor(id, type, uri, properties);
    }

    /**
     * @since 7.3M1
     */
    public static List<String> toStringList(Collection<ExtensionRepositoryDescriptor> repositories)
    {
        List<String> stringRepositories = new ArrayList<>(repositories.size());

        for (ExtensionRepositoryDescriptor repository : repositories) {
            stringRepositories.add(toString(repository));
        }

        return stringRepositories;
    }

    /**
     * Serialize a repository as {@code <id>:<type>[;<key>=<value>]*:<uri>}.
     * <p>
     * The properties are stored between the type and the URI because the URI can contain almost anything. Keys and
     * values are URL encoded so that they can't contain the separators of the format or the ones of the list xproperty
     * ({@code |}, {@code ,} and space) in which the result is stored.
     *
     * @since 7.3M1
     */
    public static String toString(ExtensionRepositoryDescriptor repository)
    {
        if (repository == null) {
            return null;
        }

        StringBuilder builder = new StringBuilder();

        builder.append(StringUtils.defaultString(repository.getId()));
        builder.append(':');
        builder.append(repository.getType());
        // Sort the properties to get a stable result
        for (Map.Entry<String, String> property : new TreeMap<>(repository.getProperties()).entrySet()) {
            builder.append(REPOSITORY_PROPERTY_SEPARATOR);
            builder.append(URLEncoder.encode(property.getKey(), StandardCharsets.UTF_8));
            builder.append('=');
            builder.append(URLEncoder.encode(StringUtils.defaultString(property.getValue()), StandardCharsets.UTF_8));
        }
        builder.append(':');
        builder.append(repository.getURI().toString());

        return builder.toString();
    }
}
