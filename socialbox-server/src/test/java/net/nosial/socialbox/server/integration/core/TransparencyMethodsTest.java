package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TransparencyMethodsTest extends SocialboxTestCase
{
    @Test
    public void testProofsHold()
    {
        TestUser user = this.register("proved", this.home);
        AccountLogHead head = user.client().resolveAccountState(user.address()).getHead();
        for(SocialboxClient caller : List.of(user.client(), this.register("stranger", this.remote).client().forDomain(this.home),
                this.anonymous(this.home, TransportType.TCP), this.anonymous(this.home, TransportType.HTTP)))
        {
            TransparencyProof proof = eventually(() -> proof(caller, user.address(), 0), found -> found.seq() == head.seq());
            assertTrue(Transparency.verify(proof, user.address(), 0, null), "the proof does not hold");
            assertArrayEquals(head.hash(), proof.hash());
            assertEquals(this.home, proof.head().domain());
        }
    }

    @Test
    public void testHistoriesExtend()
    {
        TestUser user = this.register("history", this.remote);
        TransparencyProof first = eventually(() -> proof(user.client(), user.address(), 0), found -> found.seq() >= 0);
        AccountState state = user.client().resolveAccountState(user.address());
        user.client().settings().appendAccountLog(List.of(user.identity().addSession(state, SessionIdentity.generate(user.address()))));
        TransparencyProof second = eventually(() -> proof(user.client(), user.address(), first.head().size()), found -> found.seq() == state.getSeq() + 1);

        long from = first.head().size();
        long to = second.head().size();
        assertTrue(to > from);
        assertTrue(Transparency.verify(second, user.address(), from, first.head().historyRoot()));
        List<byte[]> consistency = List.of(user.client().call(StandardMethod.TRANSPARENCY_GET_CONSISTENCY, AbstractMethods.parameters("from", from,
                "to", to), byte[][].class));
        assertTrue(MerkleLog.verifyConsistency(from, to, first.head().historyRoot(), second.head().historyRoot(), consistency));

        assertRefused(Set.of(StandardError.NOT_FOUND), () -> consistency(user.client(), to, from));
        assertRefused(Set.of(StandardError.NOT_FOUND), () -> consistency(user.client(), from, Long.MAX_VALUE));
        assertRefused(Set.of(StandardError.NOT_FOUND, StandardError.RPC_INVALID_ARGUMENTS), () -> consistency(user.client(), 0, to));
        assertRefused(Set.of(StandardError.NOT_FOUND, StandardError.RPC_INVALID_ARGUMENTS), () -> consistency(user.client(), -5, to));
    }

    @Test
    public void testHiddenLooksUnknown()
    {
        TestUser hidden = this.registerHidden("hidden", this.third);
        PeerAddress ghost = randomAddress("ghost", this.third);
        for(SocialboxClient caller : List.of(this.register("stranger", this.third).client(), this.anonymous(this.third, TransportType.HTTP)))
        {
            SocialboxException real = assertThrows(SocialboxException.class, () -> proof(caller, hidden.address(), 0));
            SocialboxException none = assertThrows(SocialboxException.class, () -> proof(caller, ghost, 0));
            assertEquals(none.getError(), real.getError());
            assertEquals(none.getMessage(), real.getMessage().replace(hidden.address().toString(), ghost.toString()));
        }

        assertRefused(Set.of(StandardError.NOT_FOUND), () -> proof(hidden.client(), randomAddress("elsewhere", this.fourth), 0));
        assertTrue(Transparency.verify(eventually(() -> proof(hidden.client(), hidden.address(), 0), found -> found.seq() >= 0), hidden.address(), 0,
                null));
    }

    @Test
    public void testHeadsOfOtherDomains()
    {
        TestUser local = this.register("asks", this.home);
        SocialboxClient guest = this.register("guest", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(local.client(), guest))
        {
            TransparencyHead head = head(caller, this.remote);
            assertEquals(this.remote, head.domain());
            assertTrue(head.verifySignature(), "a server passes on only what the domain signed");
            assertEquals(this.home, head(caller, null).domain());
        }

        assertRefused(Set.of(StandardError.FORBIDDEN), () -> head(guest, this.third));
        assertRefused(Set.of(StandardError.FORBIDDEN), () -> head(this.anonymous(this.home, TransportType.TCP), this.remote));
        assertRefused(Set.of(StandardError.RPC_INVALID_ARGUMENTS), () -> head(local.client(), "not a domain"));
        assertRefused(Set.of(StandardError.NOT_FOUND), () -> head(local.client(), "nobody.invalid"));
    }

    private static TransparencyHead head(SocialboxClient caller, String domain)
    {
        return caller.call(StandardMethod.TRANSPARENCY_GET_HEAD, AbstractMethods.parameters("domain", domain), TransparencyHead.class);
    }

    private static TransparencyProof proof(SocialboxClient caller, PeerAddress peer, long knownSize)
    {
        return caller.call(StandardMethod.TRANSPARENCY_GET_PROOF, AbstractMethods.parameters("peer", peer, "known_size", knownSize == 0 ? null : knownSize),
                TransparencyProof.class);
    }

    private static void consistency(SocialboxClient caller, long from, long to)
    {
        caller.call(StandardMethod.TRANSPARENCY_GET_CONSISTENCY, AbstractMethods.parameters("from", from, "to", to), byte[][].class);
    }

    private static void assertRefused(Set<StandardError> expected, org.junit.jupiter.api.function.Executable call)
    {
        SocialboxException e = assertThrows(SocialboxException.class, call);
        assertTrue(expected.contains(e.getError()), e.getError() + " " + e.getMessage());
    }
}
