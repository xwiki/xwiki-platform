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
define('xwiki-check-list-translations', {
  prefix: 'core.checkList.item.',
  keys: [
    'checked',
    'unchecked'
  ]
});

/**
 * Announces the state of the check list items to assistive technologies. A check list is a bulleted list marked with
 * the data-xwiki-list-type="check" attribute, and its items are checked when the list has the
 * data-xwiki-checklist-checked="true" attribute (all the items of a list share the same state because the XWiki syntax
 * doesn't support list item parameters). The skin draws the check boxes with CSS, which screen readers don't announce,
 * so we add an empty image with a (translated) text alternative at the start of each check list item. The image is
 * empty in order to leave the text content unchanged (copy and paste, annotations).
 */
require(['jquery'], function($) {
  'use strict';

  const ITEM_SELECTOR = 'ul[data-xwiki-list-type="check"] > li';
  const STATE_CLASS = 'xwiki-check-list-item-state';

  function findItemsWithoutState(elements) {
    return $(elements).find(ITEM_SELECTOR).addBack(ITEM_SELECTOR).filter(function() {
      // Skip the editable content (e.g. in-place editing) because the added element would be saved.
      return !this.closest('[contenteditable]:not([contenteditable="false"])') &&
        !$(this).children('.' + STATE_CLASS).length;
    });
  }

  function isChecked(item) {
    return item.parentElement.getAttribute('data-xwiki-checklist-checked') === 'true';
  }

  function addState(item, l10n) {
    const state = document.createElement('span');
    state.className = STATE_CLASS;
    state.setAttribute('role', 'img');
    state.setAttribute('aria-label', l10n.get(isChecked(item) ? 'checked' : 'unchecked'));
    item.prepend(state);
  }

  function announceCheckListItemState(elements) {
    // Load the translations only if there are check list items, which should be rare.
    if (findItemsWithoutState(elements).length) {
      require(['xwiki-l10n!xwiki-check-list-translations'], function(l10n) {
        // Look again for the items because the content may have changed while the translations were loading.
        findItemsWithoutState(elements).each(function() {
          addState(this, l10n);
        });
      });
    }
  }

  $(document).on('xwiki:dom:updated', function(event, data) {
    announceCheckListItemState(data.elements);
  });

  $(function() {
    announceCheckListItemState(document.body);
  });
});
