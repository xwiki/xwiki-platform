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

  /**
   * Collects the badges of the given action and makes each of them an object. An action can also set numbered badge
   * fields, from badge1 to badgeN where N is the maxBadges configuration, whose badges come after the ones of the list.
   *
   * @param {Object} action - the quick action whose badges to collect
   * @param {number} maxBadges - the number of numbered badge fields to read
   * @return {Object[]} the badges of the action, each with a text, and optionally a description and an icon class
   */
  const getBadges = function(action, maxBadges) {
    const numberedBadges = [];
    for (let i = 1; i <= maxBadges; i++) {
      numberedBadges.push(action['badge' + i]);
    }
    // The badges field can also hold a single badge.
    return [].concat(action.badges || [], numberedBadges)
      .map(badge => typeof badge === 'string' ? {text: badge} : (badge || {}))
      .filter(badge => badge.text);
  };

  class QuickActions {

    /**
     * Creates a new QuickActions instance with the provided search configuration.
     *
     * @param {Object} config - the quick actions configuration options
     */
    constructor(config) {
      this.config = Object.assign({
        // Default values for quick action / group fields.
        defaultAction: {group: '', id: '', name: '', description: '',
          iconClass: '', iconURL: '', shortcut: '',
          // The badges shown under the action name, each either a string or an object with the text, an optional
          // description for screen readers and an optional icon class.
          badges: []
        },
        defaultGroup: {id: '', name: '', order: Infinity},
        // The number of numbered badge fields (badge1, badge2 and so on) read from each action. Deprecated, list the
        // badges of an action in its badges field instead, which has no limit.
        maxBadges: 3
      }, config);

      // Configuration for the quick actions search.
      this.config.search = Object.assign({
        includeScore: true,
        // Allow one character mismatch in 4 (i.e. match at least 3 characters when the input text is 4 characters).
        // With the default distance parameter being 100 and location 0 this also means we're matching only the first 25
        // characters which is fine considering that we split the indexed information into tokens (by whitespace).
        threshold: 0.25,
        keys: [
          // We obviously give more weight to the action id and name, but we also match the action description and
          // group.
          {name: 'id', weight: 5},
          {name: 'nameTokens', weight: 4},
          {name: 'name', weight: 3},
          {name: 'descriptionTokens', weight: 2},
          {name: 'group.id', weight: 1},
          {name: 'group.nameTokens', weight: 1}
        ]
      }, this.config.search);

      // Start with an empty list of quick actions and no groups;
      this.actions = [];
      this.groups = {};

      // Initialize the quick action search asynchronously.
      this.searchReady = new Promise((resolve, reject) => {
        require(['es-module!fuse'], ({'default': Fuse}) => {
          resolve(new Fuse(this.actions, this.config.search));
        }, reject);
      });
    }

    /**
     * Adds one or more quick actions.
     *
     * @param {Object | Array} the quick actions to add
     */
    addActions() {
      for (var i = 0; i < arguments.length; i++) {
        if (Array.isArray(arguments[i])) {
          this.addActions.apply(this, arguments[i]);
        } else {
          this.addAction(arguments[i]);
        }
      }
    }

    /**
     * Adds a quick action.
     *
     * @param {Object} action - the action to add
     */
    addAction(action) {
      action = Object.assign({}, this.config.defaultAction, action);
      action.badges = getBadges(action, this.config.maxBadges);
      action.nameTokens = action.name.split(/\s+/);
      action.descriptionTokens = action.description.split(/\s+/);
      var group;
      if (!Object.hasOwn(this.groups, action.group)) {
        if (typeof action.group === 'string') {
          group = this.addGroup({id: action.group, name: action.group});
        } else {
          group = this.addGroup(action.group);
        }
      } else {
        group = this.groups[action.group];
      }
      action.group = group;
      return this.searchReady.then(function(fuse) {
        fuse.add(action);
      }).catch(function (error) {
        console.error('Failed to initialize quick action search because: ' + error);
        this.actions.push(action);
      }.bind(this));
    }

    /**
      * Get an action definition based on its id
      * @param {String} The action id
      * @return {Object} The action if it exists
      */
    getAction(id) {
      for (var action of this.actions) {
        if (action.id === id) {
          return action;
        }
      }
    }

    /**
     * Defines one or more quick action groups.
     *
     * @param {Object | Array} the groups to add
     */
    addGroups() {
      for (var i = 0; i < arguments.length; i++) {
        if (Array.isArray(arguments[i])) {
          this.addGroups.apply(this, arguments[i]);
        } else {
          this.addGroup(arguments[i]);
        }
      }
    }

    /**
     * Defines a new quick action group.
     *
     * @param {Object} the group to add
     */
    addGroup(group) {
      group = Object.assign({}, this.config.defaultGroup, group);
      group.nameTokens = (group.name || '').split(/\s+/);
      this.groups[group.id] = group;
      return group;
    }


    /**
     * Get a group definition based on its id
     *
     * @param {String} The group id
     * @return {Object} The group
     */
    getGroup(id) {
      return this.groups[id];
    }

    /**
     * Searches for quick actions that match the given text.
     *
     * @param {String} text - the text to match
     * @return {Promise} a promise that resolves with the array of quick actions that match the given text
     */
    search(text) {
      if (text.length) {
        return this.searchReady.then(function(fuse) {
          return fuse.search(text);
        });
      } else {
        // Return a shallow copy of the actions array in order to be able to modify it safely (e.g. add groups).
        return Promise.resolve(this.actions.slice());
      }
    }

    /**
     * Sort the given quick actions by group score and action score.
     *
     * @param {Array} the quick actions to sort
     * @return {Array} the sorted array of quick actions
     */
    sort(actions) {
      if (actions.length && actions[0].score) {
        // Sort search results based on the group and action score.
        var matchedGroups = actions.reduce(function(matchedGroups, action) {
          matchedGroups[action.item.group.id] = matchedGroups[action.item.group.id] || [];
          matchedGroups[action.item.group.id].push(action);
          return matchedGroups;
        }, {});
        // The group score is given by the best action score within that group. But note that a lower score is better, 0
        // meaning a perfect match.
        var groupScores = {};
        Object.entries(matchedGroups).forEach(function(entry) {
          groupScores[entry[0]] = entry[1].reduce(function(min, action) {
            return Math.min(min, action.score);
          }, Infinity);
        });
        return actions.sort(function(alice, bob) {
          if (alice.item.group.id === bob.item.group.id) {
            // Order by action score inside each group (lower score means higher importance).
            return alice.score - bob.score;
          } else {
            // Order by group score outside groups (lower score means higher importance).
            return groupScores[alice.item.group.id] - groupScores[bob.item.group.id];
          }
        }).map(function(action) {
          return action.item;
        });
      } else {
        // Sort quick actions based on the group order.
        return actions.sort(function(alice, bob) {
          if (alice.group.id === bob.group.id) {
            // Preserve the action order inside each group (the insertion order).
            return 0;
          } else {
            // Lower order value means higher importance.
            return alice.group.order - bob.group.order;
          }
        });
      }
    }
  }

  //
  // Fix Autocomplete issues (that affect other features such as link and mentions, not just quick actions).
  //

  const AutoComplete = CKEDITOR.plugins.autocomplete,
    View = AutoComplete.view,
    originalAutoCompletePrototype = CKEDITOR.tools.copy(AutoComplete.prototype),
    originalViewPrototype = CKEDITOR.tools.copy(View.prototype);

  Object.assign(AutoComplete.prototype, {
    attach: function() {
      originalAutoCompletePrototype.attach.apply(this, arguments);
      this.view.element.setAttribute('aria-label', this.view.editor.localization.get('xwiki-slash.dropdown.hint'));
    },

    open: function() {
      originalAutoCompletePrototype.open.apply(this, arguments);
      // Include the query in the view so that we can properly wait for the auto-complete drop-down in our integration
      // tests.
      this.view.element.setAttribute('data-query', this.model.query);
    },

    getHtmlToInsert: function(...args) {
      return withStrictHTMLEncoding(() => {
        return originalAutoCompletePrototype.getHtmlToInsert.apply(this, args);
      });
    },

    getTextWatcher: function(...args) {
      // When pressing enter to select a shortcut Quick Action, the shortcut's textWatcher catches the event
      // and opens the new drop-down. It however doesn't catch click events by default, which is an other
      // way to select a Quick Action. This mitigation ensures the textWatchers are updated after
      // a shortcut Quick Action's html is inserted.
      const textWatcher = originalAutoCompletePrototype.getTextWatcher.apply(this, args);
      this.editor.on("afterInsertHtml", function () {textWatcher.check(false);});
      return textWatcher;
    },

    /**
     * We overwrite the default implementation because:
     * - it sets the {@code aria-controls} attribute to the id of the current AutoComplete instance, loosing the
     *   previous values (we should keep all the values, space separated)
     * - it sets the {@code aria-expanded} attribute which is not supported by the {@code textbox} role; we should use
     *   instead the {@code aria-haspopup} attribute
     */
    addAriaAttributesToEditable: function() {
      const editable = this.editor.editable();
      const autocompleteId = this.view.element.getAttribute('id');
      if (editable?.isInline()) {
        // The textbox role supports autocompletion.
        // https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA/Roles/textbox_role#associated_aria_properties
        editable.setAttribute('aria-autocomplete', 'list');
        // The editor can have multiple AutoComplete instances (e.g. quick actions, mentions, links, etc.), each with
        // their own dropdown. We need to list all of them (it's fine if the dropdowns are currently hidden).
        editable.setAttribute('aria-controls', `${editable.getAttribute('aria-controls') || ''} ${autocompleteId}`
          .trim());
        // The autocomplete dropdown is hidden by default. We'll set this to true when we have suggestions to show.
        // See #updateAriaAttributesOnEditable
        editable.setAttribute('aria-haspopup', 'false');
        // We'll use this to indicate the selected (active) suggestion.
        // See #updateAriaActiveDescendantAttributeOnEditable
        editable.setAttribute('aria-activedescendant', '');
      }
    },

    /**
     * We overwrite the default implementation because it sets the {@code aria-expanded} attribute which is not
     * supported by the {@code textbox} role. We have to use the {@code aria-haspopup} attribute instead.
     *
     * @param {CKEDITOR.event} event the {@code change-isActive} event triggered by the model
     */
    updateAriaAttributesOnEditable: function(event) {
      const editable = this.editor.editable();
      const isActive = event.data;
      if (editable?.isInline()) {
        editable.setAttribute('aria-haspopup', isActive ? 'true' : 'false');
        if (!isActive) {
          editable.setAttribute('aria-activedescendant', '');
        }
      }
    },

    /**
     * We overwrite the default implementation in order to remove the {@code aria-autocomplete} and
     * {@code aria-haspopup} attributes.
     */
    removeAriaAttributesFromEditable: function() {
      var editable = this.editor.editable();
      if (editable?.isInline()) {
        editable.removeAttributes([
          'aria-autocomplete',
          'aria-controls',
          'aria-haspopup',
          'aria-activedescendant'
        ]);
      }
    }
  });

  Object.assign(View.prototype, {
    // Bulletproof item retrieval by id in order to support ids that contain special CSS characters.
    // See "Cannot insert link to page containing quotes with the quick action"
    // https://jira.xwiki.org/browse/XWIKI-21164
    getItemById: function(...args) {
      // The first argument is the item id and it is used in the original function to build a CSS selector which is why
      // we need to escape CSS special characters (e.g. the item id can be a wiki page reference).
      args[0] = CSS.escape(args[0]);
      return originalViewPrototype.getItemById.apply(this, args);
    },

    createElement: function(...args) {
      const element = originalViewPrototype.createElement.apply(this, args);
      // WCAG: Scrollable region must have keyboard access
      element.setAttribute('tabindex', '0');
      return element;
    },

    createItem: function(...args) {
      return withStrictHTMLEncoding(() => {
        return originalViewPrototype.createItem.apply(this, args);
      });
    }
  });

  /**
   * Adds the badges of the given item to its element, if the item has a list of badges and its element has a place
   * for them. The badges are created as DOM nodes rather than through the item template because their number varies.
   *
   * @param {CKEDITOR.dom.element} element - the element created for the item
   * @param {Object} item - the item whose badges to add
   */
  const addBadges = function(element, item) {
    const container = Array.isArray(item.badges) && element.findOne('.ckeditor-autocomplete-item-badges');
    if (!container) {
      return;
    }
    const document = element.getDocument();
    item.badges.forEach(badge => {
      const badgeElement = document.createElement('span', {attributes: {
        'class': 'badge ckeditor-autocomplete-item-badge'
      }});
      if (badge.iconClass) {
        badgeElement.append(document.createElement('span', {attributes: {
          'class': 'ckeditor-autocomplete-item-badge-icon ' + badge.iconClass,
          'aria-hidden': 'true'
        }}));
      }
      const text = document.createElement('span');
      text.setText(badge.text);
      badgeElement.append(text);
      if (badge.description) {
        // Screen readers read the description instead of the short text shown.
        text.setAttribute('aria-hidden', 'true');
        const description = document.createElement('span', {attributes: {'class': 'sr-only'}});
        description.setText(badge.description);
        badgeElement.append(description);
      }
      container.append(badgeElement);
    });
  };

  /**
   * Marks the element of the given item when the item inserts content that can only stand on its own line, as a
   * separate paragraph, such as a macro that doesn't support inline mode. Content that can be inserted within the
   * current line isn't marked, since this is what users expect.
   *
   * @param {CKEDITOR.dom.element} element - the element created for the item
   * @param {Object} item - the item to mark
   * @param {String} hint - the explanation of the mark, shown as tooltip and read by screen readers
   */
  const markBlockOnly = function(element, item, hint) {
    const itemLabel = item.blockOnly && element.findOne('.ckeditor-autocomplete-item-label');
    if (!itemLabel) {
      return;
    }
    const document = element.getDocument();
    const mark = document.createElement('span', {attributes: {
      'class': 'ckeditor-autocomplete-item-block-only fa fa-paragraph',
      'title': hint,
      'aria-hidden': 'true'
    }});
    const hintText = document.createElement('span', {attributes: {'class': 'sr-only'}});
    hintText.setText(hint);
    // The item label takes the free space of the line, so the mark ends up on the right side of the item.
    hintText.insertAfter(itemLabel);
    mark.insertAfter(itemLabel);
  };

  /**
   * Make CKEDITOR.tools.htmlEncode temporarily behave as CKEDITOR.tools.htmlEncodeAttr while the given action is
   * executed. This is useful to enforce more strict HTML encoding, e.g. to encode quotes also.
   *
   * @param {Function} action - the function to execute
   */
  const withStrictHTMLEncoding = function(action) {
    const originalHTMLEncode = CKEDITOR.tools.htmlEncode;
    try {
      // Follow the implementation of CKEDITOR.tools.htmlEncodeAttr which we cannot call directly because it calls
      // CKEDITOR.tools.htmlEncode thus leading to an infinite recursion.
      CKEDITOR.tools.htmlEncode = function(text) {
        return originalHTMLEncode(text).replace(/"/g, '&quot;').replace(/'/g, '&#39;');
      };
      return action();
    } finally {
      CKEDITOR.tools.htmlEncode = originalHTMLEncode;
    }
  };

  /**
   * Applies HTML encoding to all the property values from the given object.
   *
   * @param {Object} item - the item to encode
   */
  const encodeItem = function(item) {
    return CKEDITOR.tools.array.reduce(CKEDITOR.tools.object.keys(item), function(encodedItem, key) {
      encodedItem[key] = CKEDITOR.tools.htmlEncodeAttr(item[key]);
      return encodedItem;
    }, {});
  };

  //----------------------------------
  // Extend the autocomplete feature with support for:
  // * grouping items
  // * skipping groups when navigating the items with the keyboard
  // * having a different output template per item
  //----------------------------------
  const AdvancedView = function(editor) {
    // Call the parent class constructor.
    View.call(this, editor);
  };
  // Inherit the view methods.
  AdvancedView.prototype = CKEDITOR.tools.prototypedCopy(View.prototype);

  Object.assign(AdvancedView.prototype, {
    /**
     * Opens the suggest panel.
     */
    open: function() {
      // The mouse over listener registered by the AutoComplete checks all the ascendants of the event target in order
      // to find the wrapping item. There's no wrapping item when the mouse is over a group so the root document is
      // reached. Unfortunately the mouse over listener calls hasAttribute without checking the node type and the
      // document node doesn't have this method. The following is a workaround for this bug.
      CKEDITOR.dom.document.prototype.hasAttribute = function() {
        return false;
      };
      return View.prototype.open.apply(this, arguments);
    },

    /**
     * Closes the suggest panel.
     */
    close: function() {
      // Remove the hack in order to limit the side effects only for the time the suggest panel is open.
      delete CKEDITOR.dom.document.prototype.hasAttribute;
      return View.prototype.close.apply(this, arguments);
    },

    /**
     * Updates the list of items in the suggest panel. Overwrites the inherited behaviour in order to add support for
     * grouping items.
     *
     * @param {CKEDITOR.plugins.autocomplete.model.item[]} items - the items that match the current query (typed text)
     */
    updateItems: function(items) {
      var fragment = new CKEDITOR.dom.documentFragment(this.document);
      var previousGroupId;
      items.forEach(function(item) {
        if (item.group && previousGroupId !== item.group.id) {
          previousGroupId = item.group.id;
          fragment.append(this.createGroup(item.group));
        }
        fragment.append(this.createItem(item));
      }.bind(this));

      this.appendItems(fragment);
      this.selectedItemId = null;
    },

    /**
     * Creates the item element. Overwrites the inherited behaviour in order to add the badges of the item and to mark
     * the items that insert content on its own line.
     *
     * @param {CKEDITOR.plugins.autocomplete.model.item} item - the item for which an element will be created
     * @returns {CKEDITOR.dom.element}
     */
    createItem: function(item) {
      const element = View.prototype.createItem.apply(this, arguments);
      addBadges(element, item);
      markBlockOnly(element, item, this.editor.localization.get('xwiki-slash.blockOnly'));
      return element;
    },

    /**
     * Creates the group element based on the {@link #groupTemplate}.
     *
     * @param {Object} group - the group for which an element will be created
     * @returns {CKEDITOR.dom.element}
     */
    createGroup: function(group) {
      const encodedGroup = encodeItem(group);
      encodedGroup.parentId = this.element.getAttribute('id');
      const groupElement = CKEDITOR.dom.element.createFromHtml(this.groupTemplate.output(encodedGroup), this.document);
      return groupElement;
    }
  });

  // See https://developer.mozilla.org/en-US/docs/Web/JavaScript/Guide/Regular_Expressions#escaping
  function escapeRegExp(string) {
    return string.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"); // $& means the whole matched string
  }

  const AdvancedAutoComplete = function(editor, config) {
    config = Object.assign({}, {
      textTestCallback: function(range) {
        // Suggest actions only when the selection is collapsed (caret).
        if (!range.collapsed) {
          return null;
        }
        // Use the text match plugin which does the tricky job of performing a text search in the DOM.
        return CKEDITOR.plugins.textMatch.match(range, function(text, offset) {
          // Get the text before the caret.
          var left = text.slice(0, offset),
            partRegEx = escapeRegExp(config.marker) + '.{0,30}$',
            // Will look for the marker followed by text.
            // We make a distinction between the match starting at the beginning of a line
            // and the match starting after a space, since we want to keep the space the
            // so the index is different then.
            matchBeginLine = left.match(new RegExp('^' + partRegEx)),
            matchAfterSpace = left.match(new RegExp('\\s' + partRegEx));
          if (matchBeginLine || matchAfterSpace) {
            return {
              start: (matchBeginLine) ? matchBeginLine.index : matchAfterSpace.index + 1,
              end: offset
            };
          }
        });
      }
    }, config);

    // Call the parent class constructor.
    AutoComplete.call(this, editor, config);

    // Although this HTML passes the WCAG tests, the way we implemented support for groups in the autocomplete feature
    // is not perfect because the groups are not wrapping the options that the user can select.
    // See https://www.w3.org/WAI/ARIA/apg/patterns/listbox/examples/listbox-grouped/ .
    var groupTemplate = config.groupTemplate || [
      '<li id="{parentId}_{id}" data-group="{id}" class="ckeditor-autocomplete-group" title="{name}" ',
          'role="group" aria-labelledby="{parentId}_{id}_label">',
        '<h6 id="{parentId}_{id}_label" role="presentation">{name}</h6>',
      '</li>'
    ].join('');
    this.view.groupTemplate = new CKEDITOR.template(groupTemplate);

    // The base implementation performs the cleanup on the 'destroy' event, which is triggered after the editable is
    // destroyed so it's too late for us to remove the aria attributes that were added in the initialization phase. We
    // need to perform the cleanup before the editable is destroyed.
    editor.on('beforeDestroy', function() {
      this.destroy();
      // The 'destroy' event listener has not been removed so we make sure it doesn't do anything.
      this.destroy = function() {};
    }, this);
  };
  // Inherit the autocomplete methods.
  AdvancedAutoComplete.prototype = CKEDITOR.tools.prototypedCopy(AutoComplete.prototype);

  Object.assign(AdvancedAutoComplete.prototype, {
    /**
     * Overwrite to return the advanced view.
     */
    getView: function() {
      return new AdvancedView(this.editor);
    },

    /**
     * Returns HTML that should be inserted into the editor when the item is committed, optionally triggering an editor
     * command.
     *
     * See also the {@link #commit} method.
     *
     * @param {CKEDITOR.plugins.autocomplete.model.item} item
     * @returns {String} The HTML to insert.
     */
    getHtmlToInsert: function(item) {
      // Schedule the command execution after the AutoComplete panel is closed.
      this.maybeScheduleCommand(item);
      if (item.outputHTML) {
        return item.outputHTML;
      } else if (this.outputTemplate) {
        const encodedItem = encodeItem(item);
        return this.outputTemplate.output(encodedItem);
      } else {
        return '';
      }
    },

    /**
     * If the given item specifies an editor command then schedule its execution on the next event cycle.
     *
     * @param {Object} item - the selected AutoComplete item
     */
    maybeScheduleCommand: function(item) {
      var command = item.command || {};
      if (typeof command === 'string') {
        command = {name: command};
      }
      if (command.name) {
        setTimeout(function() {
          this.editor.execCommand(command.name, command.data);
        }.bind(this), 0);
      }
    }
  });

  // Expose the advanced autocomplete so it can be used later.
  CKEDITOR.plugins.AdvancedAutoComplete = AdvancedAutoComplete;
  CKEDITOR.plugins.AdvancedAutoComplete.View = AdvancedView;

  /**
   * The quick actions (slash) plugin.
   */
  CKEDITOR.plugins.add('xwiki-slash', {
    requires: 'autocomplete,xwiki-focusedplaceholder',

    beforeInit: function(editor) {
      editor.quickActions = new QuickActions();

      // Advertise the quick actions feature on empty lines, if the placeholder hasn't been customized already.
      ['p', 'li', 'td'].forEach(tagName => {
        if (!editor.config['xwiki-focusedplaceholder'].placeholder[tagName]) {
          editor.config['xwiki-focusedplaceholder'].placeholder[tagName] = 'xwiki-slash.placeholder';
        }
      });
    },

    init: function(editor) {
      editor.quickActions.addGroups([
        {
          id: 'Layout',
          name: editor.localization.get('xwiki-slash.group.Layout'),
          order: 100
        }, {
          id: 'Content',
          name: editor.localization.get('xwiki-slash.group.Content'),
          order: 200
        }, {
          id: 'Formatting',
          name: editor.localization.get('xwiki-slash.group.Formatting'),
          order: 300
        }, {
          id: 'Navigation',
          name: editor.localization.get('xwiki-slash.group.Navigation'),
          order: 500
        }, {
          id: 'Actions',
          name: editor.localization.get('xwiki-slash.group.Actions'),
          order: 600
        }, {
          id: 'Table',
          name: editor.localization.get('xwiki-slash.group.Table'),
          order: 700
        }, {
          id: 'Macro',
          name: editor.localization.get('xwiki-slash.group.Macro'),
          order: 800
        }
      ]);

      editor.quickActions.addActions([
        //
        // Layout
        //
        {
          group: 'Layout',
          id: 'h1',
          name: editor.lang.format.tag_h1, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h1.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h1'
            }
          }
        }, {
          group: 'Layout',
          id: 'h2',
          name: editor.lang.format.tag_h2, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h2.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h2'
            }
          }
        }, {
          group: 'Layout',
          id: 'h3',
          name: editor.lang.format.tag_h3, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h3.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h3'
            }
          }
        }, {
          group: 'Layout',
          id: 'h4',
          name: editor.lang.format.tag_h4, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h4.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h4'
            }
          }
        }, {
          group: 'Layout',
          id: 'h5',
          name: editor.lang.format.tag_h5, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h5.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h5'
            }
          }
        }, {
          group: 'Layout',
          id: 'h6',
          name: editor.lang.format.tag_h6, // jshint ignore:line
          iconClass: 'fa fa-header',
          description: editor.localization.get('xwiki-slash.action.h6.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'h6'
            }
          }
        }, {
          group: 'Layout',
          id: 'p',
          name: editor.localization.get('xwiki-slash.action.p.name'),
          iconClass: 'fa fa-paragraph',
          description: editor.localization.get('xwiki-slash.action.p.hint'),
          command: {
            name: 'xwiki-applyStyle',
            data: {
              element: 'p'
            }
          }
        }, {
          group: 'Layout',
          id: 'ul',
          name: editor.localization.get('xwiki-toolbar.bulletedlist'),
          iconClass: 'fa fa-list-ul',
          description: editor.localization.get('xwiki-slash.action.ul.hint'),
          command: 'bulletedlist'
        }, {
          group: 'Layout',
          id: 'ol',
          name: editor.localization.get('xwiki-toolbar.numberedlist'),
          iconClass: 'fa fa-list-ol',
          description: editor.localization.get('xwiki-slash.action.ol.hint'),
          command: 'numberedlist'
        }, {
          group: 'Layout',
          id: 'table',
          name: editor.lang.table.toolbar,
          iconClass: 'fa fa-table',
          description: editor.localization.get('xwiki-slash.action.table.hint'),
          command: 'table'
        }, {
          group: 'Layout',
          id: 'blockquote',
          name: editor.localization.get('xwiki-slash.action.blockquote.name'),
          iconClass: 'fa fa-quote-left',
          description: editor.localization.get('xwiki-slash.action.blockquote.hint'),
          command: 'blockquote'
        }, {
          group: 'Layout',
          id: 'macro-info',
          name: editor.localization.get('xwiki-toolbar.infoBox'),
          iconClass: 'fa fa-info-circle',
          description: editor.localization.get('xwiki-slash.action.info.hint'),
          command: {
            name: 'xwiki-macro-insert',
            data: {
              name: 'info',
              content: editor.localization.get('xwiki-slash.action.info.defaultContent'),
              // We know this macro can be called inline.
              inline: true
            }
          }
        }, {
          group: 'Layout',
          id: 'macro-success',
          name: editor.localization.get('xwiki-toolbar.successBox'),
          iconClass: 'fa fa-check-circle',
          description: editor.localization.get('xwiki-slash.action.success.hint'),
          command: {
            name: 'xwiki-macro-insert',
            data: {
              name: 'success',
              content: editor.localization.get('xwiki-slash.action.success.defaultContent'),
              // We know this macro can be called inline.
              inline: true
            }
          }
        }, {
          group: 'Layout',
          id: 'macro-warning',
          name: editor.localization.get('xwiki-toolbar.warningBox'),
          iconClass: 'fa fa-exclamation-triangle',
          description: editor.localization.get('xwiki-slash.action.warning.hint'),
          command: {
            name: 'xwiki-macro-insert',
            data: {
              name: 'warning',
              content: editor.localization.get('xwiki-slash.action.warning.defaultContent'),
              // We know this macro can be called inline.
              inline: true
            }
          }
        }, {
          group: 'Layout',
          id: 'macro-error',
          name: editor.localization.get('xwiki-toolbar.errorBox'),
          iconClass: 'fa fa-exclamation-circle',
          description: editor.localization.get('xwiki-slash.action.error.hint'),
          command: {
            name: 'xwiki-macro-insert',
            data: {
              name: 'error',
              content: editor.localization.get('xwiki-slash.action.error.defaultContent'),
              // We know this macro can be called inline.
              inline: true
            }
          }
        }, {
          group: 'Layout',
          id: 'hr',
          name: editor.localization.get('xwiki-toolbar.horizontalrule'),
          iconClass: 'fa fa-minus',
          description: editor.localization.get('xwiki-slash.action.hr.hint'),
          command: 'horizontalrule',
        },

        //
        // Content
        //
        {
          group: 'Content',
          id: 'a',
          name: editor.lang.link.toolbar,
          iconClass: 'fa fa-link',
          shortcut: '[',
          description: editor.localization.get('xwiki-slash.action.a.hint'),
          outputHTML: '['
        }, {
          group: 'Content',
          id: 'img',
          name: editor.lang.common.image,
          iconClass: 'fa fa-image',
          description: editor.localization.get('xwiki-slash.action.img.hint'),
          outputHTML: 'img::'
        }, {
          group: 'Content',
          id: 'icon',
          name: editor.localization.get('xwiki-slash.action.icon.name'),
          iconClass: 'fa fa-image',
          description: editor.localization.get('xwiki-slash.action.icon.hint'),
          outputHTML: 'icon::'
        }, {
          group: 'Content',
          id: 'mention',
          name: editor.localization.get('xwiki-slash.action.mention.name'),
          iconClass: 'fa fa-user-o',
          shortcut: '@',
          description: editor.localization.get('xwiki-slash.action.mention.hint'),
          outputHTML: '@'
        }, {
          group: 'Content',
          id: 'emoji',
          name: editor.localization.get('xwiki-slash.action.emoji.name'),
          iconClass: 'fa fa-smile-o',
          shortcut: ':',
          description: editor.localization.get('xwiki-slash.action.emoji.hint'),
          outputHTML: ':sm'
        }, {
          group: 'Content',
          id: 'macro-include',
          name: editor.localization.get('xwiki-toolbar.include'),
          iconClass: 'fa fa-file-text-o',
          description: editor.localization.get('xwiki-slash.action.include.hint'),
          command: {
            name: 'xwiki-macro',
            data: {
              name: 'include'
            }
          }
        },

        //
        // Formatting
        //
        {
          group: 'Formatting',
          id: 'macro-code',
          name: editor.localization.get('xwiki-toolbar.code'),
          iconClass: 'fa fa-code',
          description: editor.localization.get('xwiki-slash.action.code.hint'),
          command: {
            name: 'xwiki-macro',
            data: {
              name: 'code'
            }
          }
        },

        //
        // Navigation
        //
        {
          group: 'Navigation',
          id: 'macro-toc',
          name: editor.localization.get('xwiki-toolbar.toc'),
          iconClass: 'fa fa-list',
          description: editor.localization.get('xwiki-slash.action.toc.hint'),
          // The macro is inserted without the inline flag, so on its own line.
          blockOnly: true,
          command: {
            name: 'xwiki-macro-insert',
            data: {
              name: 'toc'
            }
          }
        },

        //
        // Actions
        //
        {
          group: 'Actions',
          id: 'find',
          name: editor.lang.find.title,
          iconClass: 'fa fa-search',
          description: editor.localization.get('xwiki-slash.action.find.hint'),
          command: 'find'
        },

        //
        // Table
        //

        // Rows
        {
          group: 'Table',
          id: 'table_row_before',
          name: editor.lang.table.row.insertBefore,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_row_before.hint'),
          command: 'rowInsertBefore'
        }, {
          group: 'Table',
          id: 'table_row_after',
          name: editor.lang.table.row.insertAfter,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_row_after.hint'),
          command: 'rowInsertAfter'
        }, {
          group: 'Table',
          id: 'table_row_delete',
          name: editor.localization.get('xwiki-slash.action.table_row_delete.name'),
          iconClass: 'fa fa-trash',
          description: editor.localization.get('xwiki-slash.action.table_row_delete.hint'),
          command: 'rowDelete'
        },

        // Columns
        {
          group: 'Table',
          id: 'table_col_before',
          name: editor.lang.table.column.insertBefore,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_col_before.hint'),
          command: 'columnInsertBefore'
        }, {
          group: 'Table',
          id: 'table_col_after',
          name: editor.lang.table.column.insertAfter,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_col_after.hint'),
          command: 'columnInsertAfter'
        }, {
          group: 'Table',
          id: 'table_col_delete',
          name: editor.localization.get('xwiki-slash.action.table_col_delete.name'),
          iconClass: 'fa fa-trash',
          description: editor.localization.get('xwiki-slash.action.table_col_delete.hint'),
          command: 'columnDelete'
        },

        // Cells
        {
          group: 'Table',
          id: 'table_cell_split_horizontal',
          name: editor.lang.table.cell.splitHorizontal,
          iconClass: 'fa fa-bars',
          description: editor.localization.get('xwiki-slash.action.table_cell_split_horizontal.hint'),
          command: 'cellHorizontalSplit'
        }, {
          group: 'Table',
          id: 'table_cell_split_vertical',
          name: editor.lang.table.cell.splitVertical,
          iconClass: 'fa fa-columns',
          description: editor.localization.get('xwiki-slash.action.table_cell_split_vertical.hint'),
          command: 'cellVerticalSplit'
        }, {
          group: 'Table',
          id: 'table_cell_merge_right',
          name: editor.localization.get('xwiki-slash.action.table_cell_merge_right.name'),
          iconClass: 'fa fa-compress',
          description: editor.localization.get('xwiki-slash.action.table_cell_merge_right.hint'),
          command: 'cellMergeRight'
        }, {
          group: 'Table',
          id: 'table_cell_merge_down',
          name: editor.localization.get('xwiki-slash.action.table_cell_merge_down.name'),
          iconClass: 'fa fa-compress',
          description: editor.localization.get('xwiki-slash.action.table_cell_merge_down.hint'),
          command: 'cellMergeDown'
        }, {
          group: 'Table',
          id: 'table_cell_before',
          name: editor.lang.table.cell.insertBefore,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_cell_before.hint'),
          command: 'cellInsertBefore'
        }, {
          group: 'Table',
          id: 'table_cell_after',
          name: editor.lang.table.cell.insertAfter,
          iconClass: 'fa fa-plus',
          description: editor.localization.get('xwiki-slash.action.table_cell_after.hint'),
          command: 'cellInsertAfter'
        }, {
          group: 'Table',
          id: 'table_cell_delete',
          name: editor.localization.get('xwiki-slash.action.table_cell_delete.name'),
          iconClass: 'fa fa-trash',
          description: editor.localization.get('xwiki-slash.action.table_cell_delete.hint'),
          command: 'cellDelete'
        },

        {
          group: 'Table',
          id: 'table_delete',
          name: editor.lang.table.deleteTable,
          iconClass: 'fa fa-trash',
          description: editor.localization.get('xwiki-slash.action.table_delete.hint'),
          command: 'tableDelete'
        }
      ]);

      editor.quickActions.addGroups(editor.config.extraQuickActionGroups || []);
      editor.quickActions.addActions(editor.config.extraQuickActions || []);

      editor.addCommand('xwiki-applyStyle', {
        exec: function(editor, style) {
          editor.applyStyle(new CKEDITOR.style(style));
        }
      });

      var filterActiveActions = function(matchedActions) {
        var removedActions = editor.config.removeQuickActions || [];
        return matchedActions.filter(function(action) {
          var actionId = action.score ? action.item.id : action.id;
          return removedActions.indexOf(actionId) < 0;
        }).filter(function(action) {
          var command = action.score ? action.item.command : action.command;
          if (command && typeof command != 'string') {
            command = command.name;
          }
          return !command || editor.getCommand(command).state !== CKEDITOR.TRISTATE_DISABLED;
        });
      };

      new CKEDITOR.plugins.AdvancedAutoComplete(editor, {
        marker: '/',
        itemTemplate: [
          '<li data-id="{id}" class="ckeditor-autocomplete-item">',
            '<div class="ckeditor-autocomplete-item-head">',
              '<span class="ckeditor-autocomplete-item-icon-wrapper">',
                // We have to output both icon types but normally only one is defined and the other is hidden.
                '<img src="{iconURL}"/>',
                '<span class="{iconClass}"></span>',
              '</span>',
              '<span class="ckeditor-autocomplete-item-label">{name}</span>',
              '<span class="ckeditor-autocomplete-item-shortcut">{shortcut}</span>',
            '</div>',
            // Filled with the badges of the action when the item is created.
            '<div class="ckeditor-autocomplete-item-badges"></div>',
            '<div class="ckeditor-autocomplete-item-hint">{description}</div>',
          '</li>'].join(''),

        dataCallback: function(matchInfo, callback) {
          // Remove the slash '/'.
          var query = matchInfo.query.substring(1);
          // Filter the available actions.
          editor.quickActions.search(query).then(function(matchedActions) {
            // Sort by group best score and action score.
            callback(editor.quickActions.sort(filterActiveActions(matchedActions)));
          }).catch(function(error) {
            console.error('Failed to search quick actions because: ' + error);
            callback([]);
          });
        }

      });
    }
  });
})();
