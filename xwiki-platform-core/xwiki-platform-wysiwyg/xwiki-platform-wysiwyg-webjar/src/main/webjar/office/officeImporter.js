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

  function getImporterURL(input) {
    return new XWiki.Document(input.documentReference).getURL('get', $.param({
      sheet: 'XWiki.WYSIWYG.OfficeImporter',
      language: input.locale
    }));
  }

  /**
   * Shows a modal where the user picks an office file to import, and the import options.
   *
   * @param {Object} input - the import target
   * @param {XWiki.DocumentReference} input.documentReference - the document the office file is imported into
   * @param {string} [input.locale] - the locale of the document translation the office file is imported into
   * @returns {Promise} resolved with the selected `files` and the `filterStyles` and
   *   `useOfficeViewer` options, or rejected when the user cancels
   */
  const selectFile = $modal.createModalStep({
    'class': 'office-importer-modal',
    title: translations.get('title'),
    acceptLabel: translations.get('import'),
    onLoad: function() {
      const modal = this;
      const modalBody = modal.find('.modal-body');
      const submitButton = modal.find('.modal-footer .btn-primary');
      modal.on('show.bs.modal', () => {
        if (modalBody.is(':empty') && !modalBody.hasClass('loading')) {
          modalBody.addClass('loading');
          $.get(getImporterURL(modal.data('input'))).done(html => {
            modalBody.html(html);
          }).fail(() => {
            const errorMessage = $('<div class="box errormessage"></div>').text(translations.get('failedToLoadForm'));
            modalBody.empty().append(errorMessage);
          }).always(() => {
            modalBody.removeClass('loading');
          });
        }
      });
      modal.on('change', 'input[name="filePath"]', event => {
        submitButton.prop('disabled', !$(event.target).val());
      });
      submitButton.on('click', () => {
        const output = {
          files: modalBody.find('input[name="filePath"]')[0].files,
          filterStyles: modalBody.find('input[name="filterStyles"]').prop('checked'),
          useOfficeViewer: modalBody.find('input[name="useOfficeViewer"]').prop('checked')
        };
        if (output.files?.length) {
          modal.data('output', output).modal('hide');
        }
      });
    }
  });

  /**
   * Converts an office file, already attached to the target document, to content the editor can insert.
   *
   * @param {Object} input - the file to convert and the conversion options
   * @param {XWiki.DocumentReference} input.documentReference - the document the office file is attached to
   * @param {string} [input.locale] - the locale of the document translation the office file is imported into
   * @param {string} input.fileName - the name of the attached office file
   * @param {boolean} input.filterStyles - whether to remove the text formatting from the converted content
   * @param {boolean} input.useOfficeViewer - whether to insert an office viewer macro instead of the converted content
   * @param {string} [input.outputSyntax] - the syntax to convert to, annotated XHTML when missing
   * @param {string} [input.outputSyntaxVersion] - the version of the output syntax, ignored without the syntax
   * @returns {Promise} resolved with the converted content
   */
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
    return $.get(getImporterURL(input), parameters);
  }

  return {
    selectFile,
    importFile
  };
});
