package net.nosial.socialbox.server.objects;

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
                parseFlags(resultSet.getString("flags"), resultSet.getString("username")), resultSet.getLong("created"), resultSet.getLong("updated"),
                resultSet.getBoolean("discoverable"), resultSet.getBytes("reach_key"));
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
     * Parses stored peer flags. The administrator flag is never taken from storage. It comes from the configuration
     * alone (management function set), so it is set exactly for the accounts it names.
     *
     * @param value The comma separated flags.
     * @param username The account's username.
     * @return The flags.
     */
    private static Set<PeerFlag> parseFlags(String value, String username)
    {
        Set<PeerFlag> flags = EnumSet.noneOf(PeerFlag.class);
        if(value != null && !value.isBlank())
        {
            Arrays.stream(value.split(",")).map(String::trim).filter(flag -> !flag.isEmpty()).map(PeerFlag::valueOf).forEach(flags::add);
        }

        flags.remove(PeerFlag.ADMINISTRATOR);
        if(Administrators.isListed(username))
        {
            flags.add(PeerFlag.ADMINISTRATOR);
        }

        return Set.copyOf(flags);
    }
}
