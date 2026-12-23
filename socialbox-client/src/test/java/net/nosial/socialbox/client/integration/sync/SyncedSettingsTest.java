package net.nosial.socialbox.client.integration.sync;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.ChatDraft;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = {FunctionSet.INBOX, FunctionSet.CHATS, FunctionSet.BOARDS})
public class SyncedSettingsTest extends ChatTestSupport
{
    @Test
    public void testDraftsFollowTheAccount()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient phone = this.signIn(alice.identity());
        ChatAddress chat = alice.client().chats().create(uniqueName("drafts"), ChatSettings.group("Drafts", null)).chat();
        UUID answered = alice.client().chats().send(chat, ChatContent.text("Question"), null).messageUuid();

        alice.client().chats().saveDraft(chat.toString(), "Half an ans", answered);
        phone.sync().pull();
        ChatDraft draft = phone.chats().getDraft(chat.toString());
        assertEquals("Half an ans", draft.text());
        assertEquals(answered, draft.replyToUuid());
        assertEquals(1, phone.chats().listDrafts().size());

        phone.chats().send(chat, ChatContent.text("Half an answer"), answered);
        alice.client().sync().pull();
        assertNull(alice.client().chats().getDraft(chat.toString()), "Sending on one device removes the draft on all");

        alice.client().chats().saveDraft(chat.toString(), "Again", null);
        alice.client().chats().saveDraft(chat.toString(), "", null);
        assertNull(alice.client().chats().getDraft(chat.toString()));
        assertThrows(RuntimeException.class, () -> alice.client().chats().saveDraft("nowhere", "Text", null));
    }

    @Test
    public void testDirectChatMute()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient phone = this.signIn(alice.identity());
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        alice.client().chats().saveDraft(ChatMessage.direct(chat), "Hello", null);
        alice.client().notifications().setAlertsMuted(chat, true);
        phone.sync().pull();
        assertTrue(phone.notifications().isAlertsMuted(chat));
        assertNotNull(phone.chats().getDraft(ChatMessage.direct(chat)));
        phone.notifications().setAlertsMuted(chat, false);
        alice.client().sync().pull();
        assertFalse(alice.client().notifications().isAlertsMuted(chat));
    }

    @Test
    public void testBoardThreadMuteAndSessionLifetime()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient phone = this.signIn(alice.identity());
        BoardAddress board = alice.client().boards().create(uniqueName("quiet"), BoardSettings.community("Quiet", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Noise", null, List.of());
        UUID postUuid = post.item().itemUuid();
        assertTrue(phone.boards().notificationsOn(board, postUuid));
        alice.client().boards().setNotifications(board, postUuid, false);
        alice.client().setSessionLifetime(Long.MAX_VALUE);
        phone.sync().pull();
        assertFalse(phone.boards().notificationsOn(board, postUuid));
        assertEquals(ServerProperty.SESSION_LIFETIME.clamp(Long.MAX_VALUE), phone.getSessionLifetime());
    }
}
