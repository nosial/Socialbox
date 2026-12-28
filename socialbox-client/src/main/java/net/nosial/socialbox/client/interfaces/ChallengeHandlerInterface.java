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

package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.Challenge;

@FunctionalInterface
public interface ChallengeHandlerInterface
{
    /**
     * Answers a challenge.
     *
     * @param challenge The challenge, describing the input it needs.
     * @return The answer (for password inputs the plain password, which the client never sends as is), or null to
     *         skip an optional challenge or give up on a required one.
     */
    String answer(Challenge challenge);

    /**
     * Called with the outcome of an answer.
     *
     * @param challenge The challenge.
     * @param accepted Whether the server accepted the answer.
     */
    default void onResult(Challenge challenge, boolean accepted)
    {
    }
}
