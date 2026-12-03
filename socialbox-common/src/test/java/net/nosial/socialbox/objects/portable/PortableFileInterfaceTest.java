package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Portable files check offline: exact signed bytes, edits by the same author, and signers vouched for by the authors'
 * account logs.
 */
public class PortableFileInterfaceTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final BoardAddress BOARD = BoardAddress.parse("!lounge@coffee.com");

    /**
     * An author and the log that lists its session.
     */
    private record Author(SigningKeyPair account, SigningKeyPair session, List<AccountLogEntry> log)
    {
        static Author create()
        {
            SigningKeyPair account = SigningKeyPair.generate();
            KeyExchangeKeyPair kex = SyncCryptography.accountKexKeyPair(ALICE, account);
            SigningKeyPair session = SigningKeyPair.generate();
            List<AccountLogEntry> log = new ArrayList<>();
            log.add(AccountLogEntry.genesis(ALICE, account, kex.publicKey()));
            AccountState state = AccountState.replay(ALICE, log);
            log.add(AccountLogEntry.create(state, ALICE, AccountLogEntryType.SESSION_ADD, session.publicKey(), KeyExchangeKeyPair.generate().publicKey(),
                    null, account));
            return new Author(account, session, log);
        }

        AuthorProof proof()
        {
            return new AuthorProof(ALICE, this.log);
        }
    }

    /**
     * A post with its edit, saved and read back with a passphrase; any change to its bytes is caught.
     */
    @Test
    public void testPost()
    {
        Author alice = Author.create();
        BoardContent original = BoardContent.of("Hello", "First", null, List.of());
        BoardContent edited = BoardContent.of("Hello", "First, edited", null, List.of());
        BoardItem post = BoardItem.create(BOARD, BoardItemType.POST, null, null, ALICE, original, alice.session());
        BoardItem edit = BoardItem.create(BOARD, BoardItemType.EDIT, post.itemUuid(), post.itemUuid(), ALICE, edited, alice.session());
        PostFileInterface file = new PostFileInterface(BOARD, false, List.of(new PostFileInterface.Signed(encode(post), null, encode(edit), encode(edited))),
                List.of(alice.proof()), List.of(), System.currentTimeMillis());
        assertTrue(file.check());

        PortableFileInterface read = PortableFileInterface.read(file.toBytes("secret"), "secret");
        PostFileInterface post2 = assertInstanceOf(PostFileInterface.class, read);
        assertEquals("First, edited", PostFileInterface.contentOf(post2.items().getFirst()).text());
        assertCryptography(() -> PortableFileInterface.read(file.toBytes("secret"), "wrong"));

        byte[] tampered = encode(BoardContent.of("Hello", "Something else", null, List.of()));
        assertFalse(new PostFileInterface(BOARD, false, List.of(new PostFileInterface.Signed(encode(post), null, encode(edit), tampered)), List.of(alice.proof()),
                List.of(), 0).check());
        assertFalse(new PostFileInterface(BOARD, false, file.items(), List.of(), List.of(), 0).check());
    }

    /**
     * Chat messages check offline; a signer the log does not list is refused.
     */
    @Test
    public void testChat()
    {
        Author alice = Author.create();
        String chat = ChatMessage.direct(Uuids.generate());
        ChatContent content = ChatContent.text("Remember this");
        ChatMessage message = ChatMessage.create(chat, ALICE, ChatMessageType.MESSAGE, null, null, content, alice.session());
        ChatFileInterface file = new ChatFileInterface(chat, ChatType.DIRECT, List.of(new ChatFileInterface.Signed(encode(message), ChatMessage.encode(content), null, null)),
                List.of(alice.proof()), List.of(), System.currentTimeMillis());
        assertTrue(file.check());
        assertInstanceOf(ChatFileInterface.class, PortableFileInterface.read(file.toBytes(null), null));

        ChatMessage stranger = ChatMessage.create(chat, ALICE, ChatMessageType.MESSAGE, null, null, content, SigningKeyPair.generate());
        assertFalse(new ChatFileInterface(chat, ChatType.DIRECT, List.of(new ChatFileInterface.Signed(encode(stranger), ChatMessage.encode(content), null, null)),
                List.of(alice.proof()), List.of(), 0).check());
        assertFalse(new ChatFileInterface("direct:other", ChatType.DIRECT, file.messages(), file.authors(), List.of(), 0).check());
    }

    /**
     * Encodes a value as it travels.
     */
    private static byte[] encode(Object value)
    {
        return Codec.encode(Encoding.MSGPACK, value);
    }
}
