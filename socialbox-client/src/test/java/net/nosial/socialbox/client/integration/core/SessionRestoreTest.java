package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.StandardError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRestoreTest extends SocialboxTestCase
{
    @Test
    public void testRestoreSession()
    {
        TestUser user = this.register("export", this.home);
        byte[] exported = user.client().exportSession(true).export(null);
        user.client().close();

        SocialboxClient restored = this.track(SocialboxClient.restore(SessionFile.fromBytes(exported, null), null));
        assertTrue(restored.getSessionInfo().authenticated());
        assertEquals(user.address(), restored.getSelf().address());
        restored.sync().put(SyncMethods.SETTINGS, "note", "still here".getBytes());
        assertEquals("still here", new String(restored.sync().get(SyncMethods.SETTINGS, "note")));
    }

    @Test
    public void testProtectedFiles(@TempDir Path directory) throws IOException
    {
        TestUser user = this.register("protected", this.remote);
        Path sessionPath = directory.resolve("session.json");
        user.client().exportSession(false).save(sessionPath, "session passphrase");
        assertCryptography(() -> SessionFile.load(sessionPath, "wrong"));
        assertCryptography(() -> SessionFile.load(sessionPath, null));
        assertTrue(this.track(SocialboxClient.restore(SessionFile.load(sessionPath, "session passphrase"), null)).ping());

        Path identityPath = directory.resolve("identity.json");
        user.identity().save(identityPath, "identity passphrase");
        assertCryptography(() -> IdentityFile.load(identityPath, "wrong"));
        IdentityFile loaded = IdentityFile.load(identityPath, "identity passphrase");
        assertEquals(user.address(), loaded.address());
        assertTrue(this.signIn(loaded).getSessionInfo().authenticated());
    }

    /**
     * The session a file names or the one renewed from it can be renewed, because the answer of a renewal may have been lost.
     */
    @Test
    public void testRestoreTwice()
    {
        TestUser user = this.register("twice", this.home);
        SessionFile file = user.client().exportSession(true);
        SocialboxClient first = this.track(SocialboxClient.restore(file, null));
        assertEquals(user.client().getSessionInfo().created(), first.getSessionInfo().created());
        assertNotEquals(file.sessionUuid(), first.getSessionUuid());

        // The first use of the new session ended the old one, whose client renews with its next call
        assertError(StandardError.SESSION_EXPIRED, user.client()::ping);
        assertTrue(user.client().ping());
        assertError(StandardError.SESSION_EXPIRED, first::ping);

        first.close();
        user.client().close();
        assertTrue(this.track(SocialboxClient.restore(user.client().exportSession(true), null)).ping());
    }

    /**
     * The new session was made, but its client never learned its identifier.
     */
    @Test
    public void testLostAnswerOfARenewal() throws ReflectiveOperationException
    {
        TestUser user = this.register("lost", this.home);
        SessionFile file = user.client().exportSession(true);
        Method handshake = SocialboxClient.class.getDeclaredMethod("handshake", UUID.class);
        handshake.setAccessible(true);
        handshake.invoke(user.client(), file.sessionUuid());
        UUID unused = user.client().getSessionUuid();
        assertNotEquals(file.sessionUuid(), unused);

        SocialboxClient restored = this.track(SocialboxClient.restore(file, null));
        assertTrue(restored.ping());
        assertNotEquals(unused, restored.getSessionUuid());
        assertError(StandardError.SESSION_EXPIRED, user.client()::ping);
    }

    @Test
    public void testRenewalAfterTheKeysExpired() throws InterruptedException
    {
        TestUser user = this.register("expired", this.home);
        SocialboxClient client = this.malicious(user.identity(), "keys-expire");
        UUID before = client.getSessionUuid();
        assertTrue(client.ping());
        Thread.sleep(1_000);

        assertError(StandardError.SESSION_EXPIRED, client::getSessionState);
        assertTrue(client.getSessionState().authenticated());
        assertNotEquals(before, client.getSessionUuid());
    }

    @Test
    public void testRenewalKeepsWhatTheDeviceLeft()
    {
        TestUser user = this.register("kept", this.home);
        SocialboxClient client = this.malicious(user.identity(), "device-forgotten");
        assertFalse(client.ping(), "nothing is stored for the device yet");
        client.updates().setPush("https://" + this.home + "/wake");
        client.sync().put(SyncMethods.SETTINGS, "note", new byte[]{1});
        client.sync().list(client.sync().list(0, null).items().getLast().modseq(), null);
        assertTrue(client.ping());

        assertTrue(this.track(SocialboxClient.restore(client.exportSession(true), null)).ping());
    }
}
