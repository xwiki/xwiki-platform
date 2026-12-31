# ---------------------------------------------------------------------------
# See the NOTICE file distributed with this work for additional
# information regarding copyright ownership.
#
# This is free software; you can redistribute it and/or modify it
# under the terms of the GNU Lesser General Public License as
# published by the Free Software Foundation; either version 2.1 of
# the License, or (at your option) any later version.
#
# This software is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
# Lesser General Public License for more details.
#
# You should have received a copy of the GNU Lesser General Public
# License along with this software; if not, write to the Free
# Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
# 02110-1301 USA, or see the FSF site: http://www.fsf.org.
# ---------------------------------------------------------------------------

# Functions shared by the scripts of the XWiki Debian packages.
#
# This file is provided by the package xwiki-common, so it can only be used when that package is guaranteed to be
# configured: in the "configure" step of the postinst of the packages which depend on it, but not in a postrm.

# Replace the content of a configuration file managed by ucf, without changing its permissions. The file is not seen as
# locally modified because of this change, but it's still the case if it already was before.
#
# $1: the path of the configuration file
# $2: the path of the file containing the new content
xwiki_ucf_update() {
  xwiki_registered_sum=$(awk -v file="$1" '$2 == file { print $1 }' /var/lib/ucf/hashfile)
  xwiki_current_sum=$(md5sum < "$1" | cut -d ' ' -f 1)

  cat "$2" > "$1"

  if [ "$xwiki_current_sum" = "$xwiki_registered_sum" ]; then
    ucf --debconf-ok "$2" "$1" >&2
  fi
}

# Escape the database credentials inserted by dbconfig-common in the Hibernate configuration, since it does not do it
# and special characters break the XML.
#
# $1: the path of the Hibernate configuration file
# $2: the user, not escaped
# $3: the password, not escaped
xwiki_escape_hibernate_credentials() {
  # Nothing to do most of the time
  case "$2$3" in
    *[\&\<\>]*) ;;
    *) return 0 ;;
  esac
  if [ ! -f "$1" ]; then
    return 0
  fi

  xwiki_escaped_file=$(mktemp)
  XWIKI_DBUSER="$2" XWIKI_DBPASS="$3" awk '
    function escape(name, value,    start, i) {
      start = "<property name=\"hibernate.connection." name "\">"
      i = index($0, start value "</property>")
      if (i > 0) {
        gsub(/&/, "\\&amp;", value)
        gsub(/</, "\\&lt;", value)
        gsub(/>/, "\\&gt;", value)
        $0 = substr($0, 1, i - 1) start value "</property>"
      }
    }
    {
      escape("username", ENVIRON["XWIKI_DBUSER"])
      escape("password", ENVIRON["XWIKI_DBPASS"])
      print
    }' "$1" > "$xwiki_escaped_file"
  xwiki_ucf_update "$1" "$xwiki_escaped_file"
  rm -f "$xwiki_escaped_file"
}
