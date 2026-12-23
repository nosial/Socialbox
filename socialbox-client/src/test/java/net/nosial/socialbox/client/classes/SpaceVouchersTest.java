package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpaceVouchersTest
{
    private static final ChatAddress CHAT = ChatAddress.parse("#group@coffee.com");
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private final SigningKeyPair phone = SigningKeyPair.generate();
    private final List<ChatEntry> log = this.log();

    @Test
    public void testNamedHeadCoversWhatCameBefore()
    {
        ChatEntry named = this.log.get(2);
        assertEquals(List.of(true, true, true, false), this.covered(CHAT, this.log, SpaceCryptography.logHead(CHAT, named.seq(), named.hash()), true));

        ChatEntry other = this.log.get(3);
        assertEquals(List.of(false, false, false, false), this.covered(CHAT, this.log, SpaceCryptography.logHead(CHAT, named.seq(), other.hash()), true));
    }

    @Test
    public void testHeadsCountForTheirOwnSpaceAndCompromisedSessionsOnly()
    {
        ChatEntry last = this.log.getLast();
        assertFalse(this.covered(CHAT, this.log, SpaceCryptography.logHead(ChatAddress.parse("#other@coffee.com"), last.seq(), last.hash()), true).contains(true));
        assertFalse(this.covered(CHAT, this.log, last.hash(), true).contains(true));
        assertFalse(this.covered(CHAT, this.log, SpaceCryptography.logHead(CHAT, last.seq(), last.hash()), false).contains(true));

        // A log with a hole is covered down to the hole
        List<ChatEntry> holed = List.of(this.log.get(0), this.log.get(2), this.log.get(3));
        assertEquals(List.of(false, true, true), this.covered(CHAT, holed, SpaceCryptography.logHead(CHAT, last.seq(), last.hash()), true));
    }

    @Test
    public void testNothingBeforeTheSessionWasAdded()
    {
        ChatEntry last = this.log.getLast();
        AccountSession later = this.session(last.time() + 3_600_000, SpaceCryptography.logHead(CHAT, last.seq(), last.hash()), true);
        assertFalse(new SpaceVouchers(CHAT, () -> this.log, (account, key) -> later).covers(last));
        assertFalse(new SpaceVouchers(CHAT, () -> this.log, (account, key) -> null).covers(last));
        assertTrue(new SpaceVouchers(CHAT, () -> this.log, (account, key) -> this.session(1_000, SpaceCryptography.logHead(CHAT, last.seq(), last.hash()), true)).covers(last));
    }

    private List<Boolean> covered(ChatAddress chat, List<ChatEntry> entries, byte[] head, boolean compromised)
    {
        AccountSession session = this.session(1_000, head, compromised);
        SpaceVouchers vouchers = new SpaceVouchers(chat, () -> entries, (account, key) -> session);
        return entries.stream().map(vouchers::covers).toList();
    }

    private AccountSession session(long added, byte[] head, boolean compromised)
    {
        return new AccountSession(this.phone.publicKey(), KeyExchangeKeyPair.generate().publicKey(), added, System.currentTimeMillis(), SessionStatus.REVOKED, null, null,
                compromised, List.of(head));
    }

    private List<ChatEntry> log()
    {
        List<ChatEntry> entries = new ArrayList<>();
        ChatState state = ChatState.empty(CHAT);
        for(int i = 0; i < 4; i++)
        {
            ChatEntry entry = ChatEntry.create(CHAT, i == 0 ? null : state, i == 0 ? ChatEntryType.CREATE : ChatEntryType.SETTINGS, OWNER, null, null, null,
                    ChatSettings.group("Title " + i, null), null, this.phone);
            state = state.apply(entry);
            entries.add(entry);
        }

        return entries;
    }
}
