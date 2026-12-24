package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.client.methods.ContactsMethods;
import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RelationshipsMethodsTest extends SocialboxTestCase
{
    @Test
    public void testStaleAndReplayedEntries()
    {
        TestUser user = this.register("lists", this.home);
        TestUser other = this.register("other", this.remote);
        RelationshipHead start = user.client().contacts().verifiedHead(true);
        RelationshipEntry first = entry(user, start, RelationshipEntryType.BLOCK, tag(), null);
        RelationshipEntry stale = entry(user, start, RelationshipEntryType.BLOCK, tag(), null);
        RelationshipHead head = user.client().contacts().putBlock(first);

        assertError(StandardError.CONFLICT, () -> user.client().contacts().putBlock(first));
        assertError(StandardError.CONFLICT, () -> user.client().contacts().putBlock(stale));
        RelationshipPage page = user.client().contacts().listBlocks(-1, null);
        assertEquals(head.seq(), page.entries().getLast().seq());
        assertArrayEquals(head.hash(), page.entries().getLast().hash());
        assertTrue(other.client().contacts().listBlocks(-1, null).entries().isEmpty());
    }

    @Test
    public void testListsTakeTheirOwnTypes()
    {
        TestUser user = this.register("types", this.remote);
        RelationshipHead blocks = user.client().contacts().verifiedHead(true);
        RelationshipHead revocations = user.client().contacts().verifiedHead(false);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().contacts().putBlock(entry(user, blocks, RelationshipEntryType.REVOKE,
                null, UUID.randomUUID())));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().contacts().revokeGrant(entry(user, revocations,
                RelationshipEntryType.BLOCK, tag(), null)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().contacts().revokeGrant(entry(user, revocations,
                RelationshipEntryType.UNBLOCK, tag(), null)));
        assertEquals(blocks == null ? 0 : blocks.seq() + 1, size(user.client().contacts().listBlocks(-1, null)));
        assertEquals(revocations == null ? 0 : revocations.seq() + 1, size(user.client().contacts().listGrants(-1, null)));
    }

    @Test
    public void testOnlyTheSessionSigns()
    {
        TestUser alice = this.register("alice", this.third);
        TestUser bob = this.register("bob", this.third);
        RelationshipHead head = alice.client().contacts().verifiedHead(true);
        SigningKeyPair stranger = Cryptography.generateSigningKeyPair();
        assertError(StandardError.FORBIDDEN, () -> alice.client().contacts().putBlock(RelationshipEntry.create(alice.address(), head,
                RelationshipEntryType.BLOCK, tag(), null, stranger)));
        assertError(StandardError.FORBIDDEN, () -> alice.client().contacts().putBlock(RelationshipEntry.create(bob.address(), head,
                RelationshipEntryType.BLOCK, tag(), null, alice.client().getIdentityKeyPair())));
        assertError(StandardError.FORBIDDEN, () -> bob.client().contacts().putBlock(entry(alice, head, RelationshipEntryType.BLOCK, tag(), null)));

        long old = System.currentTimeMillis() - 3_600_000L;
        long seq = head == null ? 0 : head.seq() + 1;
        byte[] prev = head == null ? new byte[0] : head.hash();
        SigningKeyPair session = alice.client().getIdentityKeyPair();
        RelationshipEntry unsigned = new RelationshipEntry(alice.address(), seq, prev, RelationshipEntryType.BLOCK, tag(), null, old,
                session.publicKey(), new byte[0]);
        RelationshipEntry backdated = new RelationshipEntry(alice.address(), seq, prev, RelationshipEntryType.BLOCK, tag(), null, old,
                session.publicKey(), session.sign(unsigned.tbs()));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().contacts().putBlock(backdated));
        assertEquals(head == null ? 0 : head.seq() + 1, size(alice.client().contacts().listBlocks(-1, null)));
    }

    @Test
    public void testPaging()
    {
        TestUser user = this.register("pages", this.fourth);
        List<TestUser> blocked = this.registerAcross("blocked", 5);
        blocked.forEach(peer -> user.client().contacts().block(peer.address()));

        List<Long> seen = new ArrayList<>();
        byte[] salt = null;
        long after = -1;
        while(true)
        {
            RelationshipPage page = user.client().contacts().listBlocks(after, 2);
            assertTrue(page.entries().size() <= 2);
            if(salt != null)
            {
                assertArrayEquals(salt, page.salt());
            }

            salt = page.salt();
            page.entries().forEach(entry -> seen.add(entry.seq()));
            if(!page.more())
            {
                break;
            }

            after = page.entries().getLast().seq();
        }

        assertEquals(5, seen.size());
        assertEquals(seen.stream().distinct().sorted().toList(), seen);
        assertTrue(blocked.stream().allMatch(peer -> user.client().contacts().isBlocked(peer.address())));
        assertNoAccountRefusal(() -> this.anonymous(this.fourth, TransportType.TCP).contacts().listBlocks(-1, null));
        assertNoAccountRefusal(() -> blocked.getFirst().client().forDomain(this.fourth).contacts().listGrants(-1, null));
    }

    @Test
    @Servers(FunctionSet.INBOX)
    public void testAnyoneChecksGrants()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TrustGrant grant = alice.client().contacts().grant(bob.address(), List.of(TrustScope.CHATS), 0);
        List<SocialboxClient> callers = List.of(bob.client().forDomain(this.home), this.anonymous(this.home, TransportType.TCP),
                this.anonymous(this.home, TransportType.HTTP), this.register("carol", this.third).client().forDomain(this.home));
        for(SocialboxClient caller : callers)
        {
            assertEquals(GrantStatus.VALID, check(caller, grant).status());
        }

        byte[] signature = grant.signature().clone();
        signature[signature.length / 2] ^= 1;
        TrustGrant tampered = new TrustGrant(grant.grantUuid(), grant.grantor(), grant.grantee(), grant.scopes(), grant.issued(), grant.expires(),
                grant.signer(), signature);
        assertEquals(GrantStatus.INVALID, check(callers.get(1), tampered).status());

        alice.client().contacts().revoke(bob.address());
        for(SocialboxClient caller : callers)
        {
            GrantCheck check = check(caller, grant);
            assertEquals(GrantStatus.REVOKED, check.status());
            assertEquals(grant.grantUuid(), check.revocation().grantUuid());
        }

        assertFalse(alice.client().contacts().listGrants(-1, null).entries().isEmpty());
    }

    @Test
    public void testImportedLists()
    {
        TestUser user = this.register("mover", this.home);
        List<RelationshipEntry> entries = new ArrayList<>();
        RelationshipHead head = null;
        for(int i = 0; i < 3; i++)
        {
            entries.add(entry(user, head, RelationshipEntryType.BLOCK, tag(), null));
            head = user.client().contacts().putBlock(entries.getLast());
        }

        RelationshipEntry revocation = entry(user, null, RelationshipEntryType.REVOKE, null, UUID.randomUUID());
        byte[] salt = user.client().contacts().listBlocks(-1, null).salt();
        assertError(StandardError.FORBIDDEN, () -> user.client().contacts().importRelationships(entries, salt));

        PeerAddress next = randomAddress("mover", this.remote);
        ContactsMethods moved = this.track(user.client().moving().moveTo(user.identity(), next, registrationHandler(next.domain()))).contacts();
        assertTrue(moved.listBlocks(-1, null).entries().isEmpty());
        RelationshipEntry forged = RelationshipEntry.create(user.address(), null, RelationshipEntryType.BLOCK, tag(), null, Cryptography.generateSigningKeyPair());
        RelationshipEntry second = entries.get(1);
        long later = System.currentTimeMillis() + 3_600_000L;
        SigningKeyPair session = user.client().getIdentityKeyPair();
        RelationshipEntry unsigned = new RelationshipEntry(user.address(), 0, new byte[0], RelationshipEntryType.BLOCK, second.tag(), null, later,
                session.publicKey(), new byte[0]);
        RelationshipEntry newer = new RelationshipEntry(user.address(), 0, new byte[0], RelationshipEntryType.BLOCK, second.tag(), null, later,
                session.publicKey(), session.sign(unsigned.tbs()));
        for(List<RelationshipEntry> refused : List.of(List.of(forged), List.of(second), List.of(newer), List.of(second, entries.getFirst())))
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> moved.importRelationships(refused, null));
        }

        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> moved.importRelationships(List.of(), new byte[5]));
        assertTrue(moved.listBlocks(-1, null).entries().isEmpty());

        moved.importRelationships(entries.subList(0, 2), salt);
        // A batch sent again changes nothing
        moved.importRelationships(entries, salt);
        moved.importRelationships(List.of(revocation), null);
        assertArrayEquals(salt, moved.listBlocks(-1, null).salt());
        assertArrayEquals(head.hash(), moved.listBlocks(-1, null).entries().getLast().hash());
        assertEquals(1, size(moved.listGrants(-1, null)));

        assertError(StandardError.CONFLICT, () -> moved.importRelationships(List.of(), Cryptography.randomBytes(32)));
        RelationshipEntry other = entry(user, null, RelationshipEntryType.BLOCK, tag(), null);
        assertError(StandardError.CONFLICT, () -> moved.importRelationships(List.of(other), null));
    }

    private static GrantCheck check(SocialboxClient caller, TrustGrant grant)
    {
        return caller.call(StandardMethod.RELATIONSHIPS_CHECK, AbstractMethods.parameters("grant", grant), GrantCheck.class);
    }

    private static RelationshipEntry entry(TestUser user, RelationshipHead head, RelationshipEntryType type, byte[] tag, UUID grant)
    {
        return RelationshipEntry.create(user.address(), head, type, tag, grant, user.client().getIdentityKeyPair());
    }

    private static int size(RelationshipPage page)
    {
        return page.entries().size();
    }

    private static byte[] tag()
    {
        return RelationshipLog.tag(Cryptography.randomBytes(32), randomAddress("someone", "example.com"));
    }
}
