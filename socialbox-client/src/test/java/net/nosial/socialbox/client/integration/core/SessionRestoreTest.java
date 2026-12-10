package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.Session;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.ProtocolConstant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRestoreTest extends SocialboxTestCase
{
    private static final long WINDOW = ProtocolConstant.REPLAY_WINDOW.getValue();

    @Test
    public void testRestoreSession()
    {
        TestUser user = this.register("export", TestServers.COFFEE);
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
        TestUser user = this.register("protected", TestServers.TEAPOT);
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

    @Test
    public void testRestoreFromOldSessionFile() throws ReflectiveOperationException
    {
        TestUser user = this.register("old", TestServers.COFFEE);
        // A long-lived session's counter is well past two replay windows
        Field field = SocialboxClient.class.getDeclaredField("session");
        field.setAccessible(true);
        Field counter = Session.class.getDeclaredField("seq");
        counter.setAccessible(true);
        ((AtomicLong) counter.get(field.get(user.client()))).addAndGet(4L * WINDOW);
        for(int i = 0; i < 300; i++)
        {
            assertTrue(user.client().ping());
        }

        // Saved 150 requests before the two windows a restore skips
        SessionFile now = user.client().exportSession(true);
        SessionFile old = new SessionFile(now.address(), now.domain(), now.transport(), now.sessionUuid(), now.clientToServerKey(),
                now.serverToClientKey(), now.seq() - 2L * WINDOW - 150, now.identityKey(), now.encryptionKey(), now.rootSecrets(), now.syncHeads(),
                now.logHead(), now.clientName(), now.clientVersion(), now.archiveKeys());
        user.client().close();

        SocialboxClient restored = this.track(SocialboxClient.restore(old, null));
        for(int i = 0; i < 200; i++)
        {
            assertTrue(restored.ping());
        }

        assertTrue(restored.exportSession(false).seq() > now.seq());
    }
}
