package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

public class MaliciousBoardTest extends SocialboxTestCase
{
    @Test
    public void testForgery()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser mallory = this.register("mallory", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().create(uniqueName("forum"), BoardSettings.community("Forum", null)).board();

        BoardContent content = BoardContent.of("I am Alice", null, null);
        BoardItem forged = BoardItem.create(board, BoardItemType.POST, null, null, alice.address(), content, mallory.client().getIdentityKeyPair());
        assertError(StandardError.INVALID_SIGNATURE, () -> mallory.client().call(StandardMethod.BOARDS_SEND, Map.of("board", board.toString(), "item",
                forged, "content", Codec.encode(Encoding.MSGPACK, content)), Object.class));

        BoardEntry selfPromotion = BoardEntry.create(board, alice.client().boards().getState(board), BoardEntryType.ROLE, mallory.address(),
                mallory.address(), SpaceRole.OWNER, null, null, null, mallory.client().getIdentityKeyPair());
        assertError(StandardError.SPACE_LOG_INVALID, () -> mallory.client().call(StandardMethod.BOARDS_APPEND, Map.of("board", board.toString(),
                "entries", List.of(selfPromotion)), Object.class));

        BoardEntry rewrite = BoardEntry.create(board, null, BoardEntryType.SETTINGS, alice.address(), null, null, null,
                BoardSettings.broadcast("Mine", null), null, SigningKeyPair.generate());
        assertError(StandardError.INVALID_SIGNATURE, () -> mallory.client().call(StandardMethod.BOARDS_APPEND, Map.of("board", board.toString(),
                "entries", List.of(rewrite)), Object.class));

        assertError(StandardError.NAME_TAKEN, () -> mallory.client().boards().create(alice.address().username(),
                BoardSettings.community("Squat", null)));

        String lounge = uniqueName("lounge");
        alice.client().chats().create(lounge, ChatSettings.group("Lounge", null));
        assertError(StandardError.NAME_TAKEN, () -> alice.client().boards().create(lounge, BoardSettings.community("Squat", null)));
    }
}
