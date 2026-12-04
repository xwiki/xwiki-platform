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

/**
 * Macro Service
 */
define('xwiki-wysiwyg-macro-service', [
  'jquery',
  'xwiki-meta'
], function ($, xcontext) {
  'use strict';

  const macroDescriptors = {};

  function getMacroDescriptor(macroId, maybeSourceDocumentReference) {
    const deferred = $.Deferred();
    const macroDescriptor = macroDescriptors[macroId];
    if (macroDescriptor) {
      deferred.resolve(macroDescriptor);
    } else {
      const sourceDocumentReference = maybeSourceDocumentReference || XWiki.currentDocument.documentReference;
      const url = new XWiki.Document(sourceDocumentReference).getURL('get', $.param({
        outputSyntax: 'plain',
        language: $('html').attr('lang'),
        sheet: 'XWiki.WYSIWYG.MacroService'
      }));
      $.get(url, {
        data: 'descriptor',
        macroId: macroId
      }).done(function (macroDescriptor) {
        if (typeof macroDescriptor === 'object' && macroDescriptor !== null) {
          macroDescriptors[macroId] = macroDescriptor;
          deferred.resolve(macroDescriptor);
        } else {
          deferred.reject(...arguments);
        }
      }).fail(function () {
        deferred.reject(...arguments);
      });
    }
    return deferred.promise();
  }

  let convertMacroParameters = async function (
    macroId,
    parameters = {},
    sourceDocumentReference = XWiki.currentDocument.documentReference,
    inputSyntax = undefined,
    outputSyntaxId = undefined
  ) {
    if (Object.keys(parameters).length) {
      let url = new XWiki.Document(sourceDocumentReference).getURL('get', $.param({
        language: $('html').attr('lang'),
        sheet: 'XWiki.WYSIWYG.MacroService',
      }));
      const outputSyntax = resolveSyntax(outputSyntaxId) || getSyntaxFromMacroId(macroId);
      parameters = await $.post(url, {
        data: 'macroParameters',
        macroId,
        macroParameters: JSON.stringify(parameters),
        inputSyntax,
        outputSyntax: outputSyntax?.type,
        outputSyntaxVersion: outputSyntax?.version
      });
      if (typeof parameters === 'object' && parameters !== null) {
        return parameters;
      } else {
        throw new Error('Unexpected conversion result: ' + JSON.stringify(parameters));
      }
    } else {
      return parameters;
    }
  };

  function resolveSyntax(syntaxId) {
    if (syntaxId) {
      const versionStart = syntaxId.lastIndexOf('/');
      if (versionStart > 0) {
        return {type: syntaxId.substring(0, versionStart), version: syntaxId.substring(versionStart + 1)};
      } else {
        return {type: syntaxId, version: undefined};
      }
    }
  }

  function getSyntaxFromMacroId(macroId) {
    const syntaxStart = macroId.indexOf('/');
    if (syntaxStart > 0) {
      const syntaxId = macroId.substring(syntaxStart + 1);
      return resolveSyntax(syntaxId);
    }
  }

  const macrosBySyntaxAndDocument = {};

  function getMacros(syntaxId, force, maybeSourceDocumentReference) {
    const deferred = $.Deferred();
    const sourceDocumentReference = maybeSourceDocumentReference || XWiki.currentDocument.documentReference;
    // The macros that the current user doesn't have the rights to insert in the source document are not listed.
    const cacheKey = (syntaxId || '') + ' ' + XWiki.Model.serialize(sourceDocumentReference);
    const macros = macrosBySyntaxAndDocument[cacheKey];
    if (macros && !force) {
      deferred.resolve(macros);
    } else {
      const url = new XWiki.Document(sourceDocumentReference).getURL('get', $.param({
        outputSyntax: 'plain',
        language: $('html').attr('lang'),
        sheet: 'XWiki.WYSIWYG.MacroService'
      }));
      $.get(url, {
        data: 'list',
        syntaxId: syntaxId
      }).done(function (macros) {
        // Bulletproofing: check if the returned data is json since it could some HTML representing an error
        if (typeof macros === 'object' && Array.isArray(macros.list)) {
          let macroList = macros.list;
          if (Array.isArray(macros.notinstalled)) {
            macroList = macroList.concat(macros.notinstalled);
          }
          macrosBySyntaxAndDocument[cacheKey] = macroList;
          deferred.resolve(macroList);
        } else {
          deferred.reject(...arguments);
        }
      }).fail(function () {
        deferred.reject(...arguments);
      });
    }
    return deferred.promise();
  }

  function installMacro(extensionId, extensionVersion) {
    const macroServiceReference = XWiki.Model.resolve('XWiki.WYSIWYG.MacroService', XWiki.EntityType.DOCUMENT,
        XWiki.currentDocument.documentReference);
    const url = new XWiki.Document(macroServiceReference).getURL('get', $.param({
      outputSyntax: 'plain',
      language: $('html').attr('lang')
    }));

    return $.post(url, {
      action: 'install',
      extensionId: extensionId,
      extensionVersion: extensionVersion,
      /*jshint camelcase: false */
      'form_token': xcontext.form_token
    });
  }

  return {
    getMacroDescriptor,
    installMacro,
    getMacros,
    convertMacroParameters
  };
});
