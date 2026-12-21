package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PeerCacheTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("alice@example.com");

    @Test
    public void testAnotherAccountIsNotAKeyChange()
    {
        PeerCache cache = new PeerCache(16, 60_000);
        AccountState first = genesis();
        assertFalse(cache.observe(first).replaced());
        assertFalse(cache.observe(first).keyChanged());

        PeerCache.Entry entry = cache.observe(genesis());
        assertTrue(entry.replaced());
        assertFalse(entry.keyChanged());
        assertTrue(cache.observe(cache.get(ADDRESS).state()).replaced());
    }

    private static AccountState genesis()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        return AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey())));
    }
}
