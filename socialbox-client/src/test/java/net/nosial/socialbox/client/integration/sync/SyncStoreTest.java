package net.nosial.socialbox.client.integration.sync;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.objects.sync.SyncRecord;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SyncStoreTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testSyncAcrossSessions()
    {
        TestUser user = this.register("sync", TestServers.COFFEE);
        byte[] secret = "my private notes".getBytes(StandardCharsets.UTF_8);
        user.client().sync().put(NOTES, "notes", secret);
        assertEquals(List.of("notes"), user.client().sync().list(NOTES));

        List<SyncRecord> stored = user.client().sync().list(0, null).items();
        assertEquals(2, stored.size(), "The record and its collection head");
        for(SyncRecord record : stored)
        {
            assertEquals(SyncCryptography.RECORD_ID_LENGTH, record.recordId().length);
            assertTrue(SyncCryptography.isWellFormedSealedValue(record.value().length, Integer.MAX_VALUE));
            String raw = new String(record.value(), StandardCharsets.ISO_8859_1);
            assertFalse(raw.contains("private") || raw.contains("notes") || raw.contains("test"));
        }

        SocialboxClient otherSession = this.signIn(user.identity());
        assertEquals("my private notes", new String(otherSession.sync().get(NOTES, "notes"), StandardCharsets.UTF_8));

        assertTrue(otherSession.sync().delete(NOTES, "notes"));
        assertFalse(otherSession.sync().delete(NOTES, "notes"));
        assertNull(user.client().sync().get(NOTES, "notes"));
        assertTrue(user.client().sync().list(NOTES).isEmpty());
    }

    @Test
    public void testSessionWithoutRootSecrets()
    {
        TestUser user = this.register("nosecrets", TestServers.COFFEE);
        user.client().sync().put(NOTES, "key", "value".getBytes(StandardCharsets.UTF_8));
        SessionFile session = user.client().exportSession(false);
        assertNull(session.rootSecrets());
        user.client().close();

        SocialboxClient restored = this.track(SocialboxClient.restore(session, null));
        assertEquals("value", new String(restored.sync().get(NOTES, "key"), StandardCharsets.UTF_8));
    }
}
