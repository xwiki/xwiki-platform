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
package org.xwiki.store.hibernate.internal.patcher;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Indicate a mixin method which replaces the method of the target with the same name and descriptor, to change a
 * Hibernate behavior instead of restoring a removed API.
 * <p>
 * The replaced method is kept in the target under the name {@link #value()}, so that the replacement can delegate to
 * it: the mixin declares a method with that name, the same descriptor and the {@link Original} annotation, and calls
 * it. The replacement gets the access flags of the replaced method, and is kept as is in a static mixin (it is not
 * turned into an instance method), so it must declare the same {@code static} modifier as the replaced method.
 * <p>
 * The build fails when the target does not declare the replaced method anymore (for example after a Hibernate upgrade
 * which renamed it or changed its parameters), so that the replacement is reviewed again.
 *
 * @version $Id$
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Replace
{
    /**
     * @return the name under which the replaced method is kept in the target
     */
    String value();
}
