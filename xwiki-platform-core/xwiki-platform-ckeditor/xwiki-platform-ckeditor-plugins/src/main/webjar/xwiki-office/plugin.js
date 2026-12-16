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
(function() {
  'use strict';
  var $ = jQuery;

  // Declare the configuration namespace.
  CKEDITOR.config['xwiki-office'] = CKEDITOR.config['xwiki-office'] || {
    __namespace: true
  };

  CKEDITOR.plugins.add('xwiki-office', {
    requires: 'uploadwidget,notification,xwiki-localization,xwiki-macro,xwiki-dialog',

    init : function(editor) {
      // Fill missing configuration with default values.
      editor.config['xwiki-office'] = $.extend({
        enabled: false
      }, editor.config['xwiki-office']);

      this.initOfficeImporter(editor);

      if (editor.config.applyPasteFilterAfterPasteFromWord) {
        this.applyPasteFilterAfterPasteFromWord(editor);
      }
    },

    afterInit: function(editor) {
      if (editor.config.applyPasteFilterAfterPasteFromWord) {
        const triggerAfterPasteFromWord = filteredWordContent => {
          const data = {dataValue: filteredWordContent};
          // This will apply the XWiki paste filter to the filtered content. See below.
          editor.fire('afterPasteFromWord', data);
          return data.dataValue;
        };

        // Make sure the XWiki paste filter is also applied when pasting from LibreOffice and Google Docs.
        // See XWIKI-22750: Styles are not filtered anymore when pasting from LibreOffice
        // The problem is that the LibreOffice and Google Docs paste filters are loaded and registered on demand, when
        // the user pastes content from these tools, so we need to overwrite them when the paste event is triggered.
        const targetPasteFilters = {'gdocs': false, 'libreoffice': false};
        editor.on('paste', function(event) {
          Object.keys(targetPasteFilters)
            // Overwrite the target filters that have been loaded and are not already overwritten.
            .filter(filterName => !targetPasteFilters[filterName] && CKEDITOR.pasteFilters?.[filterName])
            .forEach(filterName => {
              targetPasteFilters[filterName] = CKEDITOR.pasteFilters[filterName];
              // Overwrite the target paste filter to trigger the 'afterPasteFromWord' event.
              CKEDITOR.pasteFilters[filterName] = function(...args) {
                const result = targetPasteFilters[filterName].apply(this, args);
                return triggerAfterPasteFromWord(result);
              };
            });
        // Our paste listener needs to be called before the pastetools one (which uses priority 3).
        }, this, null, 2);
      }
    },

    // The paste filter is not applied by default for content pasted from Word.
    // https://dev.ckeditor.com/ticket/13093
    // https://stackoverflow.com/questions/45501341/ckeditor-pastefromword-ignores-pastefilter
    applyPasteFilterAfterPasteFromWord: function(editor) {
      editor.on('afterPasteFromWord', function(event) {
        var filter = editor.pasteFilter;
        if (!filter) {
          return;
        }
        var fragment = CKEDITOR.htmlParser.fragment.fromHtml(event.data.dataValue),
          writer = new CKEDITOR.htmlParser.basicWriter();
        filter.applyTo(fragment);
        fragment.writeHtml(writer);
        event.data.dataValue = writer.getHtml();
      });
    },

    initOfficeImporter: function(editor) {
      var thisPlugin = this;
      var officeConfig = editor.config['xwiki-office'];

      editor.ui.addButton('officeImporter', {
        label: editor.localization.get('xwiki-office.importer.title'),
        icon: 'pastefromword',
        command: 'officeImporter',
        toolbar: 'insert,50'
      });

      editor.addCommand('officeImporter', {
        async: true,
        contextSensitive: false,
        startDisabled: !officeConfig.enabled,
        exec: function(editor) {
          var command = this;
          function afterExec() {
            editor.fire('afterCommandExec', {name: command.name, command: command});
          }
          require(['xwiki-wysiwyg-office-importer'], function(officeImporter) {
            officeImporter.selectFile(thisPlugin.getImportTarget(editor)).done(function(formData) {
              thisPlugin.importOfficeFile(editor, formData);
            }).always(afterExec);
          }, function() {
            editor.showNotification(editor.localization.get('xwiki-office.importer.fail'), 'warning');
            afterExec();
          });
        }
      });

      CKEDITOR.fileTools.addUploadWidget(editor, 'uploadOfficeFile', {
        onUploaded: function(upload) {
          var notification = editor.showNotification(editor.localization.get('xwiki-office.importer.inProgress'),
            'progress');
          var widget = this;
          function onFail() {
            notification.update({
              message: editor.localization.get('xwiki-office.importer.fail'),
              type: 'warning'
            });
            editor.widgets.del(widget);
          }
          require(['xwiki-wysiwyg-office-importer'], function(officeImporter) {
            // No output syntax: CKEditor edits the annotated XHTML the importer page returns by default.
            officeImporter.importFile({
              ...thisPlugin.getImportTarget(editor),
              fileName: upload.fileName,
              filterStyles: upload.file.filterStyles,
              useOfficeViewer: upload.file.useOfficeViewer
            }).done(function(html) {
              widget.replaceWith(html);
              notification.update({
                message: editor.localization.get('xwiki-office.importer.done'),
                type: 'success'
              });
            }).fail(onFail);
          }, onFail);
        }
      });
    },

    getImportTarget: function(editor) {
      const documentReference = editor.config.sourceDocument.documentReference;
      // A copy, because the source document reference is shared with the other plugins.
      return {
        documentReference: new XWiki.EntityReference(documentReference.name, documentReference.type,
          documentReference.parent, editor.getContentLocale())
      };
    },

    importOfficeFile: function(editor, formData) {
      var fileTools = CKEDITOR.fileTools;
      var uploadURL = fileTools.getUploadUrl(editor.config);
      if (!uploadURL) {
        editor.showNotification(editor.localization.get('xwiki-office.importer.noUploadURL'), 'warning');
        return;
      }
      var file = formData.files[0];
      // Save the rest of the import parameters on the file to be used later.
      file.filterStyles = formData.filterStyles;
      file.useOfficeViewer = formData.useOfficeViewer;
      var loader = editor.uploadRepository.create(file);
      var placeholder = editor.document.createElement('div');
      placeholder.appendText(editor.localization.get('xwiki-office.importer.inProgress'));
      fileTools.markElement(placeholder, 'uploadOfficeFile', loader.id);
      fileTools.bindNotifications(editor, loader);
      editor.insertElement(placeholder);
      editor.widgets.initOn(placeholder);
      loader.upload(uploadURL);
    }
  });
})();
