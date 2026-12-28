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

package net.nosial.socialbox.server.annotations;

import net.nosial.socialbox.server.enums.RateLimitScope;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(RateLimits.class)
public @interface RateLimit
{
    /**
     * What the limit counts by.
     *
     * @return The scope.
     */
    RateLimitScope scope() default RateLimitScope.ACCOUNT;

    /**
     * How many calls the budget holds.
     *
     * @return The number of calls.
     */
    int permits();

    /**
     * How long it takes to refill the whole budget, in seconds.
     *
     * @return The refill period.
     */
    int seconds();
}
