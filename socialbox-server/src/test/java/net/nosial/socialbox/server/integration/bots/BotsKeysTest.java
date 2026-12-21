package net.nosial.socialbox.server.integration.bots;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.BOTS)
public class BotsKeysTest extends SocialboxTestCase
{
    @Test
    public void testIssueAndRevoke()
    {
        TestUser alice = this.register("alice", this.home);
        BotCreated created = alice.client().bots().create(uniqueName("keys") + "bot", null);
        PeerAddress bot = created.bot().address();
        List<BotKey> keys = parallel(3, index -> alice.client().bots().issueKey(bot));
        for(BotKey key : keys)
        {
            assertEquals(bot, this.track(SocialboxClient.builder().bot(key).connect()).getSelf().address());
        }

        assertEquals(4, alice.client().bots().get(bot).keys().size());
        TypedKey revoked = BotsMethods.identity(keys.getFirst()).signingKeyPair().publicKey();
        assertTrue(alice.client().bots().revokeKey(bot, revoked));
        assertThrows(RuntimeException.class, () -> this.track(SocialboxClient.builder().bot(keys.getFirst()).connect()).getSelf());
        assertError(StandardError.NOT_FOUND, () -> alice.client().bots().revokeKey(bot, revoked));
        assertTrue(alice.client().bots().get(bot).keys().stream().noneMatch(revoked::equals));
        assertEquals(bot, this.track(SocialboxClient.builder().bot(keys.get(1)).connect()).getSelf().address());
    }

    @Test
    public void testOnlyTheOwnerHoldsKeys()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        BotCreated created = alice.client().bots().create(uniqueName("guarded") + "bot", null);
        PeerAddress bot = created.bot().address();
        TypedKey first = BotsMethods.identity(created.key()).signingKeyPair().publicKey();

        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().issueKey(bot));
        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().revokeKey(bot, first));
        assertError(StandardError.NOT_FOUND, () -> alice.client().bots().revokeKey(bot, mallory.client().getIdentityKeyPair().publicKey()));
        assertEquals(bot, this.track(SocialboxClient.builder().bot(created.key()).connect()).getSelf().address());

        alice.client().bots().delete(bot);
        assertThrows(RuntimeException.class, () -> this.track(SocialboxClient.builder().bot(created.key()).connect()).getSelf());
    }
}
