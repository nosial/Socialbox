package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.DatabaseConnection;

public final class AccountPinManager
{
    /**
     * What this server keeps of a remote account's log.
     *
     * @param pins The heads it held and since when.
     * @param accountId The account id of the log.
     */
    public record Pin(AccountPins pins, byte[] accountId)
    {
    }

    /**
     * Returns what is pinned of a remote account.
     *
     * @param address The account.
     * @return The pin, null if the account was never seen.
     */
    public static Pin getPin(PeerAddress address)
    {
        return DatabaseConnection.queryOne("SELECT pins, account_id FROM account_pins WHERE address=?",
                resultSet -> new Pin(Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("pins"), AccountPins.class),
                        Base64Url.decode(resultSet.getString("account_id"))), address.toString());
    }

    /**
     * Pins a newer head of a remote account. Callers only pin logs that extend the previous pin. The pin only
     * moves forward, so two concurrent resolves cannot leave the older head pinned.
     *
     * @param address The account.
     * @param pins The pins with the newer head.
     * @param accountId The account id of the log.
     */
    public static void setPin(PeerAddress address, AccountPins pins, byte[] accountId)
    {
        // seq is assigned last, because the conditions before it compare against the stored value. Only a pin of the
        // same account moves; another account's is replaced with replacePin
        DatabaseConnection.update("INSERT INTO account_pins (address, seq, pins, account_id, updated) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE " +
                        "pins=IF(VALUES(seq) > seq AND account_id=VALUES(account_id), VALUES(pins), pins), " +
                        "updated=IF(VALUES(seq) > seq AND account_id=VALUES(account_id), VALUES(updated), updated), " +
                        "seq=IF(account_id=VALUES(account_id), GREATEST(seq, VALUES(seq)), seq)",
                address.toString(), pins.head().seq(), Codec.encode(Encoding.MSGPACK, pins), Base64Url.encode(accountId), System.currentTimeMillis());
    }

    /**
     * Pins a log in place of the one pinned before, either because the recovery key replaced part of it, or because the earlier account
     * at the address is gone.
     *
     * @param address The account.
     * @param pins The new pins.
     * @param accountId The account id of the log.
     */
    public static void replacePin(PeerAddress address, AccountPins pins, byte[] accountId)
    {
        DatabaseConnection.update("REPLACE INTO account_pins (address, seq, pins, account_id, updated) VALUES (?, ?, ?, ?, ?)",
                address.toString(), pins.head().seq(), Codec.encode(Encoding.MSGPACK, pins), Base64Url.encode(accountId), System.currentTimeMillis());
    }
}
