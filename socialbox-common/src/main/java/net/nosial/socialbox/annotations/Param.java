/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds a parameter of an RPC request to a component of a method's parameter record, and declares its limits. The
 * binder rejects values outside them with RPC_INVALID_ARGUMENTS before the method runs, so methods never see an
 * oversized string, list or number.
 * <pre>
 *     public record InboxList({@literal @}Param(value = "after", required = false, min = 0) Long after,
 *                            {@literal @}Param(value = "limit", required = false, min = 1) Integer limit)
 *             implements MethodParametersInterface&lt;CursorPage&lt;InboxItem&gt;&gt; {}
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface Param
{
    /**
     * The parameter name in the request.
     *
     * @return The parameter name.
     */
    String value();

    /**
     * Whether the parameter must be present (and not null).
     *
     * @return True if required.
     */
    boolean required() default true;

    /**
     * The longest accepted string, or binary value in bytes; -1 for no limit beyond the frame size.
     *
     * @return The maximum length.
     */
    int maxLength() default -1;

    /**
     * The most accepted elements of a list or entries of a map; -1 for no limit beyond the frame size.
     *
     * @return The maximum number of items.
     */
    int maxItems() default -1;

    /**
     * The smallest accepted number.
     *
     * @return The minimum.
     */
    long min() default Long.MIN_VALUE;

    /**
     * The largest accepted number.
     *
     * @return The maximum.
     */
    long max() default Long.MAX_VALUE;
}
