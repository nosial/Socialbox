package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CodecTest
{
    @Test
    public void testSignedObjectsRoundTrip()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        ServerInfo information = ServerInfo.create("example.com", CryptographyParameters.DEFAULT, List.of(new HostKey(host.publicKey(), 0)),
                List.of(TransportType.TCP, TransportType.HTTP), List.of(), ServerProperty.defaults(),
                new FileReference("alice@example.com", UUID.randomUUID(), new byte[32], "picture.jxl",
                        "image/jxl", 4000, 4 * 1024 * 1024), host, List.of());

        AccountLogEntry entry = sessionAdd();

        for(Encoding encoding : Encoding.values())
        {
            ServerInfo decodedInformation = Codec.decode(encoding, Codec.encode(encoding, information), ServerInfo.class);
            assertTrue(decodedInformation.verifySignature(), encoding.name());
            assertEquals(information.keys(), decodedInformation.keys());
            assertTrue(FileReference.same(information.picture(), decodedInformation.picture()), encoding.name());

            AccountLogEntry decodedEntry = Codec.decode(encoding, Codec.encode(encoding, entry), AccountLogEntry.class);
            assertTrue(decodedEntry.verifySignature(), encoding.name());
            assertTrue(Arrays.equals(entry.hash(), decodedEntry.hash()), encoding.name());
        }
    }

    @Test
    public void testWireFormat()
    {
        AccountLogEntry entry = sessionAdd();
        Map<String, Object> map = Codec.toMap(entry);
        assertTrue(map.containsKey("kex_key"));
        assertTrue(map.get("signature") instanceof byte[]);
        assertEquals("john@example.com", map.get("address"));
        assertEquals("session_add", map.get("type"));

        String json = new String(Codec.encode(Encoding.JSON, entry), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"key\":\"ml-dsa-65:"));
        assertTrue(json.contains("\"signature\":\"" + Base64Url.encode(entry.signature()) + "\""));
    }

    /**
     * Returns the second entry of a new account's log, which adds a session.
     *
     * @return The entry.
     */
    private static AccountLogEntry sessionAdd()
    {
        PeerAddress address = PeerAddress.parse("john@example.com");
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = AccountState.replay(address, List.of(AccountLogEntry.genesis(address, account,
                KeyExchangeKeyPair.generate().publicKey())));
        return AccountLogEntry.create(state, address, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account);
    }
}
