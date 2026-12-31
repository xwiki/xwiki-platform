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
package org.xwiki.store.merge.internal;

import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.xwiki.bridge.DocumentModelBridge;
import org.xwiki.component.annotation.Component;
import org.xwiki.diff.Conflict;
import org.xwiki.diff.ConflictDecision;
import org.xwiki.diff.ConflictDecision.DecisionType;
import org.xwiki.diff.DiffManager;
import org.xwiki.diff.MergeException;
import org.xwiki.diff.internal.DefaultConflictDecision;
import org.xwiki.logging.LogQueue;
import org.xwiki.model.EntityType;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.store.merge.MergeConflict;
import org.xwiki.store.merge.MergeConflictDecision;
import org.xwiki.store.merge.MergeConflictDecisionsManager;
import org.xwiki.store.merge.MergeDocumentResult;
import org.xwiki.store.merge.MergeDocumentResult.DocumentPart;
import org.xwiki.store.merge.MergeLocation;
import org.xwiki.store.merge.MergeManager;
import org.xwiki.store.merge.MergeManagerResult;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.AttachmentDiff;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.doc.merge.MergeConfiguration;
import com.xpn.xwiki.doc.merge.MergeConfiguration.ConflictFallbackVersion;
import com.xpn.xwiki.doc.merge.MergeResult;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.objects.BaseObjectReference;
import com.xpn.xwiki.objects.ElementInterface;
import com.xpn.xwiki.objects.ObjectDiff;
import com.xpn.xwiki.objects.PropertyInterface;
import com.xpn.xwiki.objects.classes.BaseClass;

/**
 * Default implementation of the {@link MergeManager}.
 *
 * @version $Id$
 * @since 11.8RC1
 */
@Component
@Singleton
public class DefaultMergeManager implements MergeManager
{
    private static final String ERROR_COLLISION_OBJECT = "Collision found on object [{}]";
    private static final String ERROR_COLLISION_OBJECT_PROPERTY = "Collision found on object property [{}]";
    private static final String ERROR_COLLISION_ATTACHMENT = "Collision found on attachment [{}]";

    private static final String WARNING_OBJECT_REMOVED = "Object [{}] already removed";

    @Inject
    private DiffManager diffManager;

    @Inject
    private MergeConflictDecisionsManager mergeConflictDecisionsManager;

    @Inject
    private Provider<XWikiContext> contextProvider;

    private <T> org.xwiki.diff.MergeConfiguration<T> getDefaultConfiguration(MergeConfiguration configuration)
    {
        EntityReference userReference = configuration.getUserReference();
        DocumentReference concernedDocument = configuration.getConcernedDocument();

        if (userReference != null && concernedDocument != null) {
            List<ConflictDecision> conflictDecisionList =
                getConflictDecisions(configuration.getLocation(), concernedDocument, userReference);
            if (conflictDecisionList != null) {
                return new org.xwiki.diff.MergeConfiguration(conflictDecisionList);
            } else if (configuration.getConflictFallbackVersion() == ConflictFallbackVersion.CURRENT) {
                return new org.xwiki.diff.MergeConfiguration(org.xwiki.diff.MergeConfiguration.Version.CURRENT,
                    Collections.emptyList());
            } else if (configuration.getConflictFallbackVersion() == ConflictFallbackVersion.NEXT) {
                return new org.xwiki.diff.MergeConfiguration(org.xwiki.diff.MergeConfiguration.Version.NEXT,
                    Collections.emptyList());
            }
        }
        return null;
    }

    /**
     * The diff API only relies on the index to know which conflict a decision solves, so only the decisions taken for
     * the merged location must be passed to it.
     */
    private List<ConflictDecision> getConflictDecisions(MergeLocation location, DocumentReference concernedDocument,
        EntityReference userReference)
    {
        List<ConflictDecision> decisions = null;
        // The decisions that don't have a location can only be about the content.
        if (location == null || location.part() == DocumentPart.CONTENT) {
            decisions = this.mergeConflictDecisionsManager.getConflictDecisionList(concernedDocument, userReference);
        }
        if (location != null) {
            List<ConflictDecision> locatedDecisions = new ArrayList<>();
            for (MergeConflictDecision decision : this.mergeConflictDecisionsManager
                .getMergeConflictDecisions(concernedDocument, userReference)) {
                if (location.equals(decision.conflict().getLocation())) {
                    decision.conflict().getDetail()
                        .ifPresent(detail -> locatedDecisions.add(toConflictDecision(detail, decision)));
                }
            }
            if (!locatedDecisions.isEmpty()) {
                decisions = locatedDecisions;
            }
        }
        return decisions;
    }

    private ConflictDecision toConflictDecision(Conflict<?> conflict, MergeConflictDecision decision)
    {
        ConflictDecision result = new DefaultConflictDecision(conflict);
        result.setType(decision.type());
        if (decision.custom() != null && !decision.custom().isEmpty()) {
            result.setCustom(decision.custom());
        }
        return result;
    }

    /**
     * @return the version to use for everything found at the given location, or {@code null} if it wasn't decided
     */
    private DecisionType getDecision(MergeLocation location, MergeConfiguration configuration)
    {
        if (location == null || configuration.getUserReference() == null
            || configuration.getConcernedDocument() == null) {
            return null;
        }
        return this.mergeConflictDecisionsManager
            .getMergeConflictDecisions(configuration.getConcernedDocument(), configuration.getUserReference()).stream()
            .filter(decision -> decision.conflict().getDetail().isEmpty()
                && location.equals(decision.conflict().getLocation()))
            .map(MergeConflictDecision::type)
            .filter(type -> type == DecisionType.PREVIOUS || type == DecisionType.CURRENT || type == DecisionType.NEXT)
            .findFirst().orElse(null);
    }

    private <E> void addMergeConflicts(MergeManagerResult<?, ?> mergeResult, List<Conflict<E>> conflicts,
        MergeConflict.Type type, MergeConfiguration configuration)
    {
        MergeLocation location = configuration.getLocation();
        if (location != null) {
            mergeResult.addMergeConflicts(
                conflicts.stream().map(conflict -> new MergeConflict<>(location, type, conflict)).toList());
        }
    }

    private void cleanDecisionList(MergeConfiguration configuration)
    {
        EntityReference userReference = configuration.getUserReference();
        DocumentReference concernedDocument = configuration.getConcernedDocument();

        if (userReference != null && concernedDocument != null) {
            this.mergeConflictDecisionsManager.removeConflictDecisionList(concernedDocument, userReference);
        }
    }

    @Override
    public MergeManagerResult<String, String> mergeLines(String previousStr, String newStr, String currentStr,
        MergeConfiguration configuration)
    {
        MergeManagerResult<String, String> mergeResult = new MergeManagerResult<>();
        try {
            org.xwiki.diff.MergeResult<String> result =
                this.diffManager.merge(toLines(previousStr), toLines(newStr), toLines(currentStr),
                    getDefaultConfiguration(configuration));

            mergeResult.getLog().addAll(result.getLog());
            mergeResult.addConflicts(result.getConflicts());
            addMergeConflicts(mergeResult, result.getConflicts(), MergeConflict.Type.LINES, configuration);
            String resultStr = fromLines(result.getMerged());
            mergeResult.setMergeResult(resultStr);
            mergeResult.setModified(!resultStr.equals(currentStr));
        } catch (MergeException e) {
            mergeResult.getLog().error("Failed to execute merge lines", e);
        }

        return mergeResult;
    }

    /**
     * Merge an Object. Use Object#equals to find conflicts.
     *
     * @param previousObject previous version of the object
     * @param newObject new version of the object
     * @param currentObject current version of the object
     * @param <T> the type of the objects to merge
     * @return the merged object or the provided current object if the merge fail
     */
    @Override
    public <T> MergeManagerResult<T, T> mergeObject(T previousObject, T newObject, T currentObject,
        MergeConfiguration configuration)
    {
        MergeManagerResult<T, T> mergeResult = new MergeManagerResult<>();
        if (ObjectUtils.notEqual(previousObject, newObject)) {
            if (ObjectUtils.equals(previousObject, currentObject)) {
                mergeResult.setMergeResult(newObject);
                mergeResult.setModified(true);
            } else if (ObjectUtils.equals(newObject, currentObject)) {
                mergeResult.setMergeResult(currentObject);
            } else {
                // the three objects are different: unless the user decided which one to use, we record a conflict and
                // fallback based on the configuration.
                DecisionType decision = getDecision(configuration.getLocation(), configuration);
                if (decision != null) {
                    T decided = selectVersion(decision, previousObject, currentObject, newObject);
                    mergeResult.setMergeResult(decided);
                    mergeResult.setModified(ObjectUtils.notEqual(decided, currentObject));
                    return mergeResult;
                }
                if (configuration.getLocation() != null) {
                    mergeResult.addMergeConflicts(
                        List.of(new MergeConflict<>(configuration.getLocation(), MergeConflict.Type.VALUE)));
                }
                if (configuration.getConflictFallbackVersion() == ConflictFallbackVersion.CURRENT) {
                    mergeResult.setMergeResult(currentObject);
                } else if (configuration.getConflictFallbackVersion() == ConflictFallbackVersion.NEXT) {
                    mergeResult.setMergeResult(newObject);
                    mergeResult.setModified(true);
                }
                mergeResult.getLog()
                    .error("Failed to merge objects: previous=[{}] new=[{}] current=[{}]", previousObject,
                        newObject, currentObject);
            }
        } else {
            mergeResult.setMergeResult(currentObject);
        }

        return mergeResult;
    }

    private <T> T selectVersion(DecisionType decision, T previousVersion, T currentVersion, T nextVersion)
    {
        return switch (decision) {
            case PREVIOUS -> previousVersion;
            case NEXT -> nextVersion;
            default -> currentVersion;
        };
    }

    /**
     * Merge String at characters level.
     *
     * @param previousStr previous version of the string
     * @param newStr new version of the string
     * @param currentStr current version of the string
     * @return the merged string or the provided current string if the merge fail
     */
    @Override
    public MergeManagerResult<String, Character> mergeCharacters(String previousStr, String newStr, String currentStr,
        MergeConfiguration configuration)
    {
        MergeManagerResult<String, Character> mergeResult = new MergeManagerResult<>();
        if (currentStr == null && newStr == null) {
            mergeResult.setMergeResult(null);
        } else {
            try {
                org.xwiki.diff.MergeResult<Character> result =
                    this.diffManager.merge(toCharacters(previousStr), toCharacters(newStr), toCharacters(currentStr),
                        getDefaultConfiguration(configuration));

                mergeResult.getLog().addAll(result.getLog());
                mergeResult.addConflicts(result.getConflicts());
                String resultStr = fromCharacters(result.getMerged());
                mergeResult.setMergeResult(resultStr);
                mergeResult.setModified(!resultStr.equals(currentStr));
            } catch (MergeException e) {
                mergeResult.getLog().error("Failed to execute merge characters", e);
            }
        }
        return mergeResult;
    }

    @Override
    public <T> MergeManagerResult<List<T>, T> mergeList(List<T> commonAncestor, List<T> next, List<T> current,
        MergeConfiguration configuration)
    {
        MergeManagerResult<List<T>, T> mergeResult = new MergeManagerResult<>();
        try {
            org.xwiki.diff.MergeResult<T> result = this.diffManager.merge(commonAncestor, next, current,
                getDefaultConfiguration(configuration));
            mergeResult.getLog().addAll(result.getLog());
            mergeResult.addConflicts(result.getConflicts());
            addMergeConflicts(mergeResult, result.getConflicts(), MergeConflict.Type.ITEMS, configuration);
            mergeResult.setMergeResult(result.getMerged());
            mergeResult.setModified(!result.getMerged().equals(current));
        } catch (MergeException e) {
            mergeResult.getLog().error("Failed to execute merge lists", e);
        }

        return mergeResult;
    }

    @Override
    public MergeDocumentResult mergeDocument(DocumentModelBridge previousDocument,
        DocumentModelBridge newDocument, DocumentModelBridge currentDocument, MergeConfiguration configuration)
    {
        MergeDocumentResult mergeResult = new MergeDocumentResult(currentDocument, previousDocument, newDocument);
        
        if (previousDocument instanceof XWikiDocument previousDoc
            && newDocument instanceof XWikiDocument newDoc
            && currentDocument instanceof XWikiDocument currentDoc) {

            XWikiDocument mergedDocument;

            // if the configuration allows to modify the document, we directly use the current doc for the merge
            if (configuration.isProvidedVersionsModifiables()) {
                mergedDocument = currentDoc;
            // else we clone it.
            } else {
                mergedDocument = currentDoc.clone();
            }
            mergeResult.setMergeResult(mergedDocument);
            
            XWikiContext context = this.contextProvider.get();
            
            configuration.setConcernedDocument(currentDoc.getDocumentReferenceWithLocale());
            configuration.setUserReference(context.getUserReference());

            // Title
            // We don't want to merge titles as Strings, since they are often scripts.
            // So better to merge them as objects.
            MergeManagerResult<String, String> titleMergeResult = this.mergeObject(previousDocument.getTitle(),
                newDocument.getTitle(), currentDocument.getTitle(),
                configuration.at(new MergeLocation(DocumentPart.TITLE)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.TITLE, titleMergeResult);
            mergedDocument.setTitle(titleMergeResult.getMergeResult());

            // Content
            MergeManagerResult<String, String> contentMergeResult = this.mergeLines(previousDocument.getContent(),
                newDocument.getContent(), currentDocument.getContent(),
                configuration.at(new MergeLocation(DocumentPart.CONTENT)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.CONTENT, contentMergeResult);
            mergedDocument.setContent(contentMergeResult.getMergeResult());

            // Syntax
            MergeManagerResult<Syntax, Syntax> syntaxMergeResult = this.mergeObject(previousDocument.getSyntax(),
                newDocument.getSyntax(), currentDocument.getSyntax(),
                configuration.at(new MergeLocation(DocumentPart.SYNTAX)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.SYNTAX, syntaxMergeResult);
            mergedDocument.setSyntax(syntaxMergeResult.getMergeResult());

            // Default locale
            MergeManagerResult<Locale, Locale> localeMergeResult = this.mergeObject(previousDoc.getDefaultLocale(),
                newDoc.getDefaultLocale(), currentDoc.getDefaultLocale(),
                configuration.at(new MergeLocation(DocumentPart.DEFAULT_LOCALE)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.DEFAULT_LOCALE, localeMergeResult);
            mergedDocument.setDefaultLocale(localeMergeResult.getMergeResult());

            // Parent
            MergeManagerResult<EntityReference, EntityReference> parentReferenceMergeResult =
                this.mergeObject(previousDoc.getRelativeParentReference(), newDoc.getRelativeParentReference(),
                    currentDoc.getRelativeParentReference(),
                configuration.at(new MergeLocation(DocumentPart.PARENT_REFERENCE)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.PARENT_REFERENCE, parentReferenceMergeResult);
            mergedDocument.setParentReference(parentReferenceMergeResult.getMergeResult());

            // DefaultTemplate
            MergeManagerResult<String, String> templateMergeResult = this.mergeObject(previousDoc.getDefaultTemplate(),
                newDoc.getDefaultTemplate(), currentDoc.getDefaultTemplate(),
                configuration.at(new MergeLocation(DocumentPart.DEFAULT_TEMPLATE)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.DEFAULT_TEMPLATE, templateMergeResult);
            mergedDocument.setDefaultTemplate(templateMergeResult.getMergeResult());

            // Hidden
            MergeManagerResult<Boolean, Boolean> hiddenPropertyMergeResult =
                this.mergeObject(previousDoc.isHidden(), newDoc.isHidden(), currentDoc.isHidden(),
                configuration.at(new MergeLocation(DocumentPart.HIDDEN)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.HIDDEN, hiddenPropertyMergeResult);
            mergedDocument.setHidden(hiddenPropertyMergeResult.getMergeResult());

            // Enforce required rights
            MergeManagerResult<Boolean, Boolean> enforceRequiredRightsMergeResult =
                this.mergeObject(previousDoc.isEnforceRequiredRights(), newDoc.isEnforceRequiredRights(),
                    currentDoc.isEnforceRequiredRights(),
                configuration.at(new MergeLocation(DocumentPart.ENFORCE_REQUIRED_RIGHTS)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.ENFORCE_REQUIRED_RIGHTS,
                enforceRequiredRightsMergeResult);
            mergedDocument.setEnforceRequiredRights(enforceRequiredRightsMergeResult.getMergeResult());

            // CustomClass
            MergeManagerResult<String, String> customClassMergeResult = this.mergeLines(previousDoc.getCustomClass(),
                newDoc.getCustomClass(), currentDoc.getCustomClass(),
                configuration.at(new MergeLocation(DocumentPart.CUSTOM_CLASS)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.CUSTOM_CLASS, customClassMergeResult);
            mergedDocument.setCustomClass(customClassMergeResult.getMergeResult());

            // ValidationScript
            MergeManagerResult<String, String> validationScriptMergeResult =
                this.mergeLines(previousDoc.getValidationScript(),
                newDoc.getValidationScript(), currentDoc.getValidationScript(),
                configuration.at(new MergeLocation(DocumentPart.VALIDATION_SCRIPT)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.VALIDATION_SCRIPT, validationScriptMergeResult);
            mergedDocument.setValidationScript(validationScriptMergeResult.getMergeResult());

            // Objects
            MergeManagerResult<Map<DocumentReference, List<BaseObject>>, BaseObject> objectMergeManagerResult =
                mergeXObjects(previousDoc, mergedDocument, newDoc, configuration);
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.XOBJECTS, objectMergeManagerResult);

            // Class
            MergeManagerResult<ElementInterface, Object> classMergeManagerResult =
                mergeXClass(previousDoc, mergedDocument, newDoc,
                configuration.at(new MergeLocation(DocumentPart.XCLASS)));
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.XCLASS, classMergeManagerResult);

            // Attachments
            MergeManagerResult<List<XWikiAttachment>, XWikiAttachment> attachmentMergeManagerResult =
                mergeAttachments(previousDoc, mergedDocument, newDoc, configuration);
            mergeResult.putMergeResult(MergeDocumentResult.DocumentPart.ATTACHMENTS, attachmentMergeManagerResult);
        } else {
            mergeResult.setMergeResult(currentDocument);
            mergeResult.getLog().error("Cannot merge documents that are not of XWikiDocument class.");
        }

        // Ensure that the decisions won't be reused at the next merge.
        this.cleanDecisionList(configuration);
        return mergeResult;
    }

    private MergeManagerResult<ElementInterface, Object> mergeXClass(XWikiDocument previousDoc,
        XWikiDocument mergedDocument, XWikiDocument newDoc, MergeConfiguration configuration)
    {
        XWikiContext context = this.contextProvider.get();
        BaseClass classResult = mergedDocument.getXClass();
        BaseClass previousClass = previousDoc.getXClass();
        BaseClass newClass = newDoc.getXClass();
        return classResult.merge(previousClass, newClass, configuration, context);
    }

    private MergeManagerResult<Map<DocumentReference, List<BaseObject>>, BaseObject> mergeXObjects(
        XWikiDocument previousDoc, XWikiDocument mergedDocument, XWikiDocument newDoc, MergeConfiguration configuration)
    {
        XWikiContext context = this.contextProvider.get();

        MergeManagerResult<Map<DocumentReference, List<BaseObject>>, BaseObject> objectMergeResult =
            new MergeManagerResult<>();
        objectMergeResult.setMergeResult(mergedDocument.getXObjects());

        XObjectsMerge merge = new XObjectsMerge(previousDoc, mergedDocument, newDoc, configuration, objectMergeResult);
        for (List<ObjectDiff> objectDiffs : mergedDocument.getObjectDiff(previousDoc, newDoc, context)) {
            for (ObjectDiff diff : objectDiffs) {
                // Once a conflict occurred on the whole object there is nothing more to merge in it.
                if (!mergeXObject(diff, merge, context)) {
                    break;
                }
            }
        }

        return objectMergeResult;
    }

    /**
     * Groups the information needed to merge each object.
     */
    private record XObjectsMerge(XWikiDocument previousDoc, XWikiDocument mergedDoc, XWikiDocument newDoc,
        MergeConfiguration configuration,
        MergeManagerResult<Map<DocumentReference, List<BaseObject>>, BaseObject> result)
    {
        MergeLocation getLocation(ObjectDiff diff, boolean property)
        {
            EntityReference reference = new BaseObjectReference(diff.getXClassReference(), diff.getNumber(),
                this.mergedDoc.getDocumentReference());
            if (property) {
                reference = new EntityReference(diff.getPropName(), EntityType.OBJECT_PROPERTY, reference);
            }
            return new MergeLocation(DocumentPart.XOBJECTS, reference);
        }
    }

    /**
     * @return {@code false} if the whole object is in conflict
     */
    private boolean mergeXObject(ObjectDiff diff, XObjectsMerge merge, XWikiContext context)
    {
        BaseObject objectResult = merge.mergedDoc().getXObject(diff.getXClassReference(), diff.getNumber());
        BaseObject previousObject = merge.previousDoc().getXObject(diff.getXClassReference(), diff.getNumber());
        BaseObject newObject = merge.newDoc().getXObject(diff.getXClassReference(), diff.getNumber());

        boolean conflicting = false;
        if (diff.getAction().equals(ObjectDiff.ACTION_OBJECTADDED)) {
            conflicting = !mergeAddedXObject(objectResult, newObject, merge);
        } else if (diff.getAction().equals(ObjectDiff.ACTION_OBJECTREMOVED)) {
            conflicting = !mergeRemovedXObject(objectResult, previousObject, merge);
        } else if (previousObject != null && newObject != null) {
            // When the object was explicitly removed from the DB, it's a conflict.
            conflicting = objectResult == null;
            if (!conflicting) {
                mergeXObjectProperty(diff, objectResult, previousObject, newObject, merge, context);
            }
        }

        if (conflicting) {
            // We don't remove any object as fallback.
            DecisionType version = resolveConflict(merge, merge.getLocation(diff, false), newObject != null,
                ERROR_COLLISION_OBJECT);
            setXObject(selectVersion(version, previousObject, objectResult, newObject), objectResult, merge);
        }
        return !conflicting;
    }

    /**
     * @return {@code false} in case of conflict
     */
    private boolean mergeAddedXObject(BaseObject objectResult, BaseObject newObject, XObjectsMerge merge)
    {
        if (objectResult == null) {
            merge.mergedDoc().setXObject(newObject.getNumber(), newObject.clone());
            merge.result().setModified(true);
        } else if (objectResult.equals(newObject)) {
            // Already added, lets assume the user is prescient
            merge.result().getLog().warn("Object [{}] already added", objectResult.getReference());
        } else {
            // collision between DB and new: object to add but already exists in the DB and not the same
            return false;
        }
        return true;
    }

    /**
     * @return {@code false} in case of conflict
     */
    private boolean mergeRemovedXObject(BaseObject objectResult, BaseObject previousObject, XObjectsMerge merge)
    {
        if (objectResult == null) {
            // Already removed from DB, lets assume the user is prescient
            merge.result().getLog().warn(WARNING_OBJECT_REMOVED, previousObject.getReference());
        } else if (objectResult.equals(previousObject)) {
            merge.mergedDoc().removeXObject(objectResult);
            merge.result().setModified(true);
        } else {
            // collision between DB and new: object to remove but not the same as previous version
            return false;
        }
        return true;
    }

    private void setXObject(BaseObject decidedObject, BaseObject objectResult, XObjectsMerge merge)
    {
        if (decidedObject != objectResult) {
            if (decidedObject == null) {
                merge.mergedDoc().removeXObject(objectResult);
            } else {
                merge.mergedDoc().setXObject(decidedObject.getNumber(), decidedObject.clone());
            }
            merge.result().setModified(true);
        }
    }

    /**
     * @return the version decided by the user if any, otherwise the conflict is recorded and the fallback version is
     *         returned
     */
    private DecisionType resolveConflict(XObjectsMerge merge, MergeLocation location, boolean allowNextAsFallback,
        String message)
    {
        DecisionType decision = getDecision(location, merge.configuration());
        if (decision == null) {
            merge.result().getLog().error(message, location.reference());
            merge.result().addMergeConflicts(List.of(new MergeConflict<>(location, MergeConflict.Type.ENTITY)));
            decision = allowNextAsFallback
                && merge.configuration().getConflictFallbackVersion() == ConflictFallbackVersion.NEXT
                    ? DecisionType.NEXT : DecisionType.CURRENT;
        }
        return decision;
    }

    private void mergeXObjectProperty(ObjectDiff diff, BaseObject objectResult, BaseObject previousObject,
        BaseObject newObject, XObjectsMerge merge, XWikiContext context)
    {
        PropertyInterface propertyResult = objectResult.getField(diff.getPropName());
        PropertyInterface previousProperty = previousObject.getField(diff.getPropName());
        PropertyInterface newProperty = newObject.getField(diff.getPropName());

        boolean conflicting = false;
        if (diff.getAction().equals(ObjectDiff.ACTION_PROPERTYADDED)) {
            conflicting = !mergeAddedXObjectProperty(diff, objectResult, newProperty, merge);
        } else if (diff.getAction().equals(ObjectDiff.ACTION_PROPERTYREMOVED)) {
            conflicting = !mergeRemovedXObjectProperty(diff, objectResult, previousProperty, merge);
        } else if (diff.getAction().equals(ObjectDiff.ACTION_PROPERTYCHANGED)) {
            mergeChangedXObjectProperty(diff, objectResult, previousProperty, newProperty, merge, context);
        }

        if (conflicting) {
            // We don't remove any property as fallback.
            DecisionType version = resolveConflict(merge, merge.getLocation(diff, true), newProperty != null,
                ERROR_COLLISION_OBJECT_PROPERTY);
            PropertyInterface decidedProperty = selectVersion(version, previousProperty, propertyResult, newProperty);
            if (decidedProperty != propertyResult) {
                setXObjectProperty(diff, decidedProperty, objectResult, merge);
            }
        }
    }

    /**
     * @return {@code false} in case of conflict
     */
    private boolean mergeAddedXObjectProperty(ObjectDiff diff, BaseObject objectResult, PropertyInterface newProperty,
        XObjectsMerge merge)
    {
        PropertyInterface propertyResult = objectResult.getField(diff.getPropName());
        if (propertyResult == null) {
            setXObjectProperty(diff, newProperty, objectResult, merge);
        } else if (propertyResult.equals(newProperty)) {
            // Already added, lets assume the user is prescient
            merge.result().getLog().warn("Object property [{}] already added", propertyResult.getReference());
        } else {
            // collision between DB and new: property to add but already exists in the DB and not the same
            return false;
        }
        return true;
    }

    /**
     * @return {@code false} in case of conflict
     */
    private boolean mergeRemovedXObjectProperty(ObjectDiff diff, BaseObject objectResult,
        PropertyInterface previousProperty, XObjectsMerge merge)
    {
        PropertyInterface propertyResult = objectResult.getField(diff.getPropName());
        if (propertyResult == null) {
            // Already removed from DB, lets assume the user is prescient
            merge.result().getLog().warn("Object property [{}] already removed", previousProperty.getReference());
        } else if (propertyResult.equals(previousProperty)) {
            setXObjectProperty(diff, null, objectResult, merge);
        } else {
            // collision between DB and new: supposed to be removed but the DB version is not the same as the previous
            // version
            return false;
        }
        return true;
    }

    private void mergeChangedXObjectProperty(ObjectDiff diff, BaseObject objectResult,
        PropertyInterface previousProperty, PropertyInterface newProperty, XObjectsMerge merge, XWikiContext context)
    {
        LogQueue log = merge.result().getLog();
        PropertyInterface propertyResult = objectResult.getField(diff.getPropName());
        if (propertyResult == null) {
            // collision between DB and new: property to modify but does not exist in DB
            // Lets assume it's a mistake to fix
            log.warn("Property [{}] does not exist", newProperty.getReference());
            setXObjectProperty(diff, newProperty, objectResult, merge);
        } else if (propertyResult.equals(previousProperty)) {
            setXObjectProperty(diff, newProperty, objectResult, merge);
        } else {
            // Try to apply a 3 ways merge on the property
            MergeManagerResult<ElementInterface, Object> propertyManagerResult = propertyResult.merge(
                previousProperty, newProperty, merge.configuration().at(merge.getLocation(diff, true)), context);
            log.addAll(propertyManagerResult.getLog());
            merge.result().addMergeConflicts(propertyManagerResult.getMergeConflicts());
            if (propertyManagerResult.isModified()) {
                setXObjectProperty(diff, (PropertyInterface) propertyManagerResult.getMergeResult(), objectResult,
                    merge);
            }
        }
    }

    private void setXObjectProperty(ObjectDiff diff, PropertyInterface property, BaseObject objectResult,
        XObjectsMerge merge)
    {
        if (property == null) {
            objectResult.removeField(diff.getPropName());
        } else {
            objectResult.safeput(diff.getPropName(), property);
        }
        merge.result().setModified(true);
    }

    private MergeManagerResult<List<XWikiAttachment>, XWikiAttachment> mergeAttachments(XWikiDocument previousDoc,
         XWikiDocument mergedDocument, XWikiDocument newDoc, MergeConfiguration configuration)
    {
        XWikiContext context = this.contextProvider.get();
        MergeResult attachmentMergeResult = new MergeResult();
        List<AttachmentDiff> attachmentsDiff =
            previousDoc.getAttachmentDiff(previousDoc, newDoc, context);
        if (!attachmentsDiff.isEmpty()) {
            // Apply deleted attachment diff on result (new attachment has already been saved)
            for (AttachmentDiff diff : attachmentsDiff) {
                XWikiAttachment previousAttachment = diff.getOrigAttachment();
                XWikiAttachment nextAttachment = diff.getNewAttachment();
                XWikiAttachment attachment = mergedDocument.getAttachment(diff.getFileName());

                switch (diff.getType()) {
                    case DELETE:
                        if (attachment != null) {
                            try {
                                if (attachment.equalsData(previousAttachment, context)) {
                                    mergedDocument.removeAttachment(attachment);
                                    attachmentMergeResult.setModified(true);
                                } else {
                                    // collision between DB and new: attachment modified by user
                                    // TODO: manage properly conflicts
                                    attachmentMergeResult.getLog().error(ERROR_COLLISION_ATTACHMENT,
                                        attachment.getReference());
                                }
                            } catch (XWikiException e) {
                                attachmentMergeResult.getLog()
                                    .error("Failed to compare attachments with reference [{}]",
                                        attachment.getReference());
                            }
                        } else {
                            // Already removed from DB, lets assume the user is prescient
                            attachmentMergeResult.getLog().warn("Attachment [{}] already removed",
                                previousAttachment.getReference());
                        }
                        break;
                    case INSERT:
                        if (attachment != null) {
                            try {
                                if (!attachment.equalsData(nextAttachment, context)) {
                                    // collision between DB and new: attachment to add but a different one already
                                    // exists in the DB
                                    // TODO: manage conflict properly
                                    attachmentMergeResult.getLog().error(ERROR_COLLISION_ATTACHMENT,
                                        attachment.getReference());
                                } else {
                                    // Already added to the DB, lets assume the user is prescient
                                    attachmentMergeResult.getLog().warn("Attachment [{}] already added",
                                        nextAttachment.getReference());
                                }
                            } catch (XWikiException e) {
                                attachmentMergeResult.getLog().error("Failed to compare attachments with reference "
                                    + "[{}]", attachment.getReference());
                            }
                        } else {
                            mergedDocument.addAttachment(nextAttachment);
                            attachmentMergeResult.setModified(true);
                        }
                        break;
                    case CHANGE:
                        if (attachment != null) {
                            attachment.merge(previousAttachment, nextAttachment, configuration, context,
                                attachmentMergeResult);
                        } else {
                            // collision between DB and new: attachment modified but does not exist in the DB
                            // TODO: manage conflict properly
                            attachmentMergeResult.getLog().error(ERROR_COLLISION_ATTACHMENT,
                                previousAttachment.getReference());
                            if (configuration.getConflictFallbackVersion() == ConflictFallbackVersion.NEXT) {
                                mergedDocument.addAttachment(nextAttachment);
                                attachmentMergeResult.setModified(true);
                            }
                        }
                        break;
                    default:
                        break;
                }
            }
        }
        MergeManagerResult<List<XWikiAttachment>, XWikiAttachment> attachmentMergeManagerResult =
            new MergeManagerResult<>();
        attachmentMergeManagerResult.setMergeResult(mergedDocument.getAttachmentList());
        attachmentMergeManagerResult.getLog().addAll(attachmentMergeResult.getLog());
        attachmentMergeManagerResult.setModified(attachmentMergeResult.isModified());

        return attachmentMergeManagerResult;
    }

    /**
     * @param lines the lines
     * @return the multilines text
     */
    private static String fromLines(List<String> lines)
    {
        return StringUtils.join(lines, '\n');
    }

    /**
     * @param str the multilines text
     * @return the lines
     */
    private static List<String> toLines(String str)
    {
        List<String> result;
        try {
            result = IOUtils.readLines(new StringReader(str));

            // Handle special case where the string ends with a new line
            if (str.endsWith("\n") || str.endsWith("\r") || str.endsWith("\r\n")) {
                result.add("");
            }

        } catch (UncheckedIOException e) {
            // Should never happen
            result = null;
        }
        return result;
    }

    /**
     * @param characters the characters
     * @return the single line text
     */
    private static String fromCharacters(List<Character> characters)
    {
        return StringUtils.join(characters, null);
    }

    /**
     * @param str the single line text
     * @return the lines
     */
    private static List<Character> toCharacters(String str)
    {
        List<Character> characters;

        if (str != null) {
            characters = new ArrayList<>(str.length());

            for (char c : str.toCharArray()) {
                characters.add(c);
            }
        } else {
            characters = Collections.emptyList();
        }

        return characters;
    }
}
