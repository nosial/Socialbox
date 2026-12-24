package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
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
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS})
public class MaliciousBoardTest extends SocialboxTestCase
{
    @Test
    public void testForgery()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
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

    /**
     * Accounts, public boards and public chats share one namespace per server (core section 2.3), so a name claimed
     * by many at once, in all three ways, goes to exactly one of them.
     */
    @Test
    public void testParallelNameClaims()
    {
        int claimants = 12;
        List<TestUser> users = parallel(claimants, index -> this.register("claimant", this.home));
        String name = uniqueName("claim");
        List<Boolean> won = parallel(claimants, index ->
        {
            try
            {
                switch(index % 3)
                {
                    case 0 -> users.get(index).client().boards().create(name, BoardSettings.community("Mine", null));
                    case 1 -> users.get(index).client().chats().create(name, ChatSettings.group("Mine", null));
                    default -> this.registerAs(new PeerAddress(name, this.home));
                }

                return true;
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.NAME_TAKEN, e instanceof TransportException transport && transport.getReason() != null ? transport.getReason()
                        : e.getError(), e.getMessage());
                return false;
            }
        });

        assertEquals(1, won.stream().filter(Boolean::booleanValue).count(), won.toString());
    }

    private void registerAs(PeerAddress address)
    {
        this.track(SocialboxClient.builder().identity(IdentityFile.generate(address)).recoveryKey(RecoveryCode.generate().publicKey()).challengeHandler(challengeHandler(null, null)).connect());
    }
}
