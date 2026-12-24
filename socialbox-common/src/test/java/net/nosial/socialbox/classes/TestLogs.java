package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

import java.util.List;

public final class TestLogs
{
    public static List<AccountLogEntry> start(PeerAddress address, SigningKeyPair account, SigningKeyPair recovery)
    {
        AccountLogEntry genesis = AccountLogEntry.genesis(address, account, SyncCryptography.accountKexKeyPair(address, account).publicKey());
        AccountState state = AccountState.replay(address, List.of(genesis));
        return List.of(genesis, AccountLogEntry.create(state, address, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey(), null, null, account));
    }

    public static AccountState registered(PeerAddress address, SigningKeyPair account)
    {
        return AccountState.replay(address, start(address, account, SigningKeyPair.generate()));
    }
}
