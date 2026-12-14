package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.objects.p2p.IceServer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TurnCredentialsTest
{
    private static final long NOW = 1_700_000_000_000L;

    @Test
    public void usernameIsTheExpiryInSecondsAndAnId()
    {
        assertEquals("1700000000:0123abcd", TurnCredentials.username(1_700_000_000_999L, "0123abcd"));
    }

    @Test
    public void credentialIsBase64HmacSha1OfTheUsername()
    {
        assertEquals("JjzjHR8L4C3hxod2yfMIXrU7fPU=", TurnCredentials.credential("north", "1700000000:0123abcd"));
    }

    @Test
    public void readsIceServersUnderTheKeyAsAList() throws Exception
    {
        String body = "{\"iceServers\":[{\"urls\":[\"stun:stun.example:3478\"]},"
                + "{\"urls\":[\"turn:turn.example:3478?transport=udp\",\"turns:turn.example:5349\"],\"username\":\"u\",\"credential\":\"c\"}]}";
        List<IceServer> servers = TurnCredentials.parse(body.getBytes(StandardCharsets.UTF_8), NOW + 1000, NOW);
        assertEquals(2, servers.size());
        assertEquals(0, servers.get(0).expires());
        assertEquals(new IceServer(List.of("turn:turn.example:3478?transport=udp", "turns:turn.example:5349"), "u", "c", NOW + 1000), servers.get(1));
    }

    @Test
    public void readsOneEntryAndATopLevelList() throws Exception
    {
        byte[] one = "{\"iceServers\":{\"urls\":\"turn:t.example\",\"username\":\"u\",\"credential\":\"c\"}}".getBytes(StandardCharsets.UTF_8);
        byte[] list = "[{\"urls\":\"stun:s.example\"}]".getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of("turn:t.example"), TurnCredentials.parse(one, NOW + 1000, NOW).getFirst().urls());
        assertEquals(List.of("stun:s.example"), TurnCredentials.parse(list, NOW + 1000, NOW).getFirst().urls());
    }

    @Test
    public void dropsWhatADeviceCouldNotUse() throws Exception
    {
        String body = "{\"iceServers\":[{\"urls\":\"https://evil.example\"},{\"urls\":[\"stun:ok.example\",7]},"
                + "{\"urls\":\"turn:t.example\",\"username\":\"" + "x".repeat(600) + "\",\"credential\":\"c\"},{\"nothing\":true}]}";
        assertTrue(TurnCredentials.parse(body.getBytes(StandardCharsets.UTF_8), NOW + 1000, NOW).isEmpty());
        assertTrue(TurnCredentials.parse("{}".getBytes(StandardCharsets.UTF_8), NOW + 1000, NOW).isEmpty());
        assertTrue(TurnCredentials.parse("\"text\"".getBytes(StandardCharsets.UTF_8), NOW + 1000, NOW).isEmpty());
    }

    @Test
    public void usernameNeverNamesTheAccount()
    {
        String username = TurnCredentials.username(System.currentTimeMillis(), "id");
        assertFalse(username.contains("@"));
    }
}
