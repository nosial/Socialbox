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

import net.nosial.socialbox.server.classes.rpc.MethodChain;
import net.nosial.socialbox.server.objects.MethodCall;

public interface MethodHandlerInterface
{
    /**
     * Handles a call of a method. The handler runs the rest of the chain (later plugins' handlers, then the method
     * itself) with {@link MethodChain#proceed()}, or with other parameters through {@link MethodChain#proceed(Record)}.
     * It may act before, change the result after, or answer without proceeding to replace the method. Errors are
     * thrown as {@link net.nosial.socialbox.exceptions.SocialboxException} with a standard error; anything else
     * answers the caller with INTERNAL_SERVER_ERROR.
     *
     * @param call The call.
     * @param next The rest of the chain.
     * @return The result, of the method's result type.
     */
    Object handle(MethodCall call, MethodChain next);
}
