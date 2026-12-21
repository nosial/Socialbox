package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PrivateServerTest extends ChatTestSupport
{
    @TempDir
    Path directory;

    @Test
    public void testStrangersKeepNothingHere()
    {
        SocialboxClient registering = this.signIn(IdentityFile.generate(randomAddress("stranger", TestServers.TEAPOT)));
        assertEquals(List.of(SessionFlag.VER_INVITATION), registering.getSessionState().challenges().stream().map(Challenge::flag)
                .filter(flag -> flag == SessionFlag.VER_INVITATION).toList());
        assertFalse(registering.getSessionState().authenticated());

        TestUser visitor = this.register("visitor", TestServers.COFFEE);
        SocialboxClient session = visitor.client().forDomain(TestServers.TEAPOT);
        assertError(StandardError.FORBIDDEN, () -> session.files().create(ProtocolConstant.FILES_CHUNK_SIZE.getInt(), 1, 256 + 28, null));

        ChatAddress chat = new ChatAddress(uniqueName("stranger"), TestServers.TEAPOT);
        ChatSettings settings = ChatSettings.group("Stranger", null);
        assertError(StandardError.FORBIDDEN, () -> visitor.client().chats().create(chat, settings));
        ChatEntry entry = ChatEntry.create(chat, null, ChatEntryType.CREATE, visitor.address(), null, null, null, settings, null,
                visitor.client().getSessionIdentity().signingKeyPair());
        assertError(StandardError.FORBIDDEN, () -> session.call(StandardMethod.CHATS_CREATE, Map.of("entry", entry), Object.class));
        assertError(StandardError.FEATURE_DISABLED, () -> visitor.client().chats().createPrivate(TestServers.TEAPOT, ChatSettings.privateGroup("Hidden", null)));
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> session.boards().listDirectory(TestServers.TEAPOT, null, 1));
    }

    @Test
    public void testMembersUseItLikeAnyServer() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.TEAPOT);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);

        Path source = this.directory.resolve("family.jpg");
        Files.write(source, Cryptography.randomBytes(100_000));
        FileEntry file = alice.client().files().upload(source, "family.jpg", "image/jpeg", null);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address(), carol.address()), "Pictures", "See attached").withAttachments(List.of(file.reference())));
        for(TestUser recipient : List.of(bob, carol))
        {
            MailboxEntry mail = eventually(() -> recipient.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
            assertTrue(mail.verification().isVerified(), String.valueOf(mail.verification()));
            FileReference attachment = recipient.client().inbox().open(mail).attachments().getFirst();
            assertArrayEquals(Files.readAllBytes(source), recipient.client().files().downloadBytes(attachment));
        }

        ChatAddress chat = alice.client().chats().create(uniqueName("family"), ChatSettings.group("Family", null)).chat();
        bob.client().chats().join(chat);
        carol.client().chats().join(chat);
        carol.client().chats().send(chat, ChatContent.text("Hello from coffee"), null);
        assertEquals(Set.of("Hello from coffee"), messageTexts(written(bob.client().chats().listHistory(chat, null, 10))));

        ChatAddress secret = carol.client().chats().createPrivate(TestServers.SUGAR, ChatSettings.privateGroup("Secret", null));
        carol.client().chats().invite(secret, alice.address());
        alice.client().chats().acceptInvite(this.awaitMessage(alice, InboxMessageType.CHAT_INVITE));
        alice.client().chats().send(secret, ChatContent.text("From teapot"), null);
        assertEquals(Set.of("From teapot"), messageTexts(carol.client().chats().readPrivate(secret).messages()));
    }
}
