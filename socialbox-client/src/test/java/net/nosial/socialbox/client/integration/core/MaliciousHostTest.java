package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.objects.TransparencyConflict;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.VerificationException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.CHATS, FunctionSet.BOARDS})
public class MaliciousHostTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testSplitViewOfAnotherDomainsAccount()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        this.signIn(bob.identity());
        long seq = alice.client().resolveAccountState(bob.address()).getSeq();

        SocialboxClient split = this.malicious(alice.identity(), "log-rollback");
        assertVerification(VerificationException.Reason.TRANSPARENCY, () -> split.resolveAccountState(bob.address()));
        assertEquals(seq, alice.client().resolveAccountState(bob.address()).getSeq(), "Honest sessions see the whole log");
    }

    @Test
    public void testProofThatDoesNotHold()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        assertVerification(VerificationException.Reason.TRANSPARENCY, () -> this.malicious(alice.identity(), "proof-lie").resolveAccountState(bob.address()));
        assertEquals(bob.address(), alice.client().resolveAccountState(bob.address()).getAddress());
    }

    @Test
    public void testReplayedMailShowsOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Once", "Only once"));
        eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty());

        SocialboxClient replayed = this.malicious(bob.identity(), "inbox-replay");
        replayed.inbox().sync();
        replayed.inbox().sync();
        List<MailboxEntry> entries = replayed.inbox().listEntries();
        assertEquals(1, entries.size(), "A delivery shows once however often the server lists it");
        assertTrue(entries.getFirst().verification().isVerified());
        assertEquals("Only once", replayed.inbox().open(entries.getFirst()).mail().text());
    }

    @Test
    public void testSwappedBodyDoesNotOpen()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "First", "One"));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Second", "Two"));
        List<MailboxEntry> seen = new ArrayList<>();
        eventually(() ->
        {
            seen.addAll(bob.client().inbox().sync());
            return seen.size();
        }, size -> size >= 2);

        SocialboxClient swapped = this.malicious(bob.identity(), "inbox-body-swap");
        swapped.inbox().sync();
        MailboxEntry entry = swapped.inbox().listEntries().getFirst();
        assertTrue(entry.verification().isVerified(), "The summary is the sender's own");
        assertCryptography(() -> swapped.inbox().open(entry));
        assertTrue(bob.client().inbox().listEntries().stream().allMatch(honest -> bob.client().inbox().open(honest).mail() != null));
    }

    @Test
    public void testSwappedSyncRecords()
    {
        TestUser user = this.register("swapped", this.home);
        user.client().sync().put(NOTES, "a", new byte[]{1});
        user.client().sync().put(NOTES, "b", new byte[]{2});
        assertVerification(VerificationException.Reason.INTEGRITY, () -> this.malicious(user.identity(), "sync-swap").sync().pull());
        assertArrayEquals(new byte[]{2}, this.signIn(user.identity()).sync().get(NOTES, "b"));
    }

    @Test
    public void testWithheldSyncRecord()
    {
        TestUser user = this.register("withheld", this.home);
        user.client().sync().put(NOTES, "a", new byte[]{1});
        user.client().sync().put(NOTES, "b", new byte[]{2});
        assertVerification(VerificationException.Reason.INTEGRITY, () -> this.malicious(user.identity(), "sync-drop").sync().pull());
        assertArrayEquals(new byte[]{1}, this.signIn(user.identity()).sync().get(NOTES, "a"));
    }

    @Test
    public void testShortenedSpaceLogs()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("cut"), ChatSettings.group("Cut", null)).chat();
        BoardAddress board = alice.client().boards().create(uniqueName("cut"), BoardSettings.community("Cut", null)).board();
        alice.client().boards().subscribe(board);
        alice.client().chats().getState(chat);

        SocialboxClient cut = this.malicious(alice.identity(), "space-rollback");
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> cut.chats().getState(chat));
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> cut.boards().getState(board));
        SocialboxClient honest = this.signIn(alice.identity());
        assertEquals(alice.address(), honest.chats().getState(chat).getOwner());
        assertEquals(alice.address(), honest.boards().getState(board).getOwner());
    }

    @Test
    public void testFakedDeletionIsNotShown()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("faked"), ChatSettings.group("Faked", null)).chat();
        ChatMessage sent = alice.client().chats().send(chat, ChatContent.text("Still here"), null);
        assertTrue(this.malicious(alice.identity(), "fake-deletion").chats().listHistory(chat, null, 10).stream().noneMatch(view -> view.deleted()),
                "Only the author's own signed deletion counts");

        alice.client().chats().deleteMessage(chat, sent.messageUuid());
        assertTrue(alice.client().chats().listHistory(chat, null, 10).stream().anyMatch(view -> view.deleted() && sent.messageUuid().equals(view.message().messageUuid())));
    }

    @Test
    public void testSplitHistoryIsFoundThroughOtherServers()
    {
        TestUser alice = this.register("split", this.home);
        TestUser bob = this.register("contact", this.remote);
        SocialboxClient honest = this.signIn(alice.identity());
        honest.resolveAccountState(alice.address());
        honest.resolveAccountState(bob.address());
        assertNull(honest.transparency().compare(this.home));
        assertNull(honest.transparency().compare(this.remote));

        SocialboxClient lied = this.malicious(alice.identity(), "history-split");
        lied.resolveAccountState(alice.address());
        lied.resolveAccountState(bob.address());
        for(String domain : List.of(this.home, this.remote))
        {
            TransparencyConflict conflict = lied.transparency().compare(domain);
            assertNotNull(conflict, domain + " was not found out");
            assertTrue(conflict.held().verifySignature() && conflict.other().verifySignature(), "both heads are the domain's own word");
            assertEquals(domain, conflict.other().domain());
        }
    }
}
