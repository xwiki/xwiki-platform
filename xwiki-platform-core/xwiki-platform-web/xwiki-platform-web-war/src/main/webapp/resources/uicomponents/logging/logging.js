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
 * Enhances the behaviour a log display.
 */
require(['jquery', 'xwiki-events-bridge'], function($) {
  var enhanceStackTrace = function(container) {
    container.find('.log-item').each(function() {
      var stacktrace = $(this).find('.stacktrace');
      if (stacktrace) {
        // Hide the stacktrace by default.
        stacktrace.toggle();
        // Show the stacktrace when the log message is clicked.
        var logMessage = $(this).find('div');
        logMessage.css({
          "cursor" : "pointer"
        });
        logMessage.on('click', function() {
          stacktrace.toggle();
        });
      }
    });
  };

  // The last known scroll position of each log. It is recorded while the log is displayed because it can't be read
  // anymore once the log is hidden or detached from the page, which is the case when a refreshed log replaces it.
  var scrollPositions = new WeakMap();

  // The distance (in pixels) from the end of the log under which we consider that the end is reached. The scroll
  // position can be fractional, so it doesn't always match the end exactly.
  var SCROLL_END_TOLERANCE = 5;

  var saveScrollPosition = function(log) {
    scrollPositions.set(log, {
      top: log.scrollTop,
      atEnd: log.scrollHeight - log.clientHeight - log.scrollTop <= SCROLL_END_TOLERANCE
    });
  };

  // The scroll event doesn't bubble so we have to catch it during the capture phase.
  document.addEventListener('scroll', function(event) {
    if (event.target instanceof Element && event.target.matches('.log')) {
      saveScrollPosition(event.target);
    }
  }, true);

  var findLogs = function(container) {
    return container.find('.log').addBack('.log');
  };

  /**
   * Keep showing the end of the logs that are still loading, unless the user has scrolled up to read them, in which
   * case their scroll position is preserved.
   *
   * @param container the element(s) containing the logs
   * @param previousContainer the element(s) that have been replaced by the container, if any
   */
  var autoScrollLog = function(container, previousContainer) {
    var logs = findLogs(container);
    var previousLogs = findLogs(previousContainer);
    // Nothing identifies a log across refreshes, so we rely on the order of the logs to find the one that was replaced.
    // The order is meaningless if logs have been added or removed: we could apply the scroll position of a log to an
    // unrelated one, which would then start at an arbitrary position and wouldn't follow its new entries. In this case
    // it's better to forget the previous scroll positions.
    var sameLogs = logs.length === previousLogs.length;
    logs.each(function(index) {
      var scrollPosition = scrollPositions.get(this) || (sameLogs && scrollPositions.get(previousLogs[index]));
      if (scrollPosition && !scrollPosition.atEnd) {
        this.scrollTop = scrollPosition.top;
        if (this.clientHeight) {
          // Don't wait for the scroll event because the log can be replaced before it is fired.
          saveScrollPosition(this);
        } else {
          // The log is not displayed (e.g. it is in an inactive tab) so it can't be scrolled. Remember the position for
          // the next refresh.
          scrollPositions.set(this, scrollPosition);
        }
      } else if ($(this).has('.log-item-loading').length) {
        this.scrollTop = this.scrollHeight;
      }
    });
  };

  var getTarget = function(trigger) {
    try {
      return document.evaluate(trigger.getAttribute('data-target-xpath'), trigger, null,
        XPathResult.FIRST_ORDERED_NODE_TYPE, null).singleNodeValue;
    } catch (e) {
      console?.log(e);
      return null;
    }
  };

  var collapsibleLog = function(container) {
    // Initial state.
    container.find('.collapse-toggle.collapsed').each(function() {
      $(getTarget(this)).addClass('hidden');
    });
    // Expand/Collapse on click.
    container.find('.collapse-toggle').on('click', function() {
      $(this).toggleClass('collapsed');
      $(getTarget(this)).toggleClass('hidden');
    });
  };

  var enhanceLog = function(container, previousContainer) {
    enhanceStackTrace(container);
    autoScrollLog(container, $(previousContainer));
    collapsibleLog(container);
  }

  $(document).on('xwiki:dom:updated', function(event, data) {
    // The code that refreshes a log by replacing it has to indicate the replaced elements in order to preserve the
    // scroll position.
    enhanceLog($(data.elements), data.previousElements);
  });
  enhanceLog($('body'));
});
