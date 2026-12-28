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

package net.nosial.socialbox.client.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.contacts.TrustGrant;

/**
 * How the account relates to a peer, from what its own devices hold; nothing here comes from a server.
 *
 * @param peer The peer.
 * @param tier The tier.
 * @param contact The contact, null for an unknown peer.
 * @param issued The trust grant this account handed the peer, null if none.
 * @param held The trust grant the peer handed this account, null if none (whether it still holds is {@code check}).
 */
public record Relationship(PeerAddress peer, Tier tier, Contact contact, TrustGrant issued, TrustGrant held)
{
    /**
     * The tiers of a relationship.
     */
    public enum Tier
    {
        /**
         * Seen only, so kept in the device's bounded peer cache and never synced.
         */
        UNKNOWN,

        /**
         * A contact, added by direct interaction.
         */
        KNOWN,

        /**
         * A contact the user verified and handed a trust grant.
         */
        TRUSTED,

        /**
         * Blocked, contact or not.
         */
        BLOCKED
    }
}
