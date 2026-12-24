package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.objects.Standing;
import static org.junit.jupiter.api.Assertions.assertFalse;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.abstracts.AbstractSpaceReplay;
import net.nosial.socialbox.exceptions.TransportException;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PrivateReplayTest
{
    private static final SpaceLogHead HEAD = new SpaceLogHead(0, new byte[32]);
    private static final ChatAddress CHAT = ChatAddress.parse("#" + "ab".repeat(32) + "@coffee.com");
    private static final BoardAddress BOARD = BoardAddress.parse("!" + "cd".repeat(32) + "@coffee.com");
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final List<PeerAddress> MEMBERS = List.of(PeerAddress.parse("bob@teapot.com"), PeerAddress.parse("carol@coffee.com"), PeerAddress.parse("dave@teapot.com"));
    private static final SigningKeyPair FORGER = SigningKeyPair.generate();
    private static final long T0 = 1_800_000_000_000L;
    private static final long SKEW = 60_000;

    private final Map<PeerAddress, SigningKeyPair> keys = new HashMap<>();
    private final Map<PeerAddress, Long> revoked = new HashMap<>();

    public PrivateReplayTest()
    {
        this.keys.put(OWNER, SigningKeyPair.generate());
        MEMBERS.forEach(member -> this.keys.put(member, SigningKeyPair.generate()));
        this.revoked.put(MEMBERS.get(2), T0 + 400_000);
    }

    private boolean genuine(PeerAddress account, TypedKey signer, long time)
    {
        SigningKeyPair key = this.keys.get(account);
        return key != null && key.publicKey().equals(signer) && time < this.revoked.getOrDefault(account, Long.MAX_VALUE);
    }

    @Test
    public void testChatIncrementalMatchesFull()
    {
        int incrementalSteps = 0;
        for(long seed = 1; seed <= 10; seed++)
        {
            Random random = new Random(seed);
            ChatStream stream = new ChatStream(random);
            stream.generate(150);
            List<PrivateSpaceSession.Opened<ChatRecord>> records = stream.records;
            PrivateChatReplay incremental = new PrivateChatReplay(CHAT, this::genuine, null, 10_000);
            int size = 0;
            long now = T0;
            int steps = 0;
            while(size < records.size())
            {
                size = Math.min(records.size(), size + 1 + random.nextInt(random.nextInt(10) == 0 ? 40 : 8));
                now += random.nextInt(20_000);
                List<PrivateSpaceSession.Opened<ChatRecord>> prefix = records.subList(0, size);
                incremental.advance(1, size, from -> new ArrayList<>(prefix.subList(from, prefix.size())), now);
                PrivateChatReplay full = new PrivateChatReplay(CHAT, this::genuine, null, 10_000);
                full.advance(1, size, from -> new ArrayList<>(prefix.subList(from, prefix.size())), now);
                assertSameChat(full, incremental, "seed " + seed + " at " + size);
                steps++;
            }

            incrementalSteps += steps - incremental.getFullReplays();
            // A changed generation (an epoch learned later, new secrets) replays everything
            int before = incremental.getFullReplays();
            incremental.advance(2, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), now);
            assertEquals(before + 1, incremental.getFullReplays());
        }

        assertTrue(incrementalSteps > 0, "No read was incremental");
    }

    @Test
    public void testHonestChatStaysIncremental()
    {
        ChatStream stream = new ChatStream(new Random(7));
        stream.honest = true;
        stream.generate(1_000);
        PrivateChatReplay replay = new PrivateChatReplay(CHAT, this::genuine, null, 10_000);
        long now = T0;
        long incremental = 0;
        for(int size = 1; size <= stream.records.size(); size++)
        {
            int at = size;
            now = Math.max(now, stream.records.get(size - 1).stored());
            long started = System.nanoTime();
            replay.advance(1, size, from -> new ArrayList<>(stream.records.subList(from, at)), now);
            incremental = System.nanoTime() - started;
        }

        assertTrue(replay.getFullReplays() <= 1 + (now - T0) / 600_000, "replayed from the start " + replay.getFullReplays() + " times");
        long started = System.nanoTime();
        PrivateChatReplay full = new PrivateChatReplay(CHAT, this::genuine, null, 10_000);
        full.advance(1, stream.records.size(), from -> new ArrayList<>(stream.records.subList(from, stream.records.size())), now);
        System.out.printf("PrivateReplayTest: %d records, last read %.2f ms incremental, %.2f ms from the start%n", stream.records.size(),
                incremental / 1e6, (System.nanoTime() - started) / 1e6);
        assertSameChat(full, replay, "honest");
    }

    @Test
    public void testGoneAuthorsReplayUpToThePin()
    {
        BoardStream stream = new BoardStream(new Random(3));
        stream.generate(0);
        PeerAddress gone = MEMBERS.getFirst();
        long head = stream.head.getSeq();
        byte[] headHash = stream.head.getHash();
        // The member's account was deleted, so no log shows its session any more
        AbstractSpaceReplay.Signers signers = (account, signer, time) -> !account.equals(gone) && this.genuine(account, signer, time);
        List<PrivateSpaceSession.Opened<BoardRecord>> records = new ArrayList<>(stream.records);

        PrivateBoardReplay unpinned = new PrivateBoardReplay(BOARD, signers);
        unpinned.advance(1, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), T0);
        assertTrue(unpinned.getState().getSeq() < head, "Without a pin the gone member's join stops the log");

        PrivateBoardReplay pinned = new PrivateBoardReplay(BOARD, signers, () -> head);
        pinned.advance(1, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), T0);
        assertEquals(head, pinned.getState().getSeq());
        assertTrue(pinned.usedPinnedFallback());
        assertArrayEquals(headHash, pinned.getHash(head));

        // Past the pin the gone member's entries are checked again, and refused
        stream.entry(BoardEntryType.LEAVE, gone, null, null, 0, null);
        List<PrivateSpaceSession.Opened<BoardRecord>> later = new ArrayList<>(stream.records);
        pinned.advance(2, later.size(), from -> new ArrayList<>(later.subList(from, later.size())), T0);
        assertEquals(head, pinned.getState().getSeq());
    }

    @Test
    public void testSilentServersReplayUpToThePin()
    {
        BoardStream stream = new BoardStream(new Random(3));
        stream.generate(0);
        PeerAddress silent = MEMBERS.getFirst();
        long head = stream.head.getSeq();
        byte[] headHash = stream.head.getHash();
        int[] asked = {0};
        AbstractSpaceReplay.Signers signers = (account, signer, time) ->
        {
            if(account.domain().equals(silent.domain()))
            {
                asked[0]++;
                throw new TransportException("No answer");
            }

            return this.genuine(account, signer, time);
        };
        List<PrivateSpaceSession.Opened<BoardRecord>> records = new ArrayList<>(stream.records);

        PrivateBoardReplay unpinned = new PrivateBoardReplay(BOARD, signers);
        assertThrows(TransportException.class, () -> unpinned.advance(1, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), T0));

        asked[0] = 0;
        PrivateBoardReplay pinned = new PrivateBoardReplay(BOARD, signers, () -> head);
        pinned.advance(1, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), T0);
        assertEquals(head, pinned.getState().getSeq());
        assertArrayEquals(headHash, pinned.getHash(head));
        assertTrue(pinned.usedPinnedFallback(), "the caller must compare the pin");
        assertEquals(1, asked[0], "a silent server is asked once");
        assertTrue(pinned.takeUnreachable() != null);

        // Past the pin nothing shows who signed, so the read fails as long as the server is silent
        stream.entry(BoardEntryType.LEAVE, silent, null, null, 0, null);
        List<PrivateSpaceSession.Opened<BoardRecord>> later = new ArrayList<>(stream.records);
        assertThrows(TransportException.class, () -> pinned.advance(2, later.size(), from -> new ArrayList<>(later.subList(from, later.size())), T0));
    }

    @Test
    public void testStandingsShowGoneAuthorsToNewReaders()
    {
        PeerAddress gone = MEMBERS.getFirst();
        AbstractSpaceReplay.Signers signers = new AbstractSpaceReplay.Signers()
        {
            @Override
            public boolean isGenuine(PeerAddress account, TypedKey signer, long time)
            {
                return !account.equals(gone) && PrivateReplayTest.this.genuine(account, signer, time);
            }

            @Override
            public boolean isGenuine(PeerAddress account, TypedKey signer, long time, Standing standing)
            {
                return this.isGenuine(account, signer, time) || (standing != null && account.equals(standing.address()) && signer.equals(standing.sessionKey()));
            }
        };

        TypedKey key = this.keys.get(gone).publicKey();
        for(TypedKey named : List.of(key, FORGER.publicKey()))
        {
            BoardStream stream = new BoardStream(new Random(4));
            stream.standing = new Standing(gone, named, StandingStatus.ACTIVE, 1, new byte[32], T0, T0 + 1, FORGER.publicKey(), new byte[0]);
            stream.generate(0);
            PrivateBoardReplay replay = new PrivateBoardReplay(BOARD, signers);
            replay.advance(1, stream.records.size(), from -> new ArrayList<>(stream.records.subList(from, stream.records.size())), T0);
            assertEquals(named.equals(key), replay.getState().getSeq() == stream.head.getSeq(), "The standing must be about the key that signed");
            assertFalse(replay.usedPinnedFallback());
        }
    }

    private AbstractSpaceReplay.Signers withGone(PeerAddress gone)
    {
        return new AbstractSpaceReplay.Signers()
        {
            @Override
            public boolean isGenuine(PeerAddress account, TypedKey signer, long time)
            {
                return PrivateReplayTest.this.genuine(account, signer, time);
            }

            @Override
            public AuthorStatus statusOf(PeerAddress account, TypedKey signer, long time, List<Standing> standings)
            {
                return !account.equals(gone) ? AbstractSpaceReplay.Signers.super.statusOf(account, signer, time, standings) :
                        standings.isEmpty() ? AuthorStatus.UNCONFIRMED : AuthorStatus.DELETED;
            }
        };
    }

    private static Standing standing(PeerAddress account, TypedKey key)
    {
        return new Standing(account, key, StandingStatus.ACTIVE, 1, new byte[32], T0, T0 + 1, FORGER.publicKey(), new byte[0]);
    }

    private PrivateChatReplay replayChat(ChatStream stream, PeerAddress gone)
    {
        PrivateChatReplay replay = new PrivateChatReplay(CHAT, this.withGone(gone), null, 10_000);
        replay.advance(1, stream.records.size(), from -> new ArrayList<>(stream.records.subList(from, stream.records.size())), stream.clock);
        return replay;
    }

    private static ChatMessageView viewOf(PrivateChatReplay replay, ChatMessage message)
    {
        return replay.getCache().views(replay.getState()).stream().filter(view -> view.message().messageUuid().equals(message.messageUuid())).findFirst().orElse(null);
    }

    @Test
    public void testMessagesOfGoneAuthorsAreLabelled()
    {
        PeerAddress gone = MEMBERS.getFirst();
        SigningKeyPair key = this.keys.get(gone);
        ChatContent content = new ChatContent("Hello", List.of(OWNER), null, null, null, null, 0, null).withLogHead(HEAD);

        // Proven by the standing beside another of its messages, whichever comes first
        ChatStream proven = new ChatStream(new Random(11));
        proven.generate(0);
        ChatMessage before = proven.sign(gone, ChatMessageType.MESSAGE, null, proven.clock, key, false, content);
        ChatMessage beside = proven.sign(gone, ChatMessageType.MESSAGE, null, proven.clock, key, false, content);
        proven.emit(new ChatRecord(null, before, content));
        proven.emit(new ChatRecord(null, beside, content, standing(gone, key.publicKey())));
        PrivateChatReplay replay = this.replayChat(proven, gone);
        assertEquals(AuthorStatus.DELETED, viewOf(replay, before).author());
        assertEquals(AuthorStatus.DELETED, viewOf(replay, beside).author());
        assertEquals(List.of(OWNER), viewOf(replay, before).content().mentions());

        // Another member cannot vouch for the key, and what is not proven is its words alone
        ChatStream unproven = new ChatStream(new Random(12));
        unproven.generate(0);
        ChatMessage alone = unproven.sign(gone, ChatMessageType.MESSAGE, null, unproven.clock, key, false, content);
        ChatMessage helper = unproven.sign(OWNER, ChatMessageType.MESSAGE, null, unproven.clock, this.keys.get(OWNER), false, content);
        unproven.emit(new ChatRecord(null, alone, content));
        unproven.emit(new ChatRecord(null, helper, content, standing(gone, key.publicKey())));
        replay = this.replayChat(unproven, gone);
        assertEquals(AuthorStatus.UNCONFIRMED, viewOf(replay, alone).author());
        assertEquals("Hello", viewOf(replay, alone).content().plainText());
        assertTrue(viewOf(replay, alone).content().mentions().isEmpty());
        assertEquals(AuthorStatus.VERIFIED, viewOf(replay, helper).author());
    }

    @Test
    public void testTwoMembersNamingAnotherLogShowAFork()
    {
        SpaceLogHead other = new SpaceLogHead(0, Cryptography.hash(new byte[]{1}));
        ChatContent same = ChatContent.text("Same log").withLogHead(HEAD);
        ChatContent differs = ChatContent.text("Other log").withLogHead(other);
        ChatContent silent = ChatContent.text("No log");
        ChatStream stream = new ChatStream(new Random(15));
        stream.generate(0);
        List<ChatMessage> sent = new ArrayList<>();
        for(ChatContent content : List.of(same, differs, silent))
        {
            sent.add(stream.sign(OWNER, ChatMessageType.MESSAGE, null, stream.clock, this.keys.get(OWNER), false, content));
            stream.emit(new ChatRecord(null, sent.getLast(), content));
        }

        PrivateChatReplay replay = this.replayAgainst(stream, HEAD);
        assertEquals(AuthorStatus.VERIFIED, viewOf(replay, sent.get(0)).author());
        assertEquals(AuthorStatus.WITNESS_INVALID, viewOf(replay, sent.get(1)).author());
        assertNull(viewOf(replay, sent.get(2)));
        // One member alone may be the one that lies
        assertFalse(replay.isForked());

        PeerAddress member = MEMBERS.getFirst();
        stream.emit(new ChatRecord(null, stream.sign(member, ChatMessageType.MESSAGE, null, stream.clock, this.keys.get(member), false, differs), differs));
        assertTrue(this.replayAgainst(stream, HEAD).isForked());
    }

    private PrivateChatReplay replayAgainst(ChatStream stream, SpaceLogHead served)
    {
        PrivateChatReplay replay = new PrivateChatReplay(CHAT, this.withGone(MEMBERS.getLast()), null, 10_000);
        replay.compareHeads(head -> head.is(served.position(), served.hash()));
        replay.advance(1, stream.records.size(), from -> new ArrayList<>(stream.records.subList(from, stream.records.size())), stream.clock);
        return replay;
    }

    @Test
    public void testUnprovenAuthorsChangeNothing()
    {
        PeerAddress gone = MEMBERS.getFirst();
        SigningKeyPair key = this.keys.get(gone);
        ChatContent content = ChatContent.text("Mine").withLogHead(HEAD);
        ChatContent changed = ChatContent.text("Changed").withLogHead(HEAD);
        ChatStream stream = new ChatStream(new Random(13));
        stream.generate(0);
        ChatMessage mine = stream.sign(gone, ChatMessageType.MESSAGE, null, stream.clock, key, false, content);
        stream.emit(new ChatRecord(null, mine, content, standing(gone, key.publicKey())));

        // Written in the same name with a key nothing vouches for, and dated far back to make the real message look late
        ChatMessage forged = stream.sign(gone, ChatMessageType.MESSAGE, null, T0 - SKEW * 10, FORGER, false, content);
        stream.emit(new ChatRecord(null, stream.sign(gone, ChatMessageType.EDIT, mine.messageUuid(), stream.clock, FORGER, false, changed), changed));
        stream.emit(new ChatRecord(null, stream.sign(gone, ChatMessageType.REACTION, mine.messageUuid(), stream.clock, FORGER, false, ChatContent.reaction("👍").withLogHead(HEAD)),
                ChatContent.reaction("👍").withLogHead(HEAD)));
        stream.emit(new ChatRecord(null, stream.sign(gone, ChatMessageType.DELETE, mine.messageUuid(), stream.clock, FORGER, false, null), null));
        stream.emit(new ChatRecord(null, forged, content));
        ChatMessageView view = viewOf(this.replayChat(stream, gone), mine);
        assertEquals(AuthorStatus.DELETED, view.author());
        assertEquals("Mine", view.content().plainText());
        assertFalse(view.deleted());
        assertTrue(view.reactions().isEmpty());
    }

    @Test
    public void testUnprovenVotesAreNotCounted()
    {
        PeerAddress gone = MEMBERS.getFirst();
        SigningKeyPair key = this.keys.get(gone);
        for(boolean proven : List.of(true, false))
        {
            BoardStream stream = new BoardStream(new Random(14));
            stream.generate(0);
            stream.item(gone, BoardItemType.POST, null, null, stream.clock, key);
            BoardItem post = stream.items.getFirst();
            stream.item(gone, BoardItemType.DELETE, post.itemUuid(), post.itemUuid(), stream.clock, FORGER);
            BoardVote unsigned = new BoardVote(BOARD, post.itemUuid(), gone, 1, stream.clock, key.publicKey(), new byte[0]);
            stream.emit(new BoardRecord(null, null, null, new BoardVote(BOARD, post.itemUuid(), gone, 1, stream.clock, key.publicKey(), key.sign(unsigned.tbs())),
                    proven ? standing(gone, key.publicKey()) : null));
            PrivateBoardReplay replay = new PrivateBoardReplay(BOARD, this.withGone(gone));
            replay.advance(1, stream.records.size(), from -> new ArrayList<>(stream.records.subList(from, stream.records.size())), stream.clock);
            BoardItemView view = replay.views().getFirst();
            assertEquals(proven ? AuthorStatus.DELETED : AuthorStatus.UNCONFIRMED, view.author());
            assertEquals(proven ? 1 : 0, view.score());
            assertFalse(view.deleted());
        }
    }

    @Test
    public void testTransportFailuresAreNoVerdict()
    {
        BoardStream stream = new BoardStream(new Random(5));
        stream.generate(0);
        List<PrivateSpaceSession.Opened<BoardRecord>> records = new ArrayList<>(stream.records);
        PrivateBoardReplay replay = new PrivateBoardReplay(BOARD, (account, signer, time) ->
        {
            if(account.equals(MEMBERS.getFirst()))
            {
                throw new TransportException("The account's server did not answer");
            }

            return this.genuine(account, signer, time);
        });
        assertThrows(TransportException.class, () -> replay.advance(1, records.size(), from -> new ArrayList<>(records.subList(from, records.size())), T0));
    }

    @Test
    public void testBoardIncrementalMatchesFull()
    {
        for(long seed = 1; seed <= 8; seed++)
        {
            Random random = new Random(seed * 31);
            BoardStream stream = new BoardStream(random);
            stream.generate(120);
            List<PrivateSpaceSession.Opened<BoardRecord>> records = stream.records;
            PrivateBoardReplay incremental = new PrivateBoardReplay(BOARD, this::genuine);
            int size = 0;
            long now = T0;
            while(size < records.size())
            {
                size = Math.min(records.size(), size + 1 + random.nextInt(8));
                now += random.nextInt(20_000);
                List<PrivateSpaceSession.Opened<BoardRecord>> prefix = records.subList(0, size);
                incremental.advance(1, size, from -> new ArrayList<>(prefix.subList(from, prefix.size())), now);
                PrivateBoardReplay full = new PrivateBoardReplay(BOARD, this::genuine);
                full.advance(1, size, from -> new ArrayList<>(prefix.subList(from, prefix.size())), now);
                String where = "seed " + seed + " at " + size;
                assertEquals(full.getState().getSeq(), incremental.getState().getSeq(), where);
                assertArrayEquals(full.getState().getHash(), incremental.getState().getHash(), where);
                List<BoardItemView> expected = full.views();
                List<BoardItemView> actual = incremental.views();
                assertEquals(expected, actual, where);
            }
        }
    }

    private static void assertSameChat(PrivateChatReplay full, PrivateChatReplay incremental, String where)
    {
        ChatState expected = full.getState();
        ChatState actual = incremental.getState();
        assertEquals(expected.getSeq(), actual.getSeq(), where);
        assertArrayEquals(expected.getHash(), actual.getHash(), where);
        assertEquals(expected.getMembers(), actual.getMembers(), where);
        assertEquals(expected.getMutes(), actual.getMutes(), where);
        assertEquals(expected.getBans(), actual.getBans(), where);
        assertEquals(expected.getPinned(), actual.getPinned(), where);
        assertEquals(full.getServices(), incremental.getServices(), where);
        assertEquals(full.getCache().views(expected), incremental.getCache().views(actual), where);
    }

    private final class ChatStream
    {
        private final Random random;
        private final List<PrivateSpaceSession.Opened<ChatRecord>> records = new ArrayList<>();
        private final List<ChatMessage> messages = new ArrayList<>();
        private final Deque<ChatRecord> deferred = new ArrayDeque<>();
        private ChatState head = ChatState.empty(CHAT);
        private long clock = T0;
        private long modseq;
        private boolean honest;

        private ChatStream(Random random)
        {
            this.random = random;
        }

        private void generate(int operations)
        {
            this.entry(ChatEntryType.CREATE, OWNER, null, null, 0, ChatSettings.privateGroup("Test", null));
            for(PeerAddress member : MEMBERS)
            {
                this.entry(ChatEntryType.INVITE, OWNER, member, null, 0, null);
                this.entry(ChatEntryType.JOIN, member, null, null, 0, null);
            }

            for(int i = 0; i < operations; i++)
            {
                this.clock += this.random.nextInt(5_000);
                int roll = this.random.nextInt(100);
                PeerAddress author = this.random.nextInt(4) == 0 ? OWNER : MEMBERS.get(this.random.nextInt(MEMBERS.size()));
                if(this.honest)
                {
                    roll = roll < 85 ? roll % 40 : 60 + roll % 10;
                }

                if(roll < 40)
                {
                    this.message(author, ChatMessageType.MESSAGE, null, this.clock + this.random.nextInt(4_000) - 2_000, this.keys(author), false);
                }
                else if(roll < 46)
                {
                    long time = this.random.nextBoolean() ? this.clock - SKEW * (2 + this.random.nextInt(10)) : this.clock + SKEW * (2 + this.random.nextInt(4));
                    this.message(author, ChatMessageType.MESSAGE, null, time, this.keys(author), false);
                }
                else if(roll < 50)
                {
                    this.message(author, ChatMessageType.MESSAGE, null, this.clock, FORGER, false);
                }
                else if(roll < 53)
                {
                    this.message(author, ChatMessageType.MESSAGE, null, this.clock, this.keys(author), true);
                }
                else if(roll < 60 && !this.messages.isEmpty())
                {
                    ChatMessage target = this.messages.get(this.random.nextInt(this.messages.size()));
                    ChatMessageType type = switch(this.random.nextInt(3))
                    {
                        case 0 -> ChatMessageType.EDIT;
                        case 1 -> ChatMessageType.REACTION;
                        default -> ChatMessageType.DELETE;
                    };
                    PeerAddress actor = this.random.nextBoolean() ? target.author() : author;
                    this.message(actor, type, target.messageUuid(), this.clock, this.keys(actor), false);
                }
                else if(roll < 68)
                {
                    PeerAddress member = MEMBERS.get(this.random.nextInt(MEMBERS.size()));
                    boolean on = this.random.nextBoolean();
                    long until = this.random.nextBoolean() ? 0 : this.clock + SKEW * (1 + this.random.nextInt(4));
                    if(this.random.nextInt(3) == 0)
                    {
                        this.entry(on ? ChatEntryType.BAN : ChatEntryType.UNBAN, OWNER, member, null, on ? until : 0, null);
                    }
                    else
                    {
                        this.entry(on ? ChatEntryType.MUTE : ChatEntryType.UNMUTE, OWNER, member, null, on ? until : 0, null);
                    }
                }
                else if(roll < 74 && !this.messages.isEmpty())
                {
                    ChatMessage target = this.messages.get(this.random.nextInt(this.messages.size()));
                    ChatEntryType type = this.random.nextBoolean() ? ChatEntryType.PIN : ChatEntryType.REMOVE_MESSAGE;
                    // Sometimes naming the wrong author
                    PeerAddress named = this.random.nextInt(5) == 0 ? OWNER : target.author();
                    this.entry(type, OWNER, named, target.messageUuid(), 0, null);
                }
                else if(roll < 78)
                {
                    // An entry acting on a message the origin places only later
                    ChatMessage later = this.sign(author, ChatMessageType.MESSAGE, null, this.clock, this.keys(author), false, ChatContent.text("later").withLogHead(HEAD));
                    this.entry(ChatEntryType.REMOVE_MESSAGE, OWNER, author, later.messageUuid(), 0, null);
                    this.deferred.add(new ChatRecord(null, later, ChatContent.text("later").withLogHead(HEAD)));
                }
                else if(roll < 80)
                {
                    // Two entries racing for the next seq, the first acting on a message the origin places only later. Once it
                    // arrives, the first wins
                    ChatMessage later = this.sign(author, ChatMessageType.MESSAGE, null, this.clock, this.keys(author), false, ChatContent.text("raced").withLogHead(HEAD));
                    ChatEntry first = this.signEntry(ChatEntryType.REMOVE_MESSAGE, OWNER, author, later.messageUuid(), 0, null, this.keys(OWNER));
                    ChatEntry second = this.signEntry(ChatEntryType.MUTE, OWNER, MEMBERS.getFirst(), null, 0, null, this.keys(OWNER));
                    this.emit(new ChatRecord(first, null, null));
                    this.emit(new ChatRecord(second, null, null));
                    this.deferred.add(new ChatRecord(null, later, ChatContent.text("raced").withLogHead(HEAD)));
                    try
                    {
                        this.head = this.head.apply(first);
                    }
                    catch(RuntimeException ignored)
                    {
                        // An invalid entry is just noise
                    }
                }
                else if(roll < 82)
                {
                    // A forged entry racing for the next seq, before the real one
                    this.emit(new ChatRecord(this.signEntry(ChatEntryType.MUTE, OWNER, MEMBERS.getFirst(), null, 0, null, FORGER), null, null));
                    this.entry(ChatEntryType.PIN, OWNER, null, null, 0, null);
                }
                else if(roll < 85)
                {
                    // Backdated past the log's head, or out of the chain
                    this.emit(new ChatRecord(this.signEntry(ChatEntryType.MUTE, OWNER, MEMBERS.get(1), null, 0, null, this.keys(OWNER), this.clock - SKEW * 5),
                            null, null));
                }

                if(!this.deferred.isEmpty() && this.random.nextInt(4) == 0)
                {
                    this.emit(this.deferred.poll());
                }
            }

            while(!this.deferred.isEmpty())
            {
                this.emit(this.deferred.poll());
            }
        }

        private SigningKeyPair keys(PeerAddress account)
        {
            return PrivateReplayTest.this.keys.get(account);
        }

        private void emit(ChatRecord record)
        {
            this.modseq += 1 + this.random.nextInt(3);
            this.records.add(new PrivateSpaceSession.Opened<>(record, this.modseq, this.clock + this.random.nextInt(2_000)));
        }

        private ChatMessage sign(PeerAddress author, ChatMessageType type, UUID target, long time, SigningKeyPair key, boolean tamper, ChatContent content)
        {
            byte[] hash = Cryptography.hash(ChatMessage.encode(content));
            ChatMessage unsigned = new ChatMessage(CHAT.toString(), Uuids.generate(), author, type, target, null, hash, time, key.publicKey(), new byte[0]);
            byte[] signature = key.sign(unsigned.tbs());
            if(tamper)
            {
                signature = Arrays.copyOf(signature, signature.length);
                signature[0] ^= 1;
            }

            return new ChatMessage(CHAT.toString(), unsigned.messageUuid(), author, type, target, null, hash, time, key.publicKey(), signature);
        }

        private void message(PeerAddress author, ChatMessageType type, UUID target, long time, SigningKeyPair key, boolean tamper)
        {
            ChatContent content = type == ChatMessageType.REACTION ? ChatContent.reaction("👍").withLogHead(HEAD) : type == ChatMessageType.DELETE ? null :
                    ChatContent.text("m" + this.random.nextInt(1_000)).withLogHead(HEAD);
            ChatMessage message = this.sign(author, type, target, time, key, tamper, content);
            // The content carried is the one signed for, except for the odd mismatch
            this.emit(new ChatRecord(null, message, this.random.nextInt(20) == 0 ? ChatContent.text("other").withLogHead(HEAD) : content));
            if(type == ChatMessageType.MESSAGE)
            {
                this.messages.add(message);
            }
        }

        private ChatEntry signEntry(ChatEntryType type, PeerAddress actor, PeerAddress target, UUID messageUuid, long until, ChatSettings settings, SigningKeyPair key)
        {
            return this.signEntry(type, actor, target, messageUuid, until, settings, key, this.clock);
        }

        private ChatEntry signEntry(ChatEntryType type, PeerAddress actor, PeerAddress target, UUID messageUuid, long until, ChatSettings settings,
                                    SigningKeyPair key, long time)
        {
            long seq = this.head.getSeq() + 1;
            byte[] prev = this.head.getHash() == null ? new byte[0] : this.head.getHash();
            byte[] epochKeys = type == ChatEntryType.CREATE ? SpaceCryptography.epochKeys(1, key.publicKey(), key.publicKey()) : null;
            ChatEntry unsigned = new ChatEntry(CHAT, seq, prev, type, actor, target, null, null, settings, messageUuid, until, epochKeys, time, key.publicKey(),
                    new byte[0]);
            return new ChatEntry(CHAT, seq, prev, type, actor, target, null, null, settings, messageUuid, until, epochKeys, time, key.publicKey(),
                    key.sign(unsigned.tbs()));
        }

        private void entry(ChatEntryType type, PeerAddress actor, PeerAddress target, UUID messageUuid, long until, ChatSettings settings)
        {
            ChatEntry entry = this.signEntry(type, actor, target, messageUuid, until, settings, this.keys(actor));
            this.emit(new ChatRecord(entry, null, null));
            try
            {
                this.head = this.head.apply(entry);
            }
            catch(RuntimeException ignored)
            {
                // An invalid entry is noise the replay must ignore alike
            }
        }
    }

    private final class BoardStream
    {
        private final Random random;
        private final List<PrivateSpaceSession.Opened<BoardRecord>> records = new ArrayList<>();
        private final List<BoardItem> items = new ArrayList<>();
        private Standing standing;
        private BoardState head = BoardState.empty(BOARD, BoardType.PRIVATE);
        private long clock = T0;
        private long modseq;

        private BoardStream(Random random)
        {
            this.random = random;
        }

        private SigningKeyPair keys(PeerAddress account)
        {
            return PrivateReplayTest.this.keys.get(account);
        }

        private void generate(int operations)
        {
            this.entry(BoardEntryType.CREATE, OWNER, null, null, 0, new BoardSettings("Club", null, SpacePosting.MEMBERS, true, true, true, true, false));
            for(PeerAddress member : MEMBERS)
            {
                this.entry(BoardEntryType.INVITE, OWNER, member, null, 0, null);
                this.entry(BoardEntryType.JOIN, member, null, null, 0, null);
            }

            for(int i = 0; i < operations; i++)
            {
                this.clock += this.random.nextInt(5_000);
                PeerAddress author = this.random.nextInt(4) == 0 ? OWNER : MEMBERS.get(this.random.nextInt(MEMBERS.size()));
                int roll = this.random.nextInt(100);
                long time = roll % 9 == 0 ? this.clock - SKEW * (2 + this.random.nextInt(8)) : roll % 13 == 0 ? this.clock + SKEW * 3 : this.clock;
                SigningKeyPair key = roll % 17 == 0 ? FORGER : this.keys(author);
                if(roll < 35 || this.items.isEmpty())
                {
                    this.item(author, BoardItemType.POST, null, null, time, key);
                }
                else if(roll < 60)
                {
                    BoardItem parent = this.items.get(this.random.nextInt(this.items.size()));
                    BoardItemType type = switch(this.random.nextInt(4))
                    {
                        case 0 -> BoardItemType.EDIT;
                        case 1 -> BoardItemType.DELETE;
                        default -> BoardItemType.COMMENT;
                    };
                    this.item(type == BoardItemType.COMMENT ? author : parent.author(), type, parent.itemUuid(), parent.rootUuid() == null ?
                            parent.itemUuid() : parent.rootUuid(), time, key);
                }
                else if(roll < 80)
                {
                    BoardItem target = this.items.get(this.random.nextInt(this.items.size()));
                    long voteTime = time;
                    BoardVote unsigned = new BoardVote(BOARD, target.itemUuid(), author, this.random.nextBoolean() ? 1 : -1, voteTime, key.publicKey(), new byte[0]);
                    this.emit(new BoardRecord(null, null, null, new BoardVote(BOARD, target.itemUuid(), author, unsigned.value(), voteTime, key.publicKey(), key.sign(unsigned.tbs()))));
                }
                else if(roll < 90)
                {
                    PeerAddress member = MEMBERS.get(this.random.nextInt(MEMBERS.size()));
                    boolean on = this.random.nextBoolean();
                    BoardEntryType type = this.random.nextBoolean() ? (on ? BoardEntryType.MUTE : BoardEntryType.UNMUTE) : on ? BoardEntryType.BAN : BoardEntryType.UNBAN;
                    this.entry(type, OWNER, member, null, on && this.random.nextBoolean() ? this.clock + SKEW * 2 : 0, null);
                }
                else
                {
                    BoardItem target = this.items.get(this.random.nextInt(this.items.size()));
                    this.entry(this.random.nextBoolean() ? BoardEntryType.PIN : BoardEntryType.REMOVE_ITEM, OWNER, target.author(), target.itemUuid(), 0, null);
                }
            }
        }

        private void emit(BoardRecord record)
        {
            this.modseq += 1 + this.random.nextInt(3);
            this.records.add(new PrivateSpaceSession.Opened<>(record, this.modseq, this.clock + this.random.nextInt(2_000)));
        }

        private void item(PeerAddress author, BoardItemType type, UUID parent, UUID root, long time, SigningKeyPair key)
        {
            BoardContent content = type == BoardItemType.DELETE ? null : BoardContent.of("t", "x" + this.random.nextInt(100), List.of()).withLogHead(HEAD);
            byte[] hash = Cryptography.hash(BoardItem.encode(content));
            BoardItem unsigned = new BoardItem(BOARD, Uuids.generate(), type, parent, root, author, hash, time, key.publicKey(), new byte[0]);
            BoardItem item = new BoardItem(BOARD, unsigned.itemUuid(), type, parent, root, author, hash, time, key.publicKey(), key.sign(unsigned.tbs()));
            this.emit(new BoardRecord(null, item, content, null));
            if(type == BoardItemType.POST || type == BoardItemType.COMMENT)
            {
                this.items.add(item);
            }
        }

        private void entry(BoardEntryType type, PeerAddress actor, PeerAddress target, UUID itemUuid, long until, BoardSettings settings)
        {
            long seq = this.head.getSeq() + 1;
            byte[] prev = this.head.getHash() == null ? new byte[0] : this.head.getHash();
            SigningKeyPair key = this.keys(actor);
            byte[] epochKeys = type == BoardEntryType.CREATE ? SpaceCryptography.epochKeys(1, key.publicKey(), key.publicKey()) : null;
            BoardEntry unsigned = new BoardEntry(BOARD, seq, prev, type, actor, target, null, null, settings, itemUuid, until, epochKeys, this.clock, key.publicKey(), new byte[0]);
            BoardEntry entry = new BoardEntry(BOARD, seq, prev, type, actor, target, null, null, settings, itemUuid, until, epochKeys, this.clock, key.publicKey(), key.sign(unsigned.tbs()));
            this.emit(new BoardRecord(entry, null, null, null, this.standing));
            try
            {
                this.head = this.head.apply(entry);
            }
            catch(RuntimeException ignored)
            {
                // An invalid entry is just noise
            }
        }
    }
}
