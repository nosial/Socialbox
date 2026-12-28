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

package net.nosial.socialbox.enums;

public enum AuthorStatus
{
    /**
     * The author's account log shows the session that signed it.
     */
    VERIFIED,

    /**
     * The author's account is gone, and it is shown that the session that signed it was the account's. Someone else may
     * hold the address now or later, so clients offer neither a profile nor a reply.
     */
    DELETED,

    /**
     * The author signed it, and names another log of the space than this reader is served. Either the origin or the author
     * lies about the log.
     */
    WITNESS_INVALID,

    /**
     * The author cannot be found and nothing shows whose session signed it. The account may be deleted, hidden, or never
     * have written this, and clients say so.
     */
    UNCONFIRMED,

    /**
     * The author's server cannot be reached now, so it is checked again later.
     */
    UNAVAILABLE;

    /**
     * Returns whether the author is shown to have written it. Anything else is inert, which means it is shown as plain text
     * and its edits, deletions, reactions and votes do not count.
     *
     * @return True for VERIFIED, DELETED and WITNESS_INVALID.
     */
    public boolean isProven()
    {
        return this == VERIFIED || this == DELETED || this == WITNESS_INVALID;
    }

    /**
     * Returns the weaker of two statuses, for content that rests on two signatures.
     *
     * @param first A status, null for none.
     * @param second A status, null for none.
     * @return The weaker one, null if either is null.
     */
    public static AuthorStatus weaker(AuthorStatus first, AuthorStatus second)
    {
        return first == null || second == null ? null : first.compareTo(second) >= 0 ? first : second;
    }
}
