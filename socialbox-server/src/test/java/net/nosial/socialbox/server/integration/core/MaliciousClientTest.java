package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.SyncWrite;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MaliciousClientTest extends SocialboxTestCase
{
    @Test
    public void testForgedGenerations()
    {
        TestUser user = this.register("forgedgen", TestServers.COFFEE);
        SocialboxClient client = user.client();
        AccountState state = client.resolveOwnState();
        List<byte[]> secrets = client.requireKeyRing().getSecrets();
        byte[] secret = SyncCryptography.generateRootSecret();
        long number = state.getCurrentGeneration().number() + 1;
        TypedKey self = client.getIdentityKeyPair().publicKey();
        TypedKey encryptionKey = SyncCryptography.encryptionKeyPair(user.address(), number, secret).publicKey();
        List<byte[]> all = new ArrayList<>(secrets);
        all.add(secret);
        KeyBox ownBox = SyncCryptography.sealKeyBox(user.address(), self, client.getSessionIdentity().kexKeyPair().publicKey(), number, secret);
        KeyBox accountBox = SyncCryptography.sealKeyBox(user.address(), state.getAccountKexKey(), state.getAccountKexKey(), number, secret);

        AccountLogEntry stranger = AccountLogEntry.create(state, user.address(), AccountLogEntryType.GENERATION, encryptionKey, null,
                List.of(self), IdentityFile.generate(user.address()).accountKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(stranger), List.of(ownBox, accountBox)));

        AccountLogEntry valid = AccountLogEntry.create(state, user.address(), AccountLogEntryType.GENERATION, encryptionKey, null, List.of(self),
                client.getIdentityKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox)));
        KeyBox outsider = SyncCryptography.sealKeyBox(user.address(), SessionIdentity.generate(user.address()).signingKeyPair().publicKey(),
                state.getAccountKexKey(), number, secret);
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox, outsider)));

        KeyBox shortBox = SyncCryptography.sealKeyBox(user.address(), self, client.getSessionIdentity().kexKeyPair().publicKey(), number - 1,
                secrets.getLast());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(shortBox, accountBox)));

        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(
                List.of(user.identity().addSession(state, SessionIdentity.generate(user.address()))), List.of(ownBox)));

        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox)));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox),
                SyncCryptography.sealRootLink(user.address(), number - 1, secret, secrets.getLast())));

        assertEquals(state.getSeq(), client.resolveOwnState().getSeq());
        client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox), SyncCryptography.sealRootLink(user.address(), number, secret,
                secrets.getLast()));
        assertEquals(number, client.resolveOwnState().getCurrentGeneration().number());
    }

    @Test
    public void testRevokedSessionCannotRotate()
    {
        TestUser user = this.register("revokedrotate", TestServers.TEAPOT);
        SocialboxClient thief = this.signIn(user.identity());
        thief.requireKeyRing();
        SocialboxClient thiefWithoutIdentity = this.track(SocialboxClient.restore(thief.exportSession(true), null));
        user.client().revokeSession(user.identity(), thief.getIdentityKeyPair().publicKey());
        SocialboxException e = assertThrows(SocialboxException.class, () -> thiefWithoutIdentity.rotateRootSecret(List.of()));
        assertTrue(Set.of(StandardError.SESSION_EXPIRED, StandardError.SESSION_NOT_FOUND, StandardError.ACCOUNT_LOG_INVALID).contains(e.getError()));
    }

    @Test
    public void testRotationSpamIsLimited()
    {
        TestUser user = this.register("spam", TestServers.COFFEE);
        SocialboxClient signedIn = this.signIn(user.identity());
        signedIn.requireKeyRing();
        SocialboxClient thief = this.track(SocialboxClient.restore(signedIn.exportSession(true), null));
        SocialboxException e = assertThrows(SocialboxException.class, () ->
        {
            for(int i = 0; i < 64; i++)
            {
                thief.rotateRootSecret(List.of());
            }
        });
        assertEquals(StandardError.RATE_LIMITED, e.getError());
    }

    @Test
    public void testReplayedWrite()
    {
        TestUser user = this.register("replay", TestServers.TEAPOT);
        byte[] id = new byte[32];
        id[0] = 1;
        SyncWrite write = new SyncWrite(id, 0, 1, new byte[256 + Cryptography.SEAL_OVERHEAD]);
        user.client().sync().put(List.of(write));
        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(write)));
    }

    @Test
    public void testDeepPayload()
    {
        TestUser user = this.register("deep", TestServers.COFFEE);
        Map<String, Object> nested = new HashMap<>();
        Map<String, Object> current = nested;
        for(int i = 0; i < 64; i++)
        {
            Map<String, Object> next = new HashMap<>();
            current.put("x", next);
            current = next;
        }

        SocialboxException e = assertThrows(SocialboxException.class, () -> user.client().call("ping", nested, 0));
        assertTrue(Set.of(StandardError.RPC_BAD_REQUEST, StandardError.BAD_REQUEST, StandardError.RPC_INVALID_ARGUMENTS).contains(e.getError()),
                e.getError().toString());
        assertTrue(user.client().ping());
    }

    @Test
    public void testBotsAreNeverRegistered()
    {
        PeerAddress botAddress = new PeerAddress("e" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "bot",
                TestServers.COFFEE);
        assertTrue(botAddress.isBot());
        assertRefused(StandardError.USERNAME_RESERVED, () -> this.track(SocialboxClient.builder().identity(IdentityFile.generate(botAddress))
                .challengeHandler(challengeHandler(null, null)).connect()));
    }
}
