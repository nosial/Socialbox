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

package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.UUID;

public interface SpaceEntryInterface extends SignedInterface
{
    /**
     * Returns the address of the space that contains this entry.
     *
     * @return The space address.
     */
    SpaceAddressInterface space();

    /**
     * Returns this entry's sequence number in the space entry chain.
     *
     * @return The sequence number.
     */
    long seq();

    /**
     * Returns the hash of the previous entry in this space's entry chain.
     *
     * @return The previous entry hash, or an empty byte array when this entry has no predecessor.
     */
    byte[] prev();

    /**
     * Returns the type of this space entry.
     *
     * @return The entry type.
     */
    NamedEnumInterface type();

    /**
     * Returns the peer address of the actor that created or signed this space entry.
     *
     * @return The actor peer address.
     */
    PeerAddress actor();

    /**
     * Returns the peer address this entry applies to, if any.
     *
     * @return The target peer address, or null when the entry is not directed at a specific peer.
     */
    PeerAddress target();

    /**
     * Returns the space role carried by this entry.
     *
     * @return The role, or {@link SpaceRole#VISITOR} when this entry does not grant a role.
     */
    SpaceRole role();

    /**
     * Returns the space permissions carried by this entry, if any.
     *
     * @return The permissions, or an empty list when this entry does not grant or change permissions.
     */
    List<SpacePermission> permissions();

    /**
     * Returns the space settings carried by this entry, if any.
     *
     * @return The settings, or null when this entry does not include settings.
     */
    SpaceSettingsInterface settings();

    /**
     * Returns the UUID of the item this entry applies to, if any.
     *
     * @return The item UUID, or null when the entry is not associated with a specific item.
     */
    UUID itemUuid();

    /**
     * Returns the time until which this entry applies. A value of zero indicates that no end time is set; non-zero values
     * are used only by entries whose type supports expiration, such as bans or mutes.
     *
     * @return The expiration time, or zero when no expiration is set.
     */
    long until();

    /**
     * Returns a private space's commitment to the keys of the epoch a CREATE or REKEY starts, empty on every other entry.
     *
     * @return The commitment, possibly empty.
     */
    byte[] epochKeys();

    long time();

    /**
     * Returns the bytes an entry's signature covers.
     *
     * @param label The space's entry label.
     * @param entry The entry.
     * @return The bytes.
     */
    static byte[] tbs(DomainLabel label, SpaceEntryInterface entry)
    {
        LpWriter writer = LpWriter.label(label)
                .str(entry.space())
                .integer(entry.seq())
                .lp(entry.prev())
                .str(entry.type())
                .str(entry.actor())
                .str(entry.target())
                .str(entry.role())
                .integer(entry.permissions().size());
        entry.permissions().forEach(writer::str);
        writer.bool(entry.settings() != null);
        if(entry.settings() != null)
        {
            entry.settings().writeTo(writer);
        }

        return writer.uuid(entry.itemUuid()).integer(entry.time()).integer(entry.until()).lp(entry.epochKeys()).key(entry.signer()).toByteArray();
    }

    /**
     * Returns whether an entry has a sane shape.
     *
     * @param entry The entry.
     * @param unknown The type's unknown constant.
     * @return True if well formed.
     */
    static boolean isWellFormed(SpaceEntryInterface entry, NamedEnumInterface unknown)
    {
        String type = entry.type() == null ? null : ((Enum<?>) entry.type()).name();
        return entry.space() != null && entry.seq() >= 0 && type != null && entry.type() != unknown && entry.actor() != null &&
                !entry.actor().isHost() && (entry.seq() == 0) == (entry.prev().length == 0) && (entry.settings() == null || entry.settings().isValid()) &&
                (entry.itemUuid() == null || Uuids.isValid(entry.itemUuid())) && entry.until() >= 0 &&
                (entry.until() == 0 || type.equals("BAN") || type.equals("MUTE")) &&
                (entry.epochKeys().length == 0 || (entry.epochKeys().length == SpaceCryptography.EPOCH_KEYS_LENGTH && (type.equals("CREATE") || type.equals("REKEY"))));
    }
}
