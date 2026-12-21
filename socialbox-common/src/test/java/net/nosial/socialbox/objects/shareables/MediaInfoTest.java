package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.objects.files.FileReference;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MediaInfoTest
{
    private static final FileReference FILE = new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[32], "note.ogg", "audio/ogg", 1000,
            256 * 1024, new byte[32]);

    @Test
    public void testWellFormed()
    {
        assertTrue(new MediaInfo(MediaType.VOICE, null, null, 4_000L, null, null).isWellFormed());
        assertTrue(new MediaInfo(MediaType.AUDIO, null, null, 4_000L, null, null).isWellFormed());
        assertTrue(new MediaInfo(MediaType.VIDEO, 1920, 1080, 4_000L, null, new byte[10]).isWellFormed());
        // A newer type may carry dimensions
        assertTrue(new MediaInfo(MediaType.UNKNOWN, 10, 10, null, null, null).isWellFormed());

        assertFalse(new MediaInfo(MediaType.VOICE, 10, null, null, null, null).isWellFormed());
        assertFalse(new MediaInfo(MediaType.AUDIO, null, 10, null, null, null).isWellFormed());
        assertFalse(new MediaInfo(MediaType.IMAGE, 10, 10, null, null, new byte[MediaInfo.MAX_PLACEHOLDER + 1]).isWellFormed());
    }

    @Test
    public void testMediaType()
    {
        assertEquals(MediaType.VOICE, Shareable.media(FILE, new MediaInfo(MediaType.VOICE, null, null, 4_000L, null, null)).mediaType());
        assertNull(Shareable.file(FILE).mediaType());
    }
}
