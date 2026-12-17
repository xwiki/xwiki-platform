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
  const $ = jQuery;

  /**
   * Lays out the in-line editors created on a text area (form fields): the main field (e.g. the page content) gets a
   * floating tool bar and takes the available height, the other fields (e.g. comments, object properties) get a fixed
   * tool bar above them and a bottom bar below them.
   *
   * @since 19.0.0RC1
   * @since 18.10.2
   */
  CKEDITOR.plugins.add('xwiki-sharedspace', {
    // The configuration is set before the other plugins are initialized, since they read it then.
    beforeInit: function(editor) {
      if (!editsTextArea(editor)) {
        return;
      }
      const textArea = editor.element.$;
      if (isMainField(textArea)) {
        editor.config.resize_enabled = false; // jshint ignore:line
        // Dock the tool bar a bit above the edited content, so that it doesn't cover the drag handle of a widget on the
        // first line (shown above the widget).
        editor.config.floatSpaceDockedOffsetY = 15;
      } else {
        editor.config.sharedSpaces = createSharedSpaces(textArea);
      }
    },

    init: function(editor) {
      if (!editsTextArea(editor)) {
        return;
      }
      const textArea = editor.element.$;
      if (isMainField(textArea)) {
        // The skin styles the content edited in a form (e.g. its links) like the content in view mode.
        $(textArea).next('.cke_textarea_inline').addClass('xwiki-content');
        editor.once('instanceReady', function() {
          leaveRoomForToolBar(editor);
          fillAvailableHeight(editor);
        });
      } else if (editor.config.resize_enabled !== false) { // jshint ignore:line
        makeResizable(editor);
      }
    }
  });

  function editsTextArea(editor) {
    return editor.elementMode === CKEDITOR.ELEMENT_MODE_INLINE && editor.element.is('textarea');
  }

  function isMainField(textArea) {
    return $(textArea).is('.ckeditor-main-field, .ckeditor-main-field *');
  }

  function createSharedSpaces(textArea) {
    let field = $(textArea).parent('.ckeditor-field');
    if (!field.length) {
      // CKEditor has already added the editing area next to the text area.
      const editingArea = $(textArea).next('.cke_textarea_inline');
      field = $(textArea).wrap('<div class="ckeditor-field"></div>').parent().append(editingArea);
      // Show as many lines of text as the text area (whose height is given by its number of rows).
      field.css('--ckeditor-field-height', textArea.rows + 'lh');
    }
    // The sharedspace plugin hides the tool bar it adds to a container that a previous editor of the field (e.g. before
    // a syntax change) already used, so we use new containers.
    field.children('.ckeditor-field-top, .ckeditor-field-bottom').remove();
    field.prepend('<div class="ckeditor-field-top"></div>');
    field.append('<div class="ckeditor-field-bottom"></div>');
    return {
      top: field.children('.ckeditor-field-top')[0],
      bottom: field.children('.ckeditor-field-bottom')[0]
    };
  }

  // Sets the height of the editing area, padding included (its height style doesn't include the padding).
  function setEditingAreaHeight(editor, height) {
    const style = window.getComputedStyle(editor.container.$);
    const padding = parseFloat(style.paddingTop) + parseFloat(style.paddingBottom);
    editor.container.setStyle('height', Math.max(0, height - padding) + 'px');
  }

  function makeResizable(editor) {
    // The default implementation only resizes the iframe of the classic editor.
    editor.resize = function(width, height) {
      setEditingAreaHeight(editor, height);
      editor.fire('resize', {outerHeight: height, contentsHeight: height});
    };
    // The resize plugin keeps the element it gets the first time, but the editing area changes with the editing mode,
    // so give it the size of the current one.
    editor.getResizable = function() {
      return {$: {
        get offsetWidth() {
          return editor.container.$.offsetWidth;
        },
        get offsetHeight() {
          return editor.container.$.offsetHeight;
        }
      }};
    };
    // Keep the height of the editing area, which the user can resize, when switching between WYSIWYG and Source.
    let editingAreaHeight;
    editor.on('beforeModeUnload', function() {
      // The full-screen height is not the one the user chose.
      if (editor.getCommand('maximize')?.state !== CKEDITOR.TRISTATE_ON) {
        editingAreaHeight = editor.container.$.offsetHeight;
      }
    });
    editor.on('modeReady', function() {
      if (editingAreaHeight) {
        setEditingAreaHeight(editor, editingAreaHeight);
      }
    });
  }

  // The floating tool bar of the main field is shown above the edited content while editing. While it's shown, leave
  // room for it, so that it doesn't cover what's above (e.g. the page title), and scroll the page by the same amount,
  // so that the edited content doesn't move (what's above goes out of view instead).
  function leaveRoomForToolBar(editor) {
    const toolBar = document.getElementById('cke_' + editor.name);
    if (!toolBar) {
      return;
    }
    // Set on the parent of the text area, so that it applies to all editing modes (WYSIWYG, Source).
    const parent = editor.element.getParent().$;
    let room = 0;
    const setRoom = function(height) {
      if (height !== room) {
        parent.style.setProperty('--ckeditor-toolbar-height', height + 'px');
        window.scrollBy(0, height - room);
        room = height;
      }
    };
    // Measure the hidden tool bar where it's going to be shown, since its buttons wrap. Priority 1 runs this before the
    // floatingspace plugin shows it.
    editor.on('focus', function() {
      if (toolBar.style.display === 'none') {
        $(toolBar).css({display: '', visibility: 'hidden', left: $(editor.container.$).offset().left + 'px'});
        const height = toolBar.offsetHeight;
        $(toolBar).css({display: 'none', visibility: '', left: ''});
        setRoom(height);
      }
    }, null, null, 1);
    const resizeObserver = new ResizeObserver(function() {
      setRoom(toolBar.offsetHeight);
    });
    resizeObserver.observe(toolBar);
    editor.once('destroy', function() {
      resizeObserver.disconnect();
    });
  }

  // The main field (e.g. the page content) takes all the available height, without making the page scroll, because a
  // new page would otherwise start with a one line editor, and a minimum height looks odd without a border around it.
  function fillAvailableHeight(editor) {
    // Set on the parent of the text area, so that it applies to all editing modes (WYSIWYG, Source).
    const parent = editor.element.getParent().$;
    const update = function() {
      const editingArea = editor.container.$;
      const toolBarRoom = parseFloat(window.getComputedStyle(editingArea).marginTop) || 0;
      // The scroll height of the root element is never less than the viewport height, so use the height of the page
      // content, including what overflows the body, rounded up to avoid a scroll bar.
      const pageHeight = Math.ceil(Math.max(document.documentElement.getBoundingClientRect().height,
        document.body.scrollHeight));
      // The current minimum height is part of the editing area height, so we don't need to remove it first (which would
      // make the page jump).
      const minHeight = Math.floor(editingArea.offsetHeight + document.documentElement.clientHeight - pageHeight +
        toolBarRoom);
      parent.style.setProperty('--ckeditor-main-field-min-height', Math.max(0, minHeight) + 'px');
    };
    update();
    const namespace = 'resize.ckeditorFill_' + editor.name;
    $(window).on(namespace, update);
    editor.on('modeReady', update);
    editor.once('destroy', function() {
      $(window).off(namespace);
    });
  }
})();
