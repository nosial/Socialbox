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

package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * Whether a received message is what its sender signed, checked by this client against the sender's account log.
 *
 * @param status The outcome.
 * @param reason Why it is not verified, null when verified.
 * @param signer The session key that signed the stamp, null if none could be read.
 * @param logSeq The seq of the sender's log head it was checked against, -1 if not checked. An invalid message with one is
 *               signed by a key that the account created at the address since does not have.
 */
public record MessageVerification(Status status, String reason, TypedKey signer, long logSeq)
{
    /**
     * Returns whether the message is verified.
     *
     * @return True if verified.
     */
    public boolean isVerified()
    {
        return this.status == Status.VERIFIED;
    }

    /**
     * The outcome of a verification.
     */
    public enum Status
    {
        /**
         * Signed by a session of the sender and addressed to this account; nothing was altered.
         */
        VERIFIED,

        /**
         * The sender's account log does not extend the pinned one: the sender's keys changed and the user must
         * decide.
         */
        KEY_CHANGED,

        /**
         * Another account holds the sender's address than the one seen there before: that one was deleted, not moved.
         * It is not a key change, and the sender is a stranger until the user takes it as the contact.
         */
        ACCOUNT_REPLACED,

        /**
         * The sender's account cannot be found, so nothing shows any more who sent it. The account was deleted, or it is
         * hidden and never signed this. Clients show the text and say so, and load no attachments, links or buttons of it.
         */
        ACCOUNT_GONE,

        /**
         * Opening the message showed that the sender's account signed it and is gone now, by the standing inside it.
         * Clients show it as genuine and say that the account is gone.
         */
        DELETED,

        /**
         * This account holds evidence that a server showed it two account logs, or a domain two transparency histories,
         * that cannot both be true. Only signed data this device fetched itself counts, never what a sender claims.
         */
        FORKED,

        /**
         * What the sender says it saw (its witness) disagrees with what this account sees, and nothing proves which side
         * lies. Either the sender or a server in between does, so clients show it against the sender and never blame a
         * server for it
         */
        WITNESS_INVALID,

        /**
         * The sender's log could not be fetched right now; try again later.
         */
        UNAVAILABLE,

        /**
         * Forged, altered, misaddressed or malformed. Clients show it as such, or hide it.
         */
        INVALID
    }
}
