package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class ContactRequestTest extends SocialboxTestCase
{
    private static final int REQUESTS_PER_PAIR = 3;
    private static final int REQUESTS_PER_SENDER = 50;

    @Test
    public void testHiddenAccountsConnectByRequest()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.registerHidden("bob", this.remote);
        assertError(StandardError.PEER_NOT_FOUND, () -> alice.client().resolvePeer(bob.address()));
        assertError(StandardError.PEER_NOT_FOUND, () -> bob.client().resolvePeer(alice.address()));

        alice.client().contacts().request(bob.address(), "It's Alice from the conference");
        MailboxEntry request = this.awaitRequest(bob);
        assertTrue(bob.client().inbox().listEntries(MailFolder.INVITATIONS).stream()
                .anyMatch(entry -> entry.item().itemUuid().equals(request.item().itemUuid())));
        assertEquals(PeerAddress.host(this.remote), request.stamp().sender());

        assertEquals(alice.address(), bob.client().contacts().acceptRequest(request));
        assertTrue(bob.client().contacts().listRequests().isEmpty());

        eventually(() ->
        {
            alice.client().inbox().sync();
            return alice.client().contacts().held(bob.address());
        }, held -> held != null);
        assertEquals(bob.address(), alice.client().resolvePeer(bob.address()).address());
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Glad you accepted"));
        eventually(() -> bob.client().inbox().sync(), entries -> entries.stream().anyMatch(entry -> entry.summary() != null &&
                "Hi".equals(entry.summary().subject())));
        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Re: Hi", "Likewise"));
        eventually(() -> alice.client().inbox().sync(), entries -> entries.stream().anyMatch(entry -> entry.summary() != null &&
                "Re: Hi".equals(entry.summary().subject())));
    }

    @Test
    public void testAnswerTellsNothing()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser held = this.registerHidden("held", this.home);
        TestUser refusing = this.registerHidden("refusing", this.home);
        TestUser blocking = this.registerHidden("blocking", this.home);
        PeerAddress nobody = randomAddress("nobody", this.home);
        refusing.client().inbox().setSettings(new InboxSettings(true, true, false, true));
        blocking.client().contacts().block(alice.address());

        assertTrue(ask(alice, held.address(), passFor(alice, held.address(), alice.client().getIdentityKeyPair()), null));
        assertTrue(ask(alice, nobody, passFor(alice, nobody, alice.client().getIdentityKeyPair()), null));
        assertTrue(ask(alice, refusing.address(), passFor(alice, refusing.address(), alice.client().getIdentityKeyPair()), null));
        assertTrue(ask(alice, blocking.address(), passFor(alice, blocking.address(), alice.client().getIdentityKeyPair()), null));
        assertTrue(ask(alice, held.address(), passFor(alice, nobody, alice.client().getIdentityKeyPair()), null));
        assertError(StandardError.PEER_NOT_FOUND, () -> alice.client().resolvePeer(held.address()));

        this.awaitRequest(held);
        refusing.client().inbox().sync();
        blocking.client().inbox().sync();
        assertTrue(refusing.client().contacts().listRequests().isEmpty());
        assertTrue(blocking.client().contacts().listRequests().isEmpty());
    }

    @Test
    public void testDeclineLeavesRequesterBlind()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.registerHidden("bob", this.home);
        alice.client().contacts().request(bob.address(), null);
        MailboxEntry request = this.awaitRequest(bob);

        bob.client().contacts().declineRequest(request);
        bob.client().inbox().sync();
        assertTrue(bob.client().contacts().listRequests().isEmpty());
        alice.client().inbox().sync();
        assertEquals(null, alice.client().contacts().held(bob.address()));
        assertError(StandardError.PEER_NOT_FOUND, () -> alice.client().resolvePeer(bob.address()));
    }

    @Test
    public void testGrantForAnotherRecipientDropped()
    {
        TestUser mallory = this.registerHidden("mallory", this.remote);
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.registerHidden("carol", this.home);

        ReachPass toCarol = passFor(mallory, carol.address(), mallory.client().getIdentityKeyPair());
        assertTrue(ask(mallory, bob.address(), toCarol, null));
        bob.client().inbox().sync();
        assertTrue(bob.client().contacts().listRequests().isEmpty());
    }

    @Test
    public void testGrantOfAnotherRequesterDropped()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser mallory = this.registerHidden("mallory", this.home);
        TestUser bob = this.registerHidden("bob", this.home);

        ReachPass alices = passFor(alice, bob.address(), alice.client().getIdentityKeyPair());
        assertTrue(ask(mallory, bob.address(), alices, null));
        bob.client().inbox().sync();
        assertTrue(bob.client().contacts().listRequests().isEmpty());
    }

    @Test
    public void testGrantOfRevokedSessionDropped()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.registerHidden("bob", this.home);
        var other = this.signIn(alice.identity());
        other.requireKeyRing();
        SigningKeyPair revoked = other.getIdentityKeyPair();
        alice.client().revokeSession(alice.identity(), revoked.publicKey());

        assertTrue(ask(alice, bob.address(), passFor(alice, bob.address(), revoked), null));
        bob.client().inbox().sync();
        assertTrue(bob.client().contacts().listRequests().isEmpty());
    }

    @Test
    public void testRevokingASessionReissuesItsGrants()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        var other = this.signIn(alice.identity());
        other.requireKeyRing();
        TrustGrant first = other.contacts().grant(bob.address(), List.of(TrustScope.CONTACT), 0);
        alice.client().revokeSession(alice.identity(), other.getIdentityKeyPair().publicKey());

        // The grant the revoked session signed lapses, so the revoking device hands bob a new one with the same scopes
        TrustGrant next = alice.client().contacts().issued(bob.address());
        assertNotEquals(first.grantUuid(), next.grantUuid());
        assertEquals(alice.client().getIdentityKeyPair().publicKey(), next.signer());
        assertEquals(first.scopes(), next.scopes());
    }

    @Test
    public void testNoteIsLimited()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.registerHidden("bob", this.home);
        String tooLong = "n".repeat((int) ProtocolConstant.CONTACT_REQUEST_MAX_NOTE.getValue() + 1);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> ask(alice, bob.address(), passFor(alice, bob.address(),
                alice.client().getIdentityKeyPair()), tooLong));
    }

    @Test
    public void testPairBudget()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.registerHidden("bob", this.home);
        for(int i = 0; i < REQUESTS_PER_PAIR; i++)
        {
            alice.client().contacts().request(bob.address(), null);
        }

        assertLimited(StandardError.RATE_LIMITED, () -> alice.client().contacts().request(bob.address(), null));
    }

    @Test
    public void testBudgetChargedBeforeLookup()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        PeerAddress nobody = randomAddress("nobody", this.home);
        for(int i = 0; i < REQUESTS_PER_PAIR; i++)
        {
            alice.client().contacts().request(nobody, null);
        }

        assertLimited(StandardError.RATE_LIMITED, () -> alice.client().contacts().request(nobody, null));
    }

    @Test
    public void testSenderBudget()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        for(int i = 0; i < REQUESTS_PER_SENDER; i++)
        {
            alice.client().contacts().request(randomAddress("nobody", this.home), null);
        }

        assertLimited(StandardError.RATE_LIMITED, () -> alice.client().contacts().request(randomAddress("nobody", this.home), null));
    }

    private MailboxEntry awaitRequest(TestUser recipient)
    {
        try
        {
            return eventually(() ->
            {
                recipient.client().inbox().sync();
                return recipient.client().contacts().listRequests();
            }, requests -> !requests.isEmpty()).getFirst();
        }
        catch(AssertionError e)
        {
            throw new AssertionError("No verified request reached " + recipient.address() + ", its mailbox holds " + recipient.client().inbox().listEntries().stream()
                    .map(entry -> (entry.summary() == null ? "unopened" : String.valueOf(entry.summary().type())) + " " + entry.verification()).toList(), e);
        }
    }

    private static boolean ask(TestUser requester, PeerAddress recipient, ReachPass pass, String note)
    {
        return requester.client().originOf(recipient.domain()).call(StandardMethod.INBOX_REQUEST,
                AbstractMethods.parameters("recipient", recipient, "pass", pass, "note", note), Boolean.class);
    }

    private static ReachPass passFor(TestUser grantor, PeerAddress grantee, SigningKeyPair signer)
    {
        TrustGrant grant = TrustGrant.create(grantor.address(), grantee, List.of(TrustScope.REACH), 0, signer);
        return ReachPass.create(grantor.client().settings().getReach().key(), ReachPassType.CONTACT, grant.grantUuid(), grant);
    }
}
