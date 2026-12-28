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

package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A contact, one record of the sealed {@code core.contacts} collection named by the peer's current address; a move renames it.
 * Contacts double as key pins. Whenever a client sees the peer's account log, the log must carry the pinned account key
 * and extend the pinned head.
 *
 * @param address The peer.
 * @param accountKey The pinned account key.
 * @param pins The heads of the peer's log this account saw and since when, with its recovery key. Null until it was seen.
 * @param trust The trust.
 * @param displayName The name the user gave the contact, may be null.
 * @param notes The user's notes, may be null.
 * @param added When the contact was added (ms).
 * @param updated When it last changed (ms).
 * @param verified When the user verified the account key, 0 if never.
 * @param accountId The peer's account id, null until its log was seen with it.
 * @param addresses Every address the peer held before its current one, oldest first.
 * @param replaced When this account learned that another account holds the address, so this one is gone; 0 otherwise.
 * @param gone When this account learned that nobody holds the address any more; 0 otherwise. The server was shown a head of
 *             the account's log and still did not find it, where an account that is only hidden would have answered.
 */
public record Contact(PeerAddress address, TypedKey accountKey, AccountPins pins, ContactTrust trust, String displayName, String notes, long added,
                      long updated, long verified, byte[] accountId, List<PeerAddress> addresses, long replaced, long gone)
{
    /**
     * Normalizes a missing address history to an empty one.
     */
    public Contact
    {
        addresses = addresses == null ? List.of() : List.copyOf(addresses);
    }

    /**
     * Creates a contact that was not replaced.
     */
    public Contact(PeerAddress address, TypedKey accountKey, AccountPins pins, ContactTrust trust, String displayName, String notes, long added,
                   long updated, long verified, byte[] accountId, List<PeerAddress> addresses)
    {
        this(address, accountKey, pins, trust, displayName, notes, added, updated, verified, accountId, addresses, 0, 0);
    }

    /**
     * Returns the seq of the newest log head seen.
     *
     * @return The seq, 0 if the log was not seen.
     */
    public long logSeq()
    {
        return this.pins == null ? 0 : this.pins.head().seq();
    }

    /**
     * Returns the hash of the newest log head seen.
     *
     * @return The hash, null if the log was not seen.
     */
    public byte[] logHash()
    {
        return this.pins == null ? null : this.pins.head().hash();
    }

    /**
     * Returns whether the contact's account no longer exists, whether or not another one holds its address.
     *
     * @return True if it is gone.
     */
    public boolean isGone()
    {
        return this.gone != 0 || this.isReplaced();
    }

    /**
     * Returns whether another account holds the address now.
     *
     * @return True if the contact's account is gone.
     */
    public boolean isReplaced()
    {
        return this.replaced != 0;
    }

    /**
     * Creates a contact whose account id is not known yet and that never moved.
     */
    public Contact(PeerAddress address, TypedKey accountKey, AccountPins pins, ContactTrust trust, String displayName, String notes, long added, long updated, long verified)
    {
        this(address, accountKey, pins, trust, displayName, notes, added, updated, verified, null, null);
    }
}
