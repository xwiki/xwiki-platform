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

import java.util.List;
import java.util.Map;

import javax.inject.Named;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.classes.BaseClass;

@Component
@Named("propupdate")
@Singleton
public class PropUpdateAction extends XWikiAction
{
    private static final String MESSAGE = "message";

    @Override
    protected Class<? extends XWikiForm> getFormClass()
    {
        return EditForm.class;
    }

    public boolean propUpdate(XWikiContext context) throws XWikiException
    {
        XWiki xwiki = context.getWiki();
        XWikiDocument doc = context.getDoc();
        XWikiForm form = context.getForm();

        // We need to clone this document first, since a cached storage would return the same object for the
        // following requests, so concurrent request might get a partially modified object, or worse, if an error
        // occurs during the save, the cached object will not reflect the actual document at all.
        doc = doc.clone();

        Map<String, String> fieldsToRename;
        try {
            fieldsToRename = doc.readXClassFromForm((EditForm) form, context);
        } catch (XWikiException e) {
            if (e.getCode() == XWikiException.ERROR_XWIKI_CLASSES_FIELD_INVALID) {
                context.put(MESSAGE, "propertynamenotcorrect");
                return true;
            } else if (e.getCode() == XWikiException.ERROR_XWIKI_CLASSES_PROPERTY_ALREADY_EXISTS) {
                context.put(MESSAGE, "action.addClassProperty.error.alreadyExists");
                context.put("messageParameters", e.getArgs());
                return true;
            }
            throw e;
        }
        BaseClass bclass = doc.getXClass();
        if (doc.isNew()) {
            doc.setCreator(context.getUser());
        }
        doc.setAuthor(context.getUser());

        String comment = localizePlainOrKey("core.comment.updateClassProperty");

        xwiki.saveDocument(doc, comment, true, true, context);

        // We need to load all documents that use this property and rename it
        if (fieldsToRename.size() > 0) {
            List<String> list = xwiki.getStore()
                .searchDocumentsNames(", BaseObject as obj where obj.name=doc.fullName and obj.className='"
                    + Utils.SQLFilter(bclass.getName()) + "' and doc.fullName <> '" + Utils.SQLFilter(bclass.getName())
                    + "'", context);
            for (String docName : list) {
                XWikiDocument doc2 = xwiki.getDocument(docName, context);
                doc2.renameProperties(bclass.getName(), fieldsToRename);
                xwiki.saveDocument(doc2, localizePlainOrKey("core.comment.updateClassPropertyName"), true, context);
            }
        }

        return false;
    }

    @Override
    public boolean action(XWikiContext context) throws XWikiException
    {
        // CSRF prevention
        if (!csrfTokenCheck(context)) {
            return false;
        }

        try {
            if (propUpdate(context)) {
                return true;
            }
        } catch (XWikiException ex) {
            context.put("exception", ex);
            return true;
        }
        // forward to view
        String redirect = Utils.getRedirect("view", context);
        sendRedirect(context.getResponse(), redirect);
        return false;
    }

    @Override
    public String render(XWikiContext context) throws XWikiException
    {
        return "exception";
    }
}
