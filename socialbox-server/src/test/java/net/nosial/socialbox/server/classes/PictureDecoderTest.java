package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PictureDecoderTest
{
    private static final Path NO_FILE = Path.of("/nonexistent/socialbox.yml");

    @TempDir
    private Path directory;

    @AfterEach
    public void reset()
    {
        configure("/bin/true", "/bin/true");
        PictureDecoder.checkAvailable();
        Configuration.initialize(NO_FILE);
    }

    @Test
    public void testMissingToolsTurnPicturesOff()
    {
        configure("/nonexistent/djxl", "/bin/true");
        PictureDecoder.checkAvailable();
        assertFalse(PictureDecoder.isEnabled());

        configure("/bin/true", "/nonexistent/prlimit");
        PictureDecoder.checkAvailable();
        assertFalse(PictureDecoder.isEnabled());

        configure("/bin/true", "/bin/true");
        PictureDecoder.checkAvailable();
        assertTrue(PictureDecoder.isEnabled());
    }

    @Test
    public void testBrokenToolStopsTheServer()
    {
        configure("/bin/false", "/bin/true");
        assertThrows(IllegalStateException.class, PictureDecoder::checkAvailable);
    }

    private void configure(String djxl, String prlimit)
    {
        Configuration.initialize(NO_FILE, Map.of("SB_PICTURES_DJXL_PATH", djxl, "SB_PICTURES_PRLIMIT_PATH", prlimit,
                "SB_PICTURES_WORK_PATH", this.directory.toString()));
    }
}
