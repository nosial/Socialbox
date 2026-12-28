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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.objects.SessionInfo;

/**
 * The body of the server's finish. It travels sealed either way, so nobody on the path learns why a session was refused.
 *
 * @param session The session, null if it was refused.
 * @param error Why it was refused, null otherwise.
 */
public record FinishResult(SessionInfo session, Failure error)
{
    /**
     * Why a session was refused.
     *
     * @param code The standard error's code.
     * @param message The message.
     * @param data Structured data, may be null.
     */
    public record Failure(int code, String message, Object data)
    {
    }
}
