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
define('xwiki-wysiwyg-office-importer-translation-keys', {
  prefix: 'wysiwyg.officeImporter.',
  keys: [
    'title',
    'import',
    'failedToLoadForm'
  ]
});

define('xwiki-wysiwyg-office-importer', [
  'jquery',
  'xwiki-wysiwyg-modal',
  'xwiki-l10n!xwiki-wysiwyg-office-importer-translation-keys'
], function($, $modal, translations) {
  'use strict';

  const selectFile = $modal.createModalStep({
    'class': 'office-importer-modal',
    title: translations.get('title'),
    acceptLabel: translations.get('import'),
    onLoad: function() {
      const modal = this;
      const modalBody = modal.find('.modal-body');
      const submitButton = modal.find('.modal-footer .btn-primary');
      modal.on('show.bs.modal', function() {
        if (modalBody.is(':empty') && !modalBody.hasClass('loading')) {
          modalBody.addClass('loading');
          $.get(modal.data('input').importerURL).done(function(html) {
            modalBody.html(html);
          }).fail(function() {
            const errorMessage = $('<div class="box errormessage"></div>').text(translations.get('failedToLoadForm'));
            modalBody.empty().append(errorMessage);
          }).always(function() {
            modalBody.removeClass('loading');
          });
        }
      });
      modal.on('change', 'input[name="filePath"]', function(event) {
        submitButton.prop('disabled', !$(event.target).val());
      });
      submitButton.on('click', function() {
        const output = {
          files: modalBody.find('input[name="filePath"]')[0].files,
          filterStyles: modalBody.find('input[name="filterStyles"]').prop('checked'),
          useOfficeViewer: modalBody.find('input[name="useOfficeViewer"]').prop('checked')
        };
        if (output.files && output.files.length > 0) {
          modal.data('output', output).modal('hide');
        }
      });
    }
  });

  function importFile(input) {
    const parameters = {
      fileName: input.fileName,
      filterStyles: input.filterStyles,
      useOfficeViewer: input.useOfficeViewer
    };
    // The importer page answers 400 when the version is given without the syntax, so send neither unless asked.
    if (input.outputSyntax) {
      parameters.outputSyntax = input.outputSyntax;
      if (input.outputSyntaxVersion) {
        parameters.outputSyntaxVersion = input.outputSyntaxVersion;
      }
    }
    return $.get(input.importerURL, parameters);
  }

  return {
    selectFile: selectFile,
    importFile: importFile
  };
});
