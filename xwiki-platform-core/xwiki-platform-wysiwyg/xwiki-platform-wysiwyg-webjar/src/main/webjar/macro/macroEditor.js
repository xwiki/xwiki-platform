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
define('xwiki-wysiwyg-macro-editor-translation-keys', {
  prefix: 'macroEditor.',
  keys: [
    'title',
    'changeMacro',
    'submit',
    'descriptorRequestFailed',
    'parametersRequestFailed',
    'installRequestFailed',
    'noParameters',
    'content',
    'required',
    'selectFeature',
    'deprecated',
    'advanced'
  ]
});

/**
 * Joins and splits the values of the macro parameters converted into a collection, like List<SpaceReference>. The
 * values are written so that org.xwiki.properties.converter.collection.AbstractCollectionConverter reads them back on
 * the server. They are read more leniently than that converter does: a value without quotes isn't split on its
 * whitespaces, so that a value typed by hand like My Space is shown as one value. Since a value containing a
 * whitespace is put in quotes when written, editing such a macro call changes what the macro gets for it: My and
 * Space before, the single value My Space after.
 */
define('xwiki-wysiwyg-macro-collection-parameter', [], function() {
  'use strict';

  const isWhitespace = function(character) {
    return character.trim() === '';
  };

  // The braces are listed because the macro removes the braces wrapping the whole value.
  const charactersToQuote = [',', '\\', '"', "'", '{', '}'];

  /**
   * @return whether the macro would split the given value, or read it wrongly, unless it is put in quotes
   */
  const needsQuotes = function(value) {
    return [...value].some(character => charactersToQuote.includes(character) || isWhitespace(character));
  };

  /**
   * Joins the values of a collection parameter with commas. A value containing a comma, a whitespace, a quote, a
   * backslash or a brace is put in double quotes, escaping the backslashes and the double quotes it contains, so that
   * the macro gets it as one value. The other values are left as they are.
   */
  const joinCollectionValues = function(values) {
    return values.map(value => needsQuotes(value) ?
      '"' + value.replaceAll('\\', '\\\\').replaceAll('"', '\\"') + '"' : value).join(',');
  };

  // Matches one value of a collection parameter: a value in double quotes, a value in single quotes or a value without
  // quotes, captured by the first, second and third group. A value is read as quoted only when its closing quote is
  // followed by the next comma or by the end, whitespaces aside. The values are read like
  // org.xwiki.properties.internal.converter.CollectionValueSplitter reads them on the server, keep the two in sync.
  const collectionValuePattern = /\s*(?:"((?:\\.|[^"\\])*)"(?=\s*(?:,|$))|'((?:\\.|[^'\\])*)'(?=\s*(?:,|$))|([^,]+))/g;

  /**
   * @return whether a closing brace outside the quoted values closes the opening brace found before the given content
   */
  const closesOpeningBrace = function(content) {
    let depth = 0;
    return [...content.matchAll(collectionValuePattern)].some(([, , , unquoted]) => [...(unquoted ?? '')]
      .some(character => {
        if (character === '{') {
          depth++;
        } else if (character === '}') {
          depth--;
        }
        return depth < 0;
      }));
  };

  /**
   * Removes the braces wrapping the whole value, only when the opening brace at the start is still open at the end, so
   * that {foo},{bar} is kept as it is.
   */
  const removeWrappingBraces = function(collectionValue) {
    const text = collectionValue.trim();
    if (text.length > 1 && text.startsWith('{') && text.endsWith('}')) {
      const content = text.substring(1, text.length - 1);
      if (!closesOpeningBrace(content)) {
        return content;
      }
    }
    return text;
  };

  /**
   * Splits the value of a collection parameter on the commas that are not inside quotes, after removing the braces
   * wrapping it. A value can be put in double or single quotes, a backslash escaping the next character inside them.
   * Unlike the conversion done by the macro, the value isn't split on whitespaces, so that a value typed by hand with
   * whitespaces and without quotes is kept whole.
   *
   * @param collectionValue the value of the collection parameter, as written in the macro call
   * @return the values it holds, without their quotes and escaping, trimmed when not quoted, empty values excluded
   */
  const splitCollectionValue = function(collectionValue) {
    const text = removeWrappingBraces(collectionValue);
    return [...text.matchAll(collectionValuePattern)]
      .map(([, doubleQuoted, singleQuoted, unquoted]) => unquoted === undefined ?
        (doubleQuoted ?? singleQuoted).replace(/\\(.)/g, '$1') : unquoted.trim())
      .filter(value => value !== '');
  };

  return {
    joinCollectionValues,
    splitCollectionValue
  };
});

/**
 * Macro Parameter Tree Sorter
 */
define('xwiki-wysiwyg-macro-parameter-enhancer', [], function() {
  'use strict';

  let enhanceMacroParameters = function(macroDescriptor, macroCall, macroParameters, hiddenMacroParameters) {
    for (let parameter of Object.values(macroDescriptor.parametersMap)) {
      maybeSetParameterValue(parameter, macroCall, macroParameters);
      maybeHideParameter(parameter, hiddenMacroParameters);
    }
    // remove hidden parameters from groups
    let visitedGroups = [];
    for (let [key, parameter] of Object.entries(macroDescriptor.parametersMap)) {
      if (isNodeAGroup(key)) {
        visitAndCleanGroup(parameter, visitedGroups, macroDescriptor.parametersMap);
      }
    }
  },

  visitAndCleanGroup = function(group, visitedGroups, parametersMap) {
    if (visitedGroups.includes(group.id)) {
      return;
    }
    let childrenToRemove = [];
    for (let childId of group.children) {
      let child = parametersMap[childId];
      if (isNodeAGroup(childId)) {
        visitAndCleanGroup(child, visitedGroups, parametersMap);
      }
      if (child.hidden) {
        childrenToRemove.push(childId);
      }
    }
    let displayedChildren = group.children.filter(element => !childrenToRemove.includes(element));
    // if the group doesn't contain any children anymore we can just hide it
    if (displayedChildren.length === 0) {
      group.hidden = true;
    } else if (displayedChildren.length === 1) {
      group.singleParam = true;
      // if the single children is a group, we actually remove it to display directly the parameters
      let uniqueChildKey = displayedChildren[0];
      if (isNodeAGroup(uniqueChildKey)) {
        group.children = parametersMap[uniqueChildKey].children;
      }
    }
    visitedGroups.push(group.id);
  },

  isNodeAGroup = function (nodeId) {
    return nodeId.startsWith('FEATURE:') || nodeId.startsWith('GROUP:');
  },

  maybeSetParameterValue = function(parameter, macroCall, macroParameters) {
    let parameterCall = macroCall.parameters[parameter.id.toLowerCase()];
    let macroParameterValue = macroParameters[parameter.id.toLowerCase()];
    if (macroParameterValue) {
      parameterCall = macroParameterValue;
    } else if (parameter.id.toLowerCase() === '$content') {
      parameterCall = macroCall.content;
    }
    // Check if the macro parameter is set.
    if (parameterCall !== null && parameterCall !== undefined) {
      parameter.value = (typeof parameterCall === 'object' && typeof parameterCall.name === 'string') ?
        parameterCall.value : parameterCall;
    }
  },

  /**
   * The following macro parameters should be hidden:
   * - parameters marked as "display hidden" in the descriptor and not having any value set
   * - deprecated parameters that don't have a value set
   * - parameters that can be edited in-place depending on the configuration
   */
  maybeHideParameter = function(parameter, hiddenMacroParameters) {
    // We can't hide mandatory parameters that don't have a value set.
    parameter.hidden = isHiddenParameterAndNoValue(parameter) || isDeprecatedParameterUnset(parameter) ||
        hiddenMacroParameters.indexOf(parameter.id) >= 0;
  },

  isHiddenParameterAndNoValue = function(macroParameter) {
    // Don't display parameters that are marked hidden in the macro descriptor, unless they have a value set in which
    // case we need to display it so that the user can see it/modify it.
    return macroParameter.hidden && macroParameter.value === undefined;
  },

  isDeprecatedParameterUnset = function(macroParameter) {
    return macroParameter.deprecated && macroParameter.value === undefined;
  };

  return {
    enhance: enhanceMacroParameters
  };
});

/**
 * Macro Parameter Tree Displayer
 */
define('xwiki-wysiwyg-macro-parameter-tree-displayer', [
  'jquery',
  'xwiki-l10n!xwiki-wysiwyg-macro-editor-translation-keys',
  'xwiki-wysiwyg-macro-collection-parameter'
], function($, translations, collectionParameter) {
  'use strict';

  let displayMacroParameterTree = function(macroParameterTree) {
    let output = $('<div></div>');
    if (macroParameterTree.mandatoryNodes.length < 1 && macroParameterTree.optionalNodes.length < 1) {
      output.append($('<div class="empty"></div>').text(translations.get('noParameters')));
    } else {
      let parametersMap = macroParameterTree.parametersMap;
      output.append(macroParameterTree.mandatoryNodes.map(key => {
        let node = parametersMap[key];
        return displayMacroParameterTreeNode(parametersMap, node, null);
      }));
      output.append(displayOptionalNodes(parametersMap, macroParameterTree.optionalNodes));
    }
    // if there's only optional nodes and all nodes belongs to the same group, we don't display the tabs.
    // (note that optionalNodes contains always GROUP:defaultOptionalNodes, any other value means there's another
    // group of optional nodes to be displayed)
    if (macroParameterTree.mandatoryNodes.length < 1 && macroParameterTree.optionalNodes.length < 2) {
      output.find('.nav-tabs').remove();
    }

    output.find('a[role="tab"]').on('click', function(event) {
      event.preventDefault();
      $(this).tab('show');
    });
    return output.children();
  },

  displayMacroParameterTreeNode = function(parametersMap, node, featureRadioButton) {
    switch (node.type) {
      case 'GROUP': return displayGroup(parametersMap, node);
      case 'PARAMETER': return displayMacroParameter(node, featureRadioButton);
    }
  },

  macroParameterGroupOptionalsTemplate =
      `<div class="macro-parameter-group-optionals single-choice">
        <ul class="nav nav-tabs macro-tabs" role="tablist">
          <li class="active" role="presentation">
            <a class="macro-parameter-group-name" href="#groupId" aria-controls="groupId" role="tab"></a>
          </li>
        </ul>
        <div class="tab-content">
          <div id="groupId" class="macro-parameter-group-members tab-pane active" role="tabpanel"></div>
        </div>
      </div>`,

  displayOptionalNodes = function(parametersMap, optionalNodeList) {
    let output = $(macroParameterGroupOptionalsTemplate);
    let tabs = output.find('ul[role="tablist"]');
    let tabTemplate = tabs.children().remove();
    let tabPanels = output.find('.tab-content');
    let tabPanelTemplate = tabPanels.children().remove();
    optionalNodeList.forEach(function(nodeKey, index) {
      let childNode = parametersMap[nodeKey];
      let tab = tabTemplate.clone().appendTo(tabs);
      let tabPanel = tabPanelTemplate.clone().appendTo(tabPanels);
      // Some of the child nodes might be hidden so we will activate the first visible tab at the end.
      tab.add(tabPanel).removeClass('active').toggleClass('hidden', !!childNode.hidden);
      fillNodeTab(parametersMap, childNode, tab.children().first(), tabPanel);
    });
    // Activate the first visible tab.
    let activeTab = tabs.children().not('.hidden').first();
    let activeTabPanel = tabPanels.children().not('.hidden').first();
    activeTab.add(activeTabPanel).addClass('active');
    // we remove all occurrences of feature title since we already have the tabs name.
    output.find('.feature-container .panel-heading').remove();
    return output;
  },

  macroFeatureContainerTemplate =
    `<div class="feature-container panel panel-default" id="feature-{{featureName}}">
      <div class="panel-heading">
        <span class="feature-title"></span>
        <span class="mandatory"></span>
      </div>
      <div class="panel-body"></div>
    </div>`,

  displayGroup = function (parametersMap, groupNode) {
    let children = groupNode.children.map(nodeKey => parametersMap[nodeKey]);
    let visibleChildren = children.filter(child => !child.hidden);
    // A feature with a single visible member offers no choice, so there is nothing to put a titled box around.
    if (groupNode.featureOnly && visibleChildren.length === 1 && visibleChildren[0].type === 'PARAMETER') {
      return displaySingleGroupParameter(parametersMap, groupNode, children, visibleChildren[0]);
    }
    let isFeature = groupNode.featureOnly;
    let name = (isFeature) ? groupNode.featureName : groupNode.name;
    let output = $(macroFeatureContainerTemplate);
    output.attr('id', 'feature-' + groupNode.id);
    output.find('.feature-title').text(name);
    if (groupNode.mandatory) {
      output.find('.mandatory').text('(' + translations.get('required') + ')');
      output.addClass('mandatory');
    }
    if (isFeature) {
      output.addClass('feature-only');
    }
    let useRadioButtons = isFeature && !groupNode.singleParam;
    output.find('.panel-body').append(
        groupNode.children.map(nodeKey =>
            createGroupNodeValue(parametersMap, nodeKey, groupNode.id, useRadioButtons, groupNode.mandatory)
    ));
    return output;
  },

  displaySingleGroupParameter = function (parametersMap, groupNode, children, visibleChild) {
    let output = $();
    // The hidden members are displayed too, hidden, since the macro call is built from the displayed parameters.
    children.forEach(child => {
      let childOutput = displayMacroParameterTreeNode(parametersMap, child, null);
      if (child === visibleChild && groupNode.mandatory) {
        childOutput.addClass('mandatory');
        childOutput.find('.mandatory').first().text('(' + translations.get('required') + ')');
      }
      output = output.add(childOutput);
    });
    return output;
  },

  macroFeatureContentTemplate =
    `<div class="feature-parameter">
      <div class="feature-choice">
        <input type="radio" class="feature-radio" />
        <label class="feature-choice-name"></label>
      </div>
      <fieldset class="feature-choice-body"></fieldset>
    </div>`,

  createGroupNodeValue = function (parametersMap, nodeKey, featureName, isFeature, isMandatory) {
    let paramNode = parametersMap[nodeKey];
    let radioName = 'feature-radio-' + featureName;
    let radioId = radioName + '-' + paramNode.id;
    let hidden = paramNode.hidden;

    let nodeOutput = $(macroFeatureContentTemplate);
    nodeOutput.find('.feature-radio').attr({
      'id': radioId,
      'name': radioName,
      'value': nodeKey
    });
    nodeOutput.find('.feature-choice-name').attr('for', radioId);
    nodeOutput.find('.feature-choice-name').text(translations.get('selectFeature', paramNode.name));

    if (isFeature && !hidden) {
      // Note that the change event of a radio button is only triggered when the button is checked, not when it's
      // unchecked. So we assume in the following code that the producer of the event has been checked.
      nodeOutput.find('.feature-radio').on('change', function() {
        let currentFeatureParameter = $(this).parents('.feature-parameter').first();
        currentFeatureParameter.find('.feature-choice-body').prop('disabled', false);
        currentFeatureParameter.siblings('.feature-parameter').each((index, element) => {
          $(element).find('.feature-choice-body').prop('disabled', true);
        });
      });
    }

    if (isFeature && isMandatory && !hidden) {
      nodeOutput.find('.feature-radio').on('change', function() {
        $(this).parents('.feature-container').find('.feature-choice-body').removeClass('mandatory');
        $(this).parents('.feature-parameter').find('.feature-choice-body').addClass('mandatory');
      });
    } else if (!isFeature) {
      nodeOutput.find('.feature-choice').remove();
    }
    nodeOutput
        .find('.feature-choice-body')
        .append(displayMacroParameterTreeNode(parametersMap, paramNode, nodeOutput.find('.feature-radio')));

    if (isFeature) {
      nodeOutput.find('.feature-choice-body').addClass('with-choice');
    }
    return nodeOutput;
  },

  // The given node can be a group or a parameter.
  fillNodeTab = function(parametersMap, node, tab, tabPanel) {
    const id = 'macroParameterTreeNode-' + node.id;
    tab.attr({
      'href': '#' + id,
      'aria-controls': id
    }).text(node.name);
    // If the given node is a parameter (no children) then we handle it as a group with a single parameter.
    let childNodes = node.children || [node.key];
    let tabOutput;
    if (node.featureOnly) {
      tabOutput = displayGroup(parametersMap, node);
    } else {
      tabOutput = childNodes.map(nodeKey =>
          displayMacroParameterTreeNode(parametersMap, parametersMap[nodeKey], null));
    }

    tabPanel
        .attr('id', id)
        .append(tabOutput);
    // Hide the parameter name if there is only one child node and its name matches the name used on the tab.
    if (childNodes.length === 1 && childNodes[0] && parametersMap[childNodes[0]].name === node.name) {
      tabPanel.find('.macro-parameter-name').hide();
    }
  },

  macroParameterTemplate =
    `<div class="macro-parameter">
      <div class="macro-parameter-name-container">
        <label class="macro-parameter-name" for=""></label>
        <span class="mandatory"></span>
      </div>
      <div class="macro-parameter-description"></div>
    </div>`,

  displayMacroParameter = function(parameter, featureRadioButton) {
    let output = $(macroParameterTemplate);
    output.attr('data-id', parameter.id).attr('data-type', parameter.displayType);
    if (parameter.mandatory) {
      output.find('.mandatory').text('(' + translations.get('required') + ')');
    } else if (parameter.deprecated) {
      output.find('.mandatory').text('(' + translations.get('deprecated') + ')');
    } else if (parameter.advanced) {
        output.find('.mandatory').text('(' + translations.get('advanced') + ')');
    }
    output.find('.macro-parameter-description').text(parameter.description);
    output.toggleClass('mandatory', !!parameter.mandatory);
    output.toggleClass('hidden', !!parameter.hidden);
    output.append(displayMacroParameterField(parameter, featureRadioButton,
      output.find('.macro-parameter-name')));
    return output;
  },

  normalizeSelectValue = function (value, valueInputs, isCollection) {
    if (Array.isArray(value)) {
      return value;
    }

    const isMultiSelect = valueInputs.prop('type') === 'select-multiple';
    if (isMultiSelect) {
      return isCollection ? collectionParameter.splitCollectionValue(value) :
        value.split(',');
    }
    return [value];
  },

  getParameterValue = function (valueInputs, originalValue, isCaseInsensitive, isCollection) {
    let matchesParameterValue = function(value) {
      return function() {
        if (isCaseInsensitive) {
          return $(this).val().toUpperCase() === value.toUpperCase();
        } else {
          return $(this).val() === value;
        }
      };
    };
    let value = originalValue;
    let firstInputType = valueInputs.prop('type');
    if (firstInputType === 'checkbox' || firstInputType === 'radio') {
      // Keep only the input elements with the same type as the first one.
      valueInputs = valueInputs.filter(function() {
        return $(this).prop('type') === firstInputType;
      });
      if (isCaseInsensitive) {
        // Use the canonical value.
        value = valueInputs.filter(matchesParameterValue(value)).val() || value;
      }
    } else {
      // Keep only the first input element.
      valueInputs = valueInputs.first();
      // For select inputs we should add the value to the list of options if it's missing.
      if (value && valueInputs.is('select')) {
        value = normalizeSelectValue(value, valueInputs, isCollection);
        value.forEach(function (val, index) {
          let matchedOption = valueInputs.find('option').filter(matchesParameterValue(val));
          if (matchedOption.length > 0) {
            // Use the canonical value.
            value[index] = matchedOption.val();
          } else {
            // Add the missing option.
            $('<option></option>').val(val).text(val).appendTo(valueInputs);
          }
        });
      }
    }
    return [value, valueInputs];
  },

  displayMacroParameterField = function(parameter, featureRadioButton, forLabel) {
    let field = $('<div></div>').addClass('macro-parameter-field').html(parameter.editTemplate);
    // Look for input elements whose name matches the parameter id.
    let valueInputs = field.find(':input').filter(function() {
      return $(this).attr('name') === parameter.id;
    });
    // set the id of the input
    handleMacroParameterFieldId(parameter, valueInputs.first(), forLabel);

    let value = parameter.defaultValue;
    if (parameter.hasOwnProperty('value')) {
      value = parameter.value;
      if (featureRadioButton) {
        featureRadioButton.addClass('radio-to-check');
      }
    }

    [value, valueInputs] = getParameterValue(valueInputs, value, parameter.caseInsensitive,
      parameter.collection);

    // We pass the value as an array in order to properly handle radio inputs and checkboxes
    // and in case it's an object we properly serialize the value.
    if (Array.isArray(value)) {
      // do nothing
    } else if (value && typeof value === 'object') {
      value = [JSON.stringify(value)];
    } else {
      value = [value];
    }
    valueInputs.val(value);
    return field;
  },

  handleMacroParameterFieldId = function (parameter, firstInput, forLabel) {
    let computedId = 'parameter-' + parameter.id;
    if (typeof firstInput.attr('id') === 'string' && firstInput.attr('id') !== computedId) {
      console.warn("An id attribute [%s] has been found on parameter [%o] input [%o] it won't be replaced by the" +
        " computed ID, but this might lead to some inconsistencies in the form.", firstInput.attr('id'), firstInput,
        parameter);
      computedId = firstInput.attr('id');
    } else {
      firstInput.attr('id', computedId);
    }
    forLabel.attr('for', computedId);
    forLabel.text(parameter.name);
  };

  return {
    display: displayMacroParameterTree
  };
});

/**
 * Macro Editor
 */
define('xwiki-wysiwyg-macro-editor', [
  'jquery',
  'xwiki-wysiwyg-modal',
  'xwiki-l10n!xwiki-wysiwyg-macro-editor-translation-keys',
  'xwiki-wysiwyg-macro-service',
  'xwiki-wysiwyg-macro-parameter-enhancer',
  'xwiki-wysiwyg-macro-parameter-tree-displayer',
  'xwiki-wysiwyg-macro-collection-parameter',
  'bootstrap'
  // jshint maxparams:false
], function($, $modal, translations, macroService, macroParameterEnhancer, macroParameterTreeDisplayer,
    collectionParameter) {
  'use strict';

  const macroEditorTemplate =
    '<div>' +
      '<div class="macro-title">' +
        '<div class="macro-name"></div>' +
        '<div class="macro-description"></div>' +
      '</div>' +
      '<div class="macro-parameters"></div>' +
    '</div>',

  createMacroEditor = function(macroCall, macroDescriptorData, macroParameters, hiddenMacroParameters) {
    // We'll perform changes of value in the descriptor, so we want to use a clone not the original instance.
    let macroDescriptor = structuredClone(macroDescriptorData.descriptor);
    let macroEditor = $(macroEditorTemplate);
    macroEditor.find('.macro-name').text(macroDescriptor.name);
    macroEditor.find('.macro-description').text(macroDescriptor.description);
    macroParameterEnhancer.enhance(macroDescriptor, macroCall, macroParameters, hiddenMacroParameters);
    macroEditor.find('.macro-parameters').append(macroParameterTreeDisplayer.display(macroDescriptor));
    this.removeClass('loading').data('macroDescriptor', macroDescriptor).append(macroEditor.children());
    $(document).trigger('xwiki:dom:updated', {'elements': this.toArray()});

    // check the radio buttons of the features
    this.find('.radio-to-check').each(function() {
      $(this).prop('checked', true);
      $(this).removeClass('radio-to-check');
      $(this).trigger('change');
    });
  },

  maybeCreateMacroEditor = function(requestNumber, macroCall, macroDescriptorData, macroParameters,
      hiddenMacroParameters) {
    // Check if the macro descriptor corresponds to the last request.
    if (this.prop('requestNumber') === requestNumber) {
      createMacroEditor.call(this, macroCall, macroDescriptorData, macroParameters, hiddenMacroParameters);
      this.trigger('ready');
    }
  },

  maybeShowError = function(requestNumber, messageKey) {
    // Check if the error corresponds to the last request.
    if (this.prop('requestNumber') === requestNumber) {
      this.removeClass('loading').append(
        '<div class="box errormessage">' +
          translations.get(messageKey, '<strong></strong>') +
        '</div>'
      ).find('strong').text(this.attr('data-macroId'));
    }
  },

  extractFormData = function(container) {
    let data = {};
    // A multiple select gives a list of values even when a single value is selected, so that a collection parameter
    // with a single value is joined like one with several values.
    container.find('select[multiple]').each(function() {
      if (this.name) {
        data[this.name] = [];
      }
    });
    container.find(':input').serializeArray().forEach(function(parameter) {
      let value = data[parameter.name];
      if (value === undefined) {
        data[parameter.name] = parameter.value;
      } else if (parameter.value !== '') {
        if (Array.isArray(value)) {
          value.push(parameter.value);
        } else {
          data[parameter.name] = [value, parameter.value];
        }
      }
    });
    return data;
  },

  toMacroCall = function(formData, macroDescriptor) {
    if (!macroDescriptor) {
      return null;
    }
    let macroCall = {
      name: macroDescriptor.id,
      content: undefined,
      parameters: {}
    };
    // Note that we include the empty content in the macro call (instead of leaving it undefined) because we want to
    // generate {{macro}}{{/macro}} instead of {{macro/}} when the macro supports content.
    if (typeof formData.$content === 'string' && macroDescriptor.parametersMap["PARAMETER:$content"]) {
      macroCall.content = formData.$content;
    }

    for (let key in macroDescriptor.parametersMap) {
      handleDescriptorKeysToMacroCall(key, macroCall, formData, macroDescriptor);
    }
    // Check the mandatory features once every parameter is in the macro call, because a feature can come before its
    // parameters in the parameters map.
    for (let key in macroDescriptor.parametersMap) {
      if (key.startsWith('FEATURE:') && macroDescriptor.parametersMap[key].mandatory) {
        maybeAddMandatoryFeatureValue(macroCall, formData, macroDescriptor, macroDescriptor.parametersMap[key]);
      }
    }
    return macroCall;
  },

  /**
   * A mandatory feature needs one of its parameters in the macro call, but a parameter set to its default value is
   * left out of it. When that leaves the feature empty, write the first visible parameter of the feature, in display
   * order, that has a value. The parameters of the feature options that are not selected have no value because their
   * fields are disabled.
   */
  maybeAddMandatoryFeatureValue = function(macroCall, formData, macroDescriptor, featureDescriptor) {
    const parameters = getGroupParameters(macroDescriptor, featureDescriptor).filter(parameter => !parameter.hidden);
    if (!parameters.some(parameter => macroCall.parameters.hasOwnProperty(parameter.id))) {
      for (const parameter of parameters) {
        const value = getParameterFormValue(formData, parameter);
        if (value !== undefined && value !== '') {
          macroCall.parameters[parameter.id] = value;
          break;
        }
      }
    }
  },

  getGroupParameters = function(macroDescriptor, groupDescriptor) {
    return groupDescriptor.children.flatMap(childKey => childKey.startsWith('PARAMETER:') ?
        [macroDescriptor.parametersMap[childKey]] :
        getGroupParameters(macroDescriptor, macroDescriptor.parametersMap[childKey]));
  },

  handleDescriptorKeysToMacroCall = function (key, macroCall, formData, macroDescriptor) {
    // we handle content separately.
    if (key === '$content') {
      return;
    }
    let descriptor = macroDescriptor.parametersMap[key];
    if (key.startsWith('PARAMETER:')) {
      addParameterValueToMacroCall(macroCall, formData, descriptor);
    } else if (key.startsWith('FEATURE:')) {
      let featureValueKey = formData['feature-radio-' + descriptor.id];
      if (featureValueKey) {
        handleDescriptorKeysToMacroCall(featureValueKey, macroCall, formData, macroDescriptor);
      }
    } else if (key.startsWith('GROUP:')) {
      descriptor.children.forEach(childKey =>
          handleDescriptorKeysToMacroCall(childKey, macroCall, formData, macroDescriptor));
    }
  },

  getParameterFormValue = function(formData, parameterDescriptor) {
    const value = formData[parameterDescriptor.id];
    if (Array.isArray(value)) {
      if (isBooleanType(parameterDescriptor.displayType)) {
        return value[0];
      } else if (parameterDescriptor.collection) {
        return collectionParameter.joinCollectionValues(value);
      } else {
        return value.join();
      }
    }
    return value;
  },

  addParameterValueToMacroCall = function(macroCall, formData, parameterDescriptor) {
    let value = getParameterFormValue(formData, parameterDescriptor);
    let defaultValue = parameterDescriptor.defaultValue;
    // A parameter is missing from the form data when its field is disabled. A mandatory parameter is kept even when its
    // value is the default one, because the macro doesn't fall back on the default value of a mandatory parameter.
    if (value !== undefined && value !== '' &&
        (parameterDescriptor.mandatory || !isValueSameAsDefaultValue(value, defaultValue))) {
      macroCall.parameters[parameterDescriptor.id] = value;
    }
  },

  isValueSameAsDefaultValue = function (value, defaultValue) {
    if (defaultValue === undefined || defaultValue === null) {
      return false;
    } else if (typeof defaultValue === 'object') {
      return JSON.stringify(defaultValue) === value;
    } else return (defaultValue + '') === value;
  },

  isBooleanType = function(type) {
    return type === 'boolean' || type === 'java.lang.Boolean';
  },

  createMacroEditorAPI = function(macroEditor) {
    return {
      focus: function() {
        macroEditor.find(':input').not(':hidden').first().focus();
      },
      getMacroCall: function() {
        return toMacroCall(extractFormData(macroEditor), macroEditor.data('macroDescriptor'));
      },
      validate: function() {
        let macroCall = this.getMacroCall();

        let emptyMandatoryParams = [];
        // Include the mandatory features for which no option is checked.
        macroEditor.find('.feature-only.mandatory').filter(function () {
          if ($(this).find('.feature-radio').length > 0) {
            return $(this).find('.feature-radio:checked').length === 0;
          } else {
            return $(this).find('.macro-parameter:not(.hidden)').filter(function() {
                let id = $(this).attr('data-id');
                let value = id === '$content' ? macroCall.content : macroCall.parameters[id];
                return value === undefined || value === '';
            }).first().length !== 0;
          }
        }).map((index, elt) => emptyMandatoryParams.push(elt));
        // Exclude the hidden mandatory parameters
        macroEditor.find('.macro-parameter.mandatory:not(.hidden)').filter(function() {
          let id = $(this).attr('data-id');
          let value = id === '$content' ? macroCall.content : macroCall.parameters[id];
          return value === undefined || value === '';
        }).map((index, elt) => emptyMandatoryParams.push(elt));
        $(emptyMandatoryParams).first()
            .addClass('has-error')
            .find(':input')
            .not(':hidden')
            .first()
            .trigger('focus');
        setTimeout(function() {
          $(emptyMandatoryParams).first().removeClass('has-error');
        }, 1000);
        return emptyMandatoryParams.length === 0;
      },
      update: async function(
        macroCall,
        syntaxId,
        sourceDocumentReference,
        inlineParameters = {},
        showInlineParameters = true,
        inlineParametersSyntax = undefined
      ) {
        let macroId = macroCall.name;
        if (syntaxId) {
          macroId += '/' + syntaxId;
        }
        const requestNumber = (macroEditor.prop('requestNumber') || 0) + 1;
        macroEditor.empty().addClass('loading')
          .attr('data-macroId', macroId)
          .prop('requestNumber', requestNumber);

        // Convert inline parameter values, if needed, and load the macro descriptor.
        try {
          const parameters = showInlineParameters ? await macroService.convertMacroParameters(macroId,
            inlineParameters, sourceDocumentReference, inlineParametersSyntax, syntaxId) : {};
          try {
             const descriptor = await macroService.getMacroDescriptor(macroId, sourceDocumentReference);
             try {
              const hiddenMacroParameters = showInlineParameters ? [] : Object.keys(inlineParameters);
               maybeCreateMacroEditor.call(macroEditor, requestNumber, macroCall, descriptor, parameters,
                   hiddenMacroParameters);
             } catch (e) {
               console.error("Error with maybeCreateMacroEditor", e);
               maybeShowError.call(macroEditor, requestNumber, 'Error when interpreting descriptor data');
             }
          } catch {
            maybeShowError.call(macroEditor, requestNumber, 'descriptorRequestFailed');
          }
        } catch {
          maybeShowError.call(macroEditor, requestNumber, 'parametersRequestFailed');
        }
      }
    };
  },

  load = function(input, macroEditor) {
    let macroEditorAPI = macroEditor.data('macroEditorAPI');
    const macroCall = input.macroCall || {
      name: input.macroId,
      parameters: {}
    };
    // We need to obey the specified macro identifier in case the user has just changed the macro.
    macroCall.name = input.macroId || macroCall.name;
    if (macroEditorAPI) {
      macroEditorAPI.update(macroCall, input.syntaxId, input.sourceDocumentReference, input.inlineParameters,
        input.showInlineParameters, input.inlineParametersSyntax);
    } else {
      // Initialize the macro editor.
      const submitButton = $(this).find('.modal-footer .btn-primary');
      macroEditor.on('ready', function(event) {
        macroEditorAPI.focus();
        submitButton.prop('disabled', false);
      });
      macroEditorAPI = macroEditor.xwikiMacroEditor(macroCall, input.syntaxId, input.sourceDocumentReference,
          input.inlineParameters, input.showInlineParameters, input.inlineParametersSyntax);
    }
  },

  install = function(input, macroEditor) {
    const macroId = input.macroId + '' + input.syntaxId;
    const requestNumber = (macroEditor.prop('requestNumber') || 0) + 1;

    macroEditor.empty().addClass('loading')
      .attr('data-macroId', macroId)
      .prop('requestNumber', requestNumber);

    macroService.installMacro(input.extensionId, input.extensionVersion)
      .done(load.bind(this, input, macroEditor))
      .fail(maybeShowError.bind(macroEditor, requestNumber, 'installRequestFailed'));
  },

  editMacro = $modal.createModalStep({
    'class': 'macro-editor-modal',
    title: translations.get('title'),
    content: '<div class="macro-editor xform"></div>',
    acceptLabel: translations.get('submit'),
    form: true,
    onLoad: function() {
      const modal = this;
      const submitButton = modal.find('.modal-footer .btn-primary');
      modal.on('show.bs.modal', function(event) {
        submitButton.prop('disabled', true);
      }).on('shown.bs.modal', function(event) {
        const macroEditor = modal.find('.macro-editor');
        const input = modal.data('input');

        // Install the macro extension (if not already installed)
        if (input.macroCategories?.includes('_notinstalled')) {
          install.call(this, input, macroEditor);
        } else {
          load.call(this, input, macroEditor);
        }
      });
      modal.find('.modal-content').on('submit', function(event) {
        // Ideally we would handle this propagation by making the modal a dialog and using method="dialog" on the form
        event.preventDefault();
        event.stopPropagation();
        const macroEditor = modal.find('.macro-editor');
        const macroEditorAPI = macroEditor.xwikiMacroEditor();
        if (macroEditorAPI.validate()) {
          const output = modal.data('input');
          delete output.action;
          const macroDescriptor = macroEditor.data('macroDescriptor');
          // Preserve the in-line/block mode if possible. Note that we consider the macro in-line if no value is
          // specified, because the caret is placed in an in-line context most of the time (e.g. inside a paragraph) in
          // order to allow the user to type text).
          const inline = (!output.macroCall || output.macroCall.inline !== false) && macroDescriptor.supportsInlineMode;
          output.macroCall = macroEditorAPI.getMacroCall();
          output.macroCall.descriptor = macroDescriptor;
          output.macroCall.inline = inline;
          modal.data('output', output).modal('hide');
        }
      });
      const changeMacroButton = $('<button type="button" class="btn btn-default pull-left"></button>')
        .text(translations.get('changeMacro'))
        .prependTo(submitButton.parent());
      changeMacroButton.on('click', function(event) {
        const macroEditor = modal.find('.macro-editor');
        const macroEditorAPI = macroEditor.xwikiMacroEditor();
        const output = modal.data('input');
        output.action = 'changeMacro';
        // Preserve the in-line/block mode if possible.
        const inline = output.macroCall ? output.macroCall.inline : undefined;
        output.macroCall = macroEditorAPI.getMacroCall();
        if (output.macroCall) {
          output.macroCall.inline = inline;
        }
        modal.data('output', output).modal('hide');
      });
    }
  });

  $.fn.xwikiMacroEditor = function(
    macroCall,
    syntaxId,
    sourceDocumentReference,
    inlineParameters,
    showInlineParameters,
    inlineParametersSyntax
  ) {
    this.each(function() {
      const macroEditor = $(this);
      if (!macroEditor.data('macroEditorAPI')) {
        const macroEditorAPI = createMacroEditorAPI(macroEditor);
        macroEditor.data('macroEditorAPI', macroEditorAPI);
        macroEditorAPI.update(macroCall, syntaxId, sourceDocumentReference, inlineParameters, showInlineParameters,
          inlineParametersSyntax);
      }
    });
    return this.data('macroEditorAPI');
  };

  return editMacro;
});
