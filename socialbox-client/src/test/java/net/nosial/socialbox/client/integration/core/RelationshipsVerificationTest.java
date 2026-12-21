package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.ContactsMethods;
import net.nosial.socialbox.client.objects.contacts.BlockedPeer;
import net.nosial.socialbox.client.objects.contacts.Relationship;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, home = FunctionSet.BOARDS)
public class RelationshipsVerificationTest extends ChatTestSupport
{
    @Test
    public void testRemoteBlockEnforcedByClients()
    {
        TestUser dave = this.register("dave", this.remote);
        TestUser bob = this.register("bob", this.home);
        bob.client().contacts().block(dave.address());
        dave.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Spam", "Buy now"));

        // Wait for the delivery to reach Bob's server, then for his device to drop it
        eventually(() -> bob.client().inbox().list(0, null).items(), items -> !items.isEmpty());
        bob.client().inbox().sync();
        assertTrue(bob.client().inbox().listEntries().stream().noneMatch(entry -> entry.summary() != null && dave.address().equals(entry.summary().from())));
    }

    @Test
    public void testTamperedBlockList()
    {
        TestUser bob = this.register("bob", this.home);
        ContactsMethods contacts = bob.client().contacts();
        contacts.block(randomAddress("one", this.home));
        contacts.block(randomAddress("two", this.remote));
        contacts.block(randomAddress("three", this.home));
        AccountState state = bob.client().resolveOwnState();
        List<RelationshipEntry> served = contacts.listBlocks(-1, null).entries();
        assertEquals(3, served.size());
        RelationshipLog.blocks(bob.address()).apply(state, served).requireExtends(pin(bob));
        contacts.verifyBlocks();

        assertTampered(state, List.of(served.get(0), served.get(2)), null);
        assertTampered(state, List.of(served.get(1), served.get(0), served.get(2)), null);
        RelationshipEntry altered = served.get(1);
        byte[] tag = altered.tag().clone();
        tag[0] ^= 1;
        assertTampered(state, List.of(served.get(0), new RelationshipEntry(altered.address(), altered.seq(), altered.prev(), RelationshipEntryType.UNBLOCK,
                altered.tag(), null, altered.time(), altered.signer(), altered.signature()), served.get(2)), null);
        assertTampered(state, List.of(served.get(0), new RelationshipEntry(altered.address(), altered.seq(), altered.prev(), altered.type(), tag, null,
                altered.time(), altered.signer(), altered.signature()), served.get(2)), null);

        // An entry the server signed itself, and a list cut short of the head the devices pinned
        SigningKeyPair server = Cryptography.generateSigningKeyPair();
        assertTampered(state, List.of(served.get(0), served.get(1), served.get(2), RelationshipEntry.create(bob.address(), served.get(2).head(),
                RelationshipEntryType.UNBLOCK, served.get(0).tag(), null, server)), null);
        assertTampered(state, served.subList(0, 2), pin(bob));

        // The server refuses entries its account's calling session did not sign
        assertError(StandardError.FORBIDDEN, () -> contacts.putBlock(RelationshipEntry.create(bob.address(), served.get(2).head(),
                RelationshipEntryType.UNBLOCK, served.get(0).tag(), null, server)));

        // A block the sealed records hold but the served list lacks
        var ghost = randomAddress("ghost", this.home);
        bob.client().sync().put(ContactsMethods.BLOCKS, ghost.toString(), Codec.encode(Encoding.MSGPACK, new BlockedPeer(ghost,
                RelationshipLog.tag(contacts.listBlocks(-1, null).salt(), ghost), System.currentTimeMillis())));
        assertVerification(VerificationException.Reason.INTEGRITY, contacts::verifyBlocks);
    }

    @Test
    public void testListsCheckedFromPinnedHead()
    {
        TestUser bob = this.register("bob", this.home);
        ContactsMethods contacts = bob.client().contacts();
        contacts.block(randomAddress("one", this.home));
        contacts.block(randomAddress("two", this.remote));
        AccountState state = bob.client().resolveOwnState();
        List<RelationshipEntry> served = contacts.listBlocks(-1, null).entries();
        RelationshipHead head = pin(bob);
        assertEquals(1, head.seq());

        RelationshipLog resumed = RelationshipLog.resume(bob.address(), true, state, head, served.get(1));
        assertEquals(1, resumed.getSeq());
        assertTrue(resumed.isPartial());
        // Another entry at the pinned place, none (the list cut short), or a forged one after it
        assertVerification(VerificationException.Reason.INTEGRITY, () -> RelationshipLog.resume(bob.address(), true, state, head, served.get(0)));
        assertVerification(VerificationException.Reason.INTEGRITY, () -> RelationshipLog.resume(bob.address(), true, state, head, null));
        SigningKeyPair server = Cryptography.generateSigningKeyPair();
        assertVerification(VerificationException.Reason.INTEGRITY, () -> RelationshipLog.resume(bob.address(), true, state, head, served.get(1))
                .apply(state, RelationshipEntry.create(bob.address(), served.get(1).head(), RelationshipEntryType.UNBLOCK, served.get(0).tag(), null,
                        server)));

        contacts.checkRelationships(true);
        assertNull(contacts.relationshipsProblem());

        SocialboxClient phone = this.signIn(bob.identity());
        phone.contacts().block(randomAddress("three", this.home));
        eventually(() ->
        {
            bob.client().sync().invalidate();
            return pin(bob).seq();
        }, seq -> seq == 2);
        contacts.checkRelationships(false);
        assertNull(contacts.relationshipsProblem());
        assertEquals(3, contacts.listBlocks(-1, null).entries().size());
    }

    @Test
    public void testTamperedRevocationList()
    {
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        TestUser dave = this.register("dave", this.remote);
        ContactsMethods contacts = bob.client().contacts();
        contacts.grant(carol.address(), List.of(TrustScope.CONTACT), 0);
        contacts.grant(dave.address(), List.of(TrustScope.CONTACT), 0);
        assertTrue(contacts.revoke(carol.address()));
        assertTrue(contacts.revoke(dave.address()));
        assertFalse(contacts.revoke(dave.address()));
        AccountState state = bob.client().resolveOwnState();
        List<RelationshipEntry> served = contacts.listGrants(-1, null).entries();
        assertEquals(2, served.size());
        RelationshipLog.revocations(bob.address()).apply(state, served).requireExtends(pinOf(bob, "revocations"));
        contacts.verifyRevocations();

        assertRevocationsTampered(state, List.of(served.get(1)), null);
        assertRevocationsTampered(state, List.of(served.get(1), served.get(0)), null);
        RelationshipEntry first = served.getFirst();
        assertRevocationsTampered(state, List.of(new RelationshipEntry(first.address(), first.seq(), first.prev(), first.type(), null,
                Uuids.generate(), first.time(), first.signer(), first.signature()), served.get(1)), null);
        assertRevocationsTampered(state, served.subList(0, 1), pinOf(bob, "revocations"));
    }

    @Test
    public void testKnownOnlyOnDirectInteraction()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("meet"), ChatSettings.group("Meet", null)).chat();
        bob.client().chats().join(chat);
        alice.client().chats().send(chat, ChatContent.text("Hello"), null);
        bob.client().chats().listHistory(chat, null, 20);
        assertNull(bob.client().contacts().get(alice.address()));
        assertEquals(Relationship.Tier.UNKNOWN, bob.client().contacts().relationship(alice.address()).tier());

        bob.client().chats().startDirect(carol.address());
        assertEquals(Relationship.Tier.KNOWN, bob.client().contacts().relationship(carol.address()).tier());
        assertTrue(bob.client().contacts().known().stream().anyMatch(contact -> contact.address().equals(carol.address())));
    }

    /**
     * Asserts that the supplied relationship entries are detected as tampered when
     * applied to the account state and required to extend the pinned relationship
     * head.
     *
     * @param state the account state used to resolve the relationship log
     * @param entries the relationship entries expected to fail integrity verification
     * @param pin the pinned relationship head that the entries are required to extend
     */
    private static void assertTampered(AccountState state, List<RelationshipEntry> entries, RelationshipHead pin)
    {
        assertVerification(VerificationException.Reason.INTEGRITY, () -> RelationshipLog.blocks(state.getAddress()).apply(state, entries).requireExtends(pin));
    }

    /**
     * Asserts that the supplied revocation relationship entries are detected as tampered when
     * applied to the account state and required to extend the pinned relationship head.
     *
     * @param state the account state used to resolve the revocation relationship log
     * @param entries the revocation relationship entries expected to fail integrity verification
     * @param pin the pinned relationship head that the entries are required to extend
     */
    private static void assertRevocationsTampered(AccountState state, List<RelationshipEntry> entries, RelationshipHead pin)
    {
        assertVerification(VerificationException.Reason.INTEGRITY, () -> RelationshipLog.revocations(state.getAddress()).apply(state, entries).requireExtends(pin));
    }

    /**
     * Returns the pinned head of the user's blocks relationship list.
     *
     * @param user the test user whose blocks relationship head is read
     * @return the pinned blocks relationship head
     */
    private static RelationshipHead pin(TestUser user)
    {
        return pinOf(user, "blocks");
    }

    /**
     * Returns the pinned head of the specified relationship list for the user.
     *
     * @param user the test user whose pinned relationship head is read
     * @param name the relationship list name to read from the relationships collection
     * @return the pinned relationship head for the specified list
     */
    private static RelationshipHead pinOf(TestUser user, String name)
    {
        byte[] value = user.client().sync().get(ContactsMethods.RELATIONSHIPS, name);
        assertNotNull(value);
        return Codec.decode(Encoding.MSGPACK, value, RelationshipHead.class);
    }

    @Test
    public void testContactsByInteraction()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("talk"), BoardSettings.community("Talk", null)).board();
        alice.client().boards().post(board, "Hi", "Hello everyone", List.of());

        assertTrue(bob.client().boards().listPosts(board, BoardSort.NEW, 1).items().stream().allMatch(view -> bob.client().boards().verify(view)));
        assertNull(bob.client().contacts().get(alice.address()));
        assertNotNull(bob.client().contacts().getPeerCache().get(alice.address()));

        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Hi", "Nice post"));
        assertNotNull(bob.client().contacts().get(alice.address()));
    }
}
