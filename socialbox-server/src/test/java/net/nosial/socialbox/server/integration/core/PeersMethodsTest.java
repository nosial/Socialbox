package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PeersMethodsTest extends SocialboxTestCase
{
    @Test
    public void testBatchKeepsOrder()
    {
        List<PeerAddress> visible = parallel(5, index -> this.register("shown", this.home)).stream().map(TestUser::address).toList();
        List<PeerAddress> hidden = parallel(3, index -> this.registerHidden("hidden", this.home)).stream().map(TestUser::address).toList();
        List<PeerAddress> asked = new ArrayList<>(visible);
        asked.addAll(hidden);
        IntStream.range(0, 3).forEach(i -> asked.add(randomAddress("ghost", this.home)));
        Collections.shuffle(asked, new Random(asked.hashCode()));

        for(SocialboxClient caller : List.of(this.register("caller", this.home).client(), this.anonymous(this.home, TransportType.TCP),
                this.register("visitor", this.remote).client().forDomain(this.home)))
        {
            List<Peer> answers = resolveMany(caller, asked);
            assertEquals(asked.size(), answers.size());
            for(int i = 0; i < asked.size(); i++)
            {
                if(visible.contains(asked.get(i)))
                {
                    assertEquals(asked.get(i), answers.get(i).address(), "answer " + i + " is out of place");
                }
                else
                {
                    assertNull(answers.get(i), "answer " + i + " shows a hidden or unknown address");
                }
            }
        }
    }

    @Test
    public void testMalformedBatches()
    {
        TestUser user = this.register("batch", this.remote);
        SocialboxClient caller = this.anonymous(this.remote, TransportType.HTTP);
        PeerAddress upper = PeerAddress.parse(user.address().toString().toUpperCase(Locale.ROOT));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> resolveMany(caller, List.of(user.address(), user.address())));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> resolveMany(caller, List.of(user.address(), upper)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> resolveMany(caller, IntStream.range(0, 101).mapToObj(i ->
                randomAddress("many", this.remote)).toList()));

        ContactLink link = user.client().contacts().createLink();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> caller.call(StandardMethod.PEERS_RESOLVE_MANY, AbstractMethods.parameters("peers",
                List.of(user.address()), "passes", List.of(link.pass(), link.pass())), Peer[].class));
        assertTrue(resolveMany(caller, List.of()).isEmpty());
    }

    @Test
    public void testAcrossDomains()
    {
        List<TestUser> users = this.registerAcross("spread", 8);
        TestUser hidden = this.registerHidden("hidden", this.fourth);
        List<PeerAddress> asked = new ArrayList<>(users.stream().map(TestUser::address).toList());
        asked.add(3, hidden.address());
        asked.add(users.getFirst().address());
        List<Peer> answers = this.register("asker", this.third).client().resolvePeers(asked);
        assertEquals(asked.size(), answers.size());
        for(int i = 0; i < asked.size(); i++)
        {
            if(asked.get(i).equals(hidden.address()))
            {
                assertNull(answers.get(i));
            }
            else
            {
                assertEquals(asked.get(i), answers.get(i).address());
            }
        }
    }

    @Test
    public void testOneAnswerForEveryone()
    {
        TestUser user = this.register("single", this.third);
        Set<SocialboxClient> callers = Set.of(user.client(), this.register("local", this.third).client(), this.register("remote", this.home).client(),
                this.anonymous(this.third, TransportType.TCP), this.anonymous(this.third, TransportType.HTTP));
        for(SocialboxClient caller : callers)
        {
            Peer peer = caller.resolvePeer(user.address());
            assertEquals(user.address(), peer.address());
            assertEquals(user.identity().accountKeyPair().publicKey(), peer.accountKey());
        }
    }

    private static List<Peer> resolveMany(SocialboxClient caller, List<PeerAddress> peers)
    {
        return Arrays.asList(caller.call(StandardMethod.PEERS_RESOLVE_MANY, AbstractMethods.parameters("peers", peers), Peer[].class));
    }
}
