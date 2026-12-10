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
package org.xwiki.store.hibernate.internal.mixin;

import java.lang.reflect.Type;

import org.hibernate.query.sqm.produce.function.ArgumentTypesValidator;
import org.hibernate.query.sqm.produce.function.FunctionParameterType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.xwiki.store.hibernate.internal.patcher.Mixin;
import org.xwiki.store.hibernate.internal.patcher.Original;
import org.xwiki.store.hibernate.internal.patcher.Replace;

/**
 * Let the HQL string functions accept {@code CLOB} arguments, like Hibernate 5 did.
 * <p>
 * Hibernate 6+ checks the type of the arguments of the HQL functions before generating the SQL, and the functions
 * expecting a string ({@code upper}, {@code lower}, {@code trim}, {@code substring}, {@code locate}, {@code replace},
 * {@code left}, etc., declared with {@link FunctionParameterType#STRING}) reject the attributes mapped to a
 * {@code CLOB} ({@link JdbcType#isStringLikeExcludingClob()}). Hibernate 5 didn't check the arguments and left the
 * decision to the database. The large text properties of XWiki (the content of the documents, the large string
 * properties of the objects, etc.) are mapped to a {@code CLOB} on Oracle, which accepts these functions on a
 * {@code CLOB}, and queries such as {@code upper(doc.content) like :keywords} are used in many places, including wiki
 * pages and extensions (which can't easily be all migrated to {@code function('upper', doc.content)} or native
 * queries). With Hibernate 7 they would fail on Oracle with:
 * <p>
 * {@code FunctionArgumentException: Parameter 1 of function 'upper()' has type 'STRING', but argument is of type
 * 'java.lang.String' mapped to 'CLOB'}
 * <p>
 * The {@link FunctionParameterType#STRING} parameters accept what the {@link FunctionParameterType#STRING_OR_CLOB}
 * ones accept, which means that a function which is not supported on a {@code CLOB} by the database fails when the
 * database executes it, like with Hibernate 5. The other parameter types keep the Hibernate check.
 * <p>
 * This behavior is rejected by Hibernate on purpose (some databases don't support these functions on a {@code CLOB},
 * see <a href="https://hibernate.atlassian.net/browse/HHH-15264">HHH-15264</a> and
 * <a href="https://hibernate.atlassian.net/browse/HHH-18954">HHH-18954</a>). This mixin can be removed if Hibernate
 * lets the dialect decide which functions accept its long string types (requested in
 * <a href="https://hibernate.atlassian.net/browse/HHH-21335">HHH-21335</a>), and the Oracle dialect accepts them.
 * {@link JdbcType#isStringLikeExcludingClob()} is only used by this check in Hibernate 7.4, so changing the check
 * doesn't impact anything else.
 *
 * @version $Id$
 */
@Mixin(target = ArgumentTypesValidator.class)
public final class ArgumentTypesValidatorMixin
{
    private ArgumentTypesValidatorMixin()
    {
    }

    /**
     * Replaces {@code ArgumentTypesValidator#isCompatible(FunctionParameterType, JdbcType, Type)}, used to check each
     * argument of the HQL functions.
     *
     * @param type the expected type of the parameter
     * @param jdbcType the JDBC type of the argument
     * @param javaType the Java type of the argument
     * @return true if the argument is accepted
     */
    @Replace("isCompatibleHibernate")
    private static boolean isCompatible(FunctionParameterType type, JdbcType jdbcType, Type javaType)
    {
        if (type == FunctionParameterType.STRING) {
            return isCompatibleHibernate(FunctionParameterType.STRING, jdbcType, javaType)
                || isCompatibleHibernate(FunctionParameterType.STRING_OR_CLOB, jdbcType, javaType);
        }

        return isCompatibleHibernate(type, jdbcType, javaType);
    }

    /**
     * The Hibernate implementation of {@code ArgumentTypesValidator#isCompatible(FunctionParameterType, JdbcType,
     * Type)}, kept in the patched class under this name.
     *
     * @param type the expected type of the parameter
     * @param jdbcType the JDBC type of the argument
     * @param javaType the Java type of the argument
     * @return true if the argument is accepted
     */
    @Original
    private static boolean isCompatibleHibernate(FunctionParameterType type, JdbcType jdbcType, Type javaType)
    {
        throw new UnsupportedOperationException("Replaced by the original Hibernate method when patching");
    }
}
