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

package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.server.classes.rpc.RequestContext;

public interface MethodInterface<P extends Record & MethodParametersInterface<R>, R>
{
    /**
     * Executes the method.
     *
     * @param context The request context.
     * @param parameters The bound parameters.
     * @return The result.
     * @throws SocialboxException If the request fails.
     */
    R execute(RequestContext context, P parameters);
}
