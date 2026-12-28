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

package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * A local account.
 *
 * @param uuid The account identifier.
 * @param username The username.
 * @param accountKey The account public key.
 * @param status The account status.
 * @param flags The peer flags.
 * @param created When the account was created, in milliseconds.
 * @param updated When the account was last updated, in milliseconds.
 * @param discoverable Whether anyone may resolve the account and write to it without a reach pass
 * @param reachKey The key the account's reach passes are checked with, null for an account without one.
 */
public record AccountRow(UUID uuid, String username, TypedKey accountKey, AccountStatus status, Set<PeerFlag> flags,
                         long created, long updated, boolean discoverable, byte[] reachKey)
{
    /**
     * Reads a record from a {@code peers} row.
     *
     * @param resultSet The result set positioned on the row.
     * @return The record.
     * @throws SQLException If reading fails.
     */
    public static AccountRow fromResultSet(ResultSet resultSet) throws SQLException
    {
        return new AccountRow(UUID.fromString(resultSet.getString("uuid")), resultSet.getString("username"),
                TypedKey.parse(resultSet.getString("account_key")), AccountStatus.valueOf(resultSet.getString("status")),
                parseFlags(resultSet.getString("flags"), resultSet.getString("username"),
                        UUID.fromString(resultSet.getString("uuid"))), resultSet.getLong("created"), resultSet.getLong("updated"),
                resultSet.getBoolean("discoverable"), openReachKey(UUID.fromString(resultSet.getString("uuid")), resultSet.getBytes("reach_key")));
    }

    /**
     * Seals a reach key for storage, so a leaked database makes no passes.
     *
     * @param uuid The account it belongs to.
     * @param reachKey The key, may be null.
     * @return The sealed key, null for none.
     */
    public static byte[] sealReachKey(UUID uuid, byte[] reachKey)
    {
        return reachKey == null ? null : Cryptography.seal(ServerIdentity.getInternalKey(), reachKey, LpWriter.label(DomainLabel.REACH_KEY).uuid(uuid).toByteArray());
    }

    /**
     * Unseals a reach key for the specified account identified by its UUID, using the given sealed key.
     * In case the sealed key cannot be unsealed (e.g., due to missing or invalid host key), this method returns null.
     *
     * @param uuid The UUID of the account the sealed key belongs to.
     * @param sealed The sealed reach key to be unsealed, or null if no reach key is available.
     * @return The unsealed reach key as a byte array, or null if the unsealing process fails or the input is null.
     */
    private static byte[] openReachKey(UUID uuid, byte[] sealed)
    {
        try
        {
            return sealed == null ? null : ServerIdentity.unseal(sealed, LpWriter.label(DomainLabel.REACH_KEY).uuid(uuid).toByteArray());
        }
        catch(CryptographyException e)
        {
            // The host key it was sealed under is gone. The account goes on, and its devices are given a new key when they ask
            return null;
        }
    }

    /**
     * Returns the account's address on this server.
     *
     * @return The address.
     */
    public PeerAddress getAddress()
    {
        return new PeerAddress(this.username, Configuration.getInstanceConfiguration().domain());
    }

    /**
     * Returns whether the account completed its registration and is in good standing.
     *
     * @return True if active.
     */
    public boolean isActive()
    {
        return this.status == AccountStatus.ACTIVE;
    }

    /**
     * Parses stored peer flags. The administrator flag is never taken from these flags. It follows who
     * administers the server (management function set).
     *
     * @param value The comma separated flags.
     * @param username The account's username.
     * @param uuid The account.
     * @return The flags.
     */
    private static Set<PeerFlag> parseFlags(String value, String username, UUID uuid)
    {
        Set<PeerFlag> flags = EnumSet.noneOf(PeerFlag.class);
        if(value != null && !value.isBlank())
        {
            Arrays.stream(value.split(",")).map(String::trim).filter(flag -> !flag.isEmpty()).map(PeerFlag::valueOf).forEach(flags::add);
        }

        flags.remove(PeerFlag.ADMINISTRATOR);
        if(Administrators.isListed(username) || Administrators.isPromoted(uuid))
        {
            flags.add(PeerFlag.ADMINISTRATOR);
        }

        return Set.copyOf(flags);
    }
}
