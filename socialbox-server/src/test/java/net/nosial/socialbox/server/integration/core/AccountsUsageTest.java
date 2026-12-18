package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.sync.SyncWrite;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountsUsageTest extends SocialboxTestCase
{
    @Test
    public void testUsageIsPerAccount()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        long before = scope(bob.client().getUsage(), "sync").items();
        alice.client().sync().put(IntStream.range(0, 4).mapToObj(i -> new SyncWrite(Cryptography.randomBytes(32), 0, 1,
                new byte[256 + Cryptography.SEAL_OVERHEAD])).toList());

        assertEquals(4, scope(alice.client().getUsage(), "sync").items());
        assertEquals(before, scope(bob.client().getUsage(), "sync").items());
        for(UsageEntry entry : alice.client().getUsage())
        {
            assertTrue(entry.bytes() >= 0 && entry.items() >= 0, entry.toString());
            assertTrue(entry.bytesLimit() == 0 || entry.bytes() <= entry.bytesLimit(), entry.toString());
            assertTrue(entry.itemsLimit() == 0 || entry.items() <= entry.itemsLimit(), entry.toString());
        }
    }

    @Test
    public void testCleanupIsSafeToRepeat()
    {
        TestUser user = this.register("cleanup", this.remote);
        user.client().sync().put(List.of(new SyncWrite(Cryptography.randomBytes(32), 0, 1, new byte[256 + Cryptography.SEAL_OVERHEAD])));
        long live = scope(user.client().getUsage(), "sync").items();

        user.client().requestCleanup();
        CleanupResult again = user.client().requestCleanup(CleanupScope.values());
        assertTrue(again.freed().stream().allMatch(freed -> freed.items() == 0), again.toString());
        assertEquals(live, scope(again.usage(), "sync").items());
        assertEquals(live, scope(user.client().getUsage(), "sync").items());
        assertEquals(1, user.client().sync().list(0, null).items().size());

        CleanupResult unknown = user.client().requestCleanup(CleanupScope.UNKNOWN);
        assertNotNull(unknown.usage());
    }

    @Test
    public void testOnlyAccountsClean()
    {
        TestUser visitor = this.register("visitor", this.third);
        SocialboxClient remote = visitor.client().forDomain(this.home);
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        assertTrue(remote.getUsage().isEmpty());
        assertNoAccountRefusal(remote::requestCleanup);
        assertNoAccountRefusal(anonymous::requestCleanup);
        assertNoAccountRefusal(anonymous::getUsage);
    }

    private static UsageEntry scope(List<UsageEntry> usage, String scope)
    {
        return usage.stream().filter(entry -> entry.scope().equals(scope)).findFirst().orElseThrow(() -> new AssertionError("no " + scope + " usage"));
    }
}
