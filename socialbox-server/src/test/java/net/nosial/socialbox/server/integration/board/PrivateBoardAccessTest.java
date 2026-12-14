package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

public class PrivateBoardAccessTest extends SocialboxTestCase
{

    @Test
    public void testServerSeesNothing()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().createPrivate(TestServers.COFFEE, BoardSettings.community("Hidden", null));
        alice.client().boards().postPrivate(board, "A secret title", "A secret text", List.of());
        SocialboxClient stranger = this.anonymous(TestServers.COFFEE, TransportType.TCP);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> stranger.call(StandardMethod.SPACES_GET_RECORDS, Map.of("space", board.toString()),
                Object.class));
        assertError(StandardError.NOT_FOUND, () -> alice.client().boards().resolve(board));
    }
}
