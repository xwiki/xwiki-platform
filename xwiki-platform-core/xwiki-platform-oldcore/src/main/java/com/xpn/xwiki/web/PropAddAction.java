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

import javax.inject.Named;
import javax.inject.Singleton;
import javax.servlet.http.HttpServletResponse;

import org.xwiki.component.annotation.Component;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.classes.BaseClass;
import com.xpn.xwiki.objects.classes.PropertyClass;
import com.xpn.xwiki.objects.meta.MetaClass;
import com.xpn.xwiki.objects.meta.PropertyMetaClass;
import com.xpn.xwiki.util.Util;

@Component
@Named("propadd")
@Singleton
public class PropAddAction extends XWikiAction
{
    private static final String ALREADY_EXISTS = "action.addClassProperty.error.alreadyExists";

    private static final String INVALID_NAME = "action.addClassProperty.error.invalidName";

    @Override
    protected Class<? extends XWikiForm> getFormClass()
    {
        return PropAddForm.class;
    }

    @Override
    public boolean action(XWikiContext context) throws XWikiException
    {
        // CSRF prevention
        if (!csrfTokenCheck(context)) {
            return false;
        }

        XWiki xwiki = context.getWiki();
        XWikiResponse response = context.getResponse();
        XWikiDocument doc = context.getDoc();

        // We need to clone this document first, since a cached storage would return the same object for the
        // following requests, so concurrent request might get a partially modified object, or worse, if an error
        // occurs during the save, the cached object will not reflect the actual document at all.
        doc = doc.clone();

        // The class editor displays the new property without saving it: the property is saved with the rest of the form.
        boolean save = !"false".equals(context.getRequest().getParameter("save"));
        if (!save && !readUnsavedChanges(doc, context)) {
            return false;
        }

        XWikiForm form = context.getForm();

        String propName = ((PropAddForm) form).getPropName();

        if (!Util.isValidXMLElementName(propName)) {
            writeAjaxErrorResponse(HttpServletResponse.SC_BAD_REQUEST,
                localizePlainOrKey(INVALID_NAME), context);
            return false;
        }

        String propType = ((PropAddForm) form).getPropType();
        BaseClass bclass = doc.getXClass();
        bclass.setName(doc.getFullName());
        if (bclass.get(propName) != null) {
            String localizedMessage = localizePlainOrReturnKey(ALREADY_EXISTS, propName);
            writeAjaxErrorResponse(HttpServletResponse.SC_BAD_REQUEST, localizedMessage, context);
            return false;
        } else {
            MetaClass mclass = xwiki.getMetaclass();
            PropertyMetaClass pmclass = (PropertyMetaClass) mclass.get(propType);
            if (pmclass != null) {
                PropertyClass pclass = (PropertyClass) pmclass.newObject(context);
                pclass.setObject(bclass);
                pclass.setName(propName);
                pclass.setPrettyName(propName);
                bclass.put(propName, pclass);
                if (!save) {
                    // Expose the modified document to the template that displays the property.
                    context.setDoc(doc);
                    context.put("tdoc", doc);
                    return true;
                }
                doc.setAuthorReference(context.getUserReference());
                if (doc.isNew()) {
                    doc.setCreatorReference(context.getUserReference());
                }
                doc.setMetaDataDirty(true);

                String comment = localizePlainOrKey("core.comment.addClassProperty");

                xwiki.saveDocument(doc, comment, true, true, context);
            }
        }
        if (!save) {
            // The type of the property is unknown so there's nothing to display.
            writeAjaxErrorResponse(HttpServletResponse.SC_BAD_REQUEST,
                localizePlainOrReturnKey("core.editors.object.badParameters"), context);
            return false;
        }
        // forward to edit
        String redirect = Utils.getRedirect("edit", "editor=class", context);
        sendRedirect(response, redirect);
        return false;
    }

    /**
     * Applies to the given document the properties that have been added and removed in the class editor but not saved.
     *
     * @return {@code false} if the changes can't be applied, in which case the error response has been sent
     */
    private boolean readUnsavedChanges(XWikiDocument doc, XWikiContext context) throws XWikiException
    {
        EditForm editForm = new EditForm();
        editForm.reset(context.getRequest());
        try {
            doc.readXClassFromForm(editForm, context);
            return true;
        } catch (XWikiException e) {
            String message;
            if (e.getCode() == XWikiException.ERROR_XWIKI_CLASSES_PROPERTY_ALREADY_EXISTS) {
                // Someone else saved a property with the same name in the meantime.
                message = localizePlainOrReturnKey(ALREADY_EXISTS, e.getArgs());
            } else if (e.getCode() == XWikiException.ERROR_XWIKI_CLASSES_FIELD_INVALID) {
                message = localizePlainOrKey(INVALID_NAME);
            } else {
                throw e;
            }
            writeAjaxErrorResponse(HttpServletResponse.SC_BAD_REQUEST, message, context);
            return false;
        }
    }

    @Override
    public String render(XWikiContext context) throws XWikiException
    {
        return "editclass";
    }
}
