package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, privateSpaces = true)
public class OfflineTest extends ChatTestSupport
{
    private static final byte[] NOTE = "still mine".getBytes(StandardCharsets.UTF_8);
    private final Set<String> dead = ConcurrentHashMap.newKeySet();

    @Test
    public void testRestartWithoutTheServer(@TempDir Path directory) throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SessionFile session;
        ChatAddress group;
        try(LocalHistory history = alice.client().openHistory(directory))
        {
            alice.client().sync().put(SyncMethods.SETTINGS, "note", NOTE);
            group = this.talk(alice, bob);
            bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Kept", "Read me later"));
            eventually(() ->
            {
                alice.client().inbox().sync();
                return history.keepMail(false);
            }, kept -> kept > 0);
            session = alice.client().exportSession(true);
        }

        alice.client().close();
        this.dead.addAll(Set.of(this.home, this.remote));
        SocialboxClient offline = this.track(SocialboxClient.open(session, directory, this.resolver()));
        assertArrayEquals(NOTE, offline.sync().get(SyncMethods.SETTINGS, "note"));
        assertNotNull(offline.contacts().get(bob.address()));
        assertTrue(offline.isOffline());
        assertTrue(offline.sync().getUpdated() > 0);
        assertTrue(offline.inbox().listKeptEntries().stream().anyMatch(entry -> "Kept".equals(entry.summary().subject())));
        List<ChatMessageView> written = written(offline.chats().readPrivate(group).messages());
        assertEquals(Set.of("From alice", "From bob"), messageTexts(written));
        assertTrue(written.stream().allMatch(message -> message.author().isProven()));
        assertEquals(1, offline.authorProofs(List.of(bob.address())).size());

        assertError(StandardError.SERVER_UNAVAILABLE, () -> offline.sync().put(SyncMethods.SETTINGS, "note", new byte[1]));
        assertArrayEquals(NOTE, offline.sync().get(SyncMethods.SETTINGS, "note"));

        SocialboxClient other = this.signIn(alice.identity());
        other.sync().put(SyncMethods.SETTINGS, "other", NOTE);
        this.dead.clear();
        assertArrayEquals(NOTE, eventually(() -> offline.sync().get(SyncMethods.SETTINGS, "other"), value -> value != null));
        offline.sync().put(SyncMethods.SETTINGS, "note", "changed".getBytes(StandardCharsets.UTF_8));
        assertEquals("changed", new String(eventually(() -> other.sync().get(SyncMethods.SETTINGS, "note"), value -> value.length == 7), StandardCharsets.UTF_8));
    }

    @Test
    public void testIdentityFileGoesOnElsewhere(@TempDir Path directory) throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.third);
        TestUser mallory = this.register("mallory", this.third);
        TrustGrant good;
        TrustGrant revoked;
        byte[] reachKey;
        try(LocalHistory history = alice.client().openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            alice.client().sync().put(SyncMethods.SETTINGS, "note", NOTE);
            alice.client().contacts().remember(bob.address());
            good = alice.client().contacts().grant(bob.address(), List.of(), 0);
            revoked = alice.client().contacts().grant(mallory.address(), List.of(), 0);
            alice.client().contacts().block(mallory.address());
            reachKey = alice.client().settings().getReach().key();
            alice.client().rotateRootSecret(List.of());
            alice.client().sync().pull();
        }

        alice.client().close();
        this.dead.add(this.home);
        assertCryptography(() -> SocialboxClient.open(IdentityFile.generate(alice.address()), directory, this.resolver()));
        SocialboxClient opened = this.track(SocialboxClient.open(alice.identity(), directory, this.resolver()));
        assertArrayEquals(NOTE, opened.sync().get(SyncMethods.SETTINGS, "note"));
        assertNotNull(opened.contacts().get(bob.address()));
        assertError(StandardError.SERVER_UNAVAILABLE, () -> opened.sync().put(SyncMethods.SETTINGS, "note", new byte[1]));

        PeerAddress next = randomAddress("alice", this.remote);
        SocialboxClient moved = this.track(opened.moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        assertEquals(SessionStatus.ACTIVE, moved.resolveOwnState().getSessionStatus(moved.getIdentityKeyPair().publicKey()));
        assertArrayEquals(NOTE, moved.sync().get(SyncMethods.SETTINGS, "note"));
        assertArrayEquals(reachKey, moved.settings().getReach().key());

        RelationshipLog blocks = moved.contacts().verifyBlocks();
        assertTrue(blocks.isBlocked(RelationshipLog.tag(moved.contacts().listBlocks(-1, null).salt(), mallory.address())));
        assertTrue(moved.contacts().verifyRevocations().isRevoked(revoked.grantUuid()));
        assertFalse(moved.contacts().verifyRevocations().isRevoked(good.grantUuid()));
        moved.contacts().checkRelationships(true);
    }

    @Test
    public void testMoveWithoutKeptLists()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.third);
        alice.client().contacts().grant(mallory.address(), List.of(), 0);
        alice.client().contacts().block(mallory.address());
        byte[] reachKey = alice.client().settings().getReach().key();

        PeerAddress next = randomAddress("alice", this.remote);
        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        assertFalse(Arrays.equals(reachKey, moved.settings().getReach().key()));
        assertTrue(moved.contacts().verifyBlocks().isBlocked(RelationshipLog.tag(moved.contacts().listBlocks(-1, null).salt(), mallory.address())));
        moved.contacts().checkRelationships(true);
    }

    private ChatAddress talk(TestUser alice, TestUser bob)
    {
        ChatAddress group = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Kept", null));
        alice.client().chats().invite(group, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().contacts().remember(bob.address());
        alice.client().chats().send(group, ChatContent.text("From alice"), null);
        bob.client().chats().send(group, ChatContent.text("From bob"), null);
        assertEquals(2, written(alice.client().chats().readPrivate(group).messages()).size());
        return group;
    }

    private ServerResolver resolver()
    {
        return new ServerResolver(name ->
        {
            String domain = name.substring(Protocol.DNS_PREFIX.length());
            return this.dead.contains(domain) ? List.of() : List.of(ServerResolver.getDefault().resolveRecord(domain).toString());
        });
    }
}
