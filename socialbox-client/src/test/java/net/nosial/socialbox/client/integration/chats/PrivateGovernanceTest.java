package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardInvite;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatInvite;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.BOARDS, FunctionSet.CHATS}, privateSpaces = true)
public class PrivateGovernanceTest extends ChatTestSupport
{
    @Test
    public void testPrivateChat() throws InterruptedException
    {
        TestUser owner = this.register("owner", this.home);
        TestUser admin = this.register("admin", this.remote);
        TestUser user = this.register("user", this.home);
        ChatAddress chat = owner.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Secret", null));
        owner.client().chats().invite(chat, admin.address(), SpaceRole.ADMIN, List.of(SpacePermission.BAN, SpacePermission.MEMBERS));
        OpenedMessage invitation = this.awaitMessage(admin, InboxMessageType.CHAT_INVITE);
        ChatInvite invite = Codec.convert(invitation.message().content(), ChatInvite.class);
        assertEquals(SpaceRole.ADMIN, invite.role());
        assertEquals(Set.of(SpacePermission.BAN, SpacePermission.MEMBERS), Set.copyOf(invite.permissions()));
        admin.client().chats().acceptInvite(invitation);
        assertEquals(Set.of(SpacePermission.BAN, SpacePermission.MEMBERS), owner.client().chats().readPrivate(chat).state().getAdmins()
                .get(admin.address()));

        // The administrator manages members with the keys the invitation carried
        admin.client().chats().invite(chat, user.address());
        user.client().chats().acceptInvite(this.awaitMessage(user, InboxMessageType.CHAT_INVITE));
        assertEquals(SpaceRole.MEMBER, owner.client().chats().readPrivate(chat).state().roleOf(user.address()));

        long muteEnds = System.currentTimeMillis() + 3000;
        admin.client().chats().mute(chat, user.address(), muteEnds);
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> admin.client().chats().deleteChat(chat));
        assertTrue(user.client().chats().readPrivate(chat).state().getMutedBy(user.address()) != null);
        waitUntil(muteEnds);
        user.client().chats().send(chat, ChatContent.text("Unmuted"), null);
        assertTrue(owner.client().chats().readPrivate(chat).messages().stream().anyMatch(view -> view.content() != null &&
                "Unmuted".equals(view.content().text())));

        // A member seals a forged entry straight into the space, past its own client's checks, and every member
        // ignores it
        ChatState before = owner.client().chats().readPrivate(chat).state();
        ChatSubscription subscription = user.client().chats().listSubscriptions().stream().filter(candidate -> candidate.chat().equals(chat)).findFirst().orElseThrow();
        try(PrivateSpaceSessionHandle handle = new PrivateSpaceSessionHandle(new PrivateSpaceSession<>(user.client(), chat, subscription.nonce(),
                subscription.secrets(), null, ChatRecord.class, record -> RecordClass.LOG)))
        {
            ChatState seen = user.client().chats().readPrivate(chat).state();
            handle.session().put(List.of(new ChatRecord(ChatEntry.create(chat, seen, ChatEntryType.DELETE, user.address(), null, null, null, null, null,
                    user.client().getIdentityKeyPair()), null, null)));
        }

        ChatState after = owner.client().chats().readPrivate(chat).state();
        assertFalse(after.isDeleted());
        assertEquals(before.getSeq(), after.getSeq());
        assertFalse(admin.client().chats().readPrivate(chat).state().isDeleted());

        // The owner deletes it, so members replay the deletion and the origin takes nothing more
        owner.client().chats().deleteChat(chat);
        assertTrue(user.client().chats().readPrivate(chat).state().isDeleted());
        assertError(StandardError.FORBIDDEN, () -> owner.client().chats().send(chat, ChatContent.text("After"), null));
        assertError(StandardError.FORBIDDEN, () -> owner.client().chats().rekeyPrivate(chat, null));
    }

    @Test
    public void testPrivateBoard()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser admin = this.register("admin", this.remote);
        BoardAddress board = owner.client().boards().createPrivate(this.home, BoardSettings.community("Secret", null));
        owner.client().boards().invitePrivate(board, admin.address(), SpaceRole.ADMIN, List.of(SpacePermission.PIN));
        OpenedMessage invitation = this.awaitMessage(admin, InboxMessageType.BOARD_INVITE);
        BoardInvite invite = Codec.convert(invitation.message().content(), BoardInvite.class);
        assertEquals(SpaceRole.ADMIN, invite.role());
        assertEquals(List.of(SpacePermission.PIN), invite.permissions());
        admin.client().boards().acceptInvite(invitation);
        assertEquals(Set.of(SpacePermission.PIN), owner.client().boards().readPrivate(board).state().getAdmins().get(admin.address()));
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> admin.client().boards().deleteBoard(board));

        owner.client().boards().deleteBoard(board);
        assertTrue(admin.client().boards().readPrivate(board).state().isDeleted());
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> owner.client().boards().appendPrivate(board, BoardEntryType.SETTINGS,
                null, null, null, BoardSettings.community("Back", null), null));
        assertNull(owner.client().boards().readPrivate(board).state().getMutedBy(admin.address()));
    }

    /**
     * Closes a test's own private space session.
     */
    private record PrivateSpaceSessionHandle(PrivateSpaceSession<ChatRecord> session) implements AutoCloseable
    {
        @Override
        public void close()
        {
            this.session.close();
        }
    }
}
