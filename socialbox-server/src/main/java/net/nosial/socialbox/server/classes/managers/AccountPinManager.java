package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.DatabaseConnection;

public final class AccountPinManager
{
    /**
     * Returns the pinned head of a remote account.
     *
     * @param address The account.
     * @return The head, null if the account was never seen.
     */
    public static AccountLogHead getPin(PeerAddress address)
    {
        return DatabaseConnection.queryOne("SELECT seq, hash FROM account_pins WHERE address=?",
                resultSet -> new AccountLogHead(resultSet.getLong("seq"), Base64Url.decode(resultSet.getString("hash"))), address.toString());
    }

    /**
     * Pins a head of a remote account. Callers only pin heads of logs that extend the previous pin; the pin only
     * moves forward, so two concurrent resolves cannot leave the older head pinned.
     *
     * @param address The account.
     * @param head The head.
     */
    public static void setPin(PeerAddress address, AccountLogHead head)
    {
        // seq is assigned last, because the conditions before it compare against the stored value
        DatabaseConnection.update("INSERT INTO account_pins (address, seq, hash, updated) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE " +
                        "hash=IF(VALUES(seq) > seq, VALUES(hash), hash), updated=IF(VALUES(seq) > seq, VALUES(updated), updated), seq=GREATEST(seq, VALUES(seq))",
                address.toString(), head.seq(), Base64Url.encode(head.hash()), System.currentTimeMillis());
    }
}
