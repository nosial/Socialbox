package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FilesUploadTest extends SocialboxTestCase
{
    private static final int FINAL = 256 + 28;

    @Test
    public void testUploadsAreTheOwnersOwn()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        FileUpload upload = alice.client().files().create(chunk(), 1, FINAL, null);
        UUID file = upload.file().fileUuid();
        UUID unknown = Uuids.generate();

        assertSameRefusal(() -> bob.client().files().getUpload(file), () -> bob.client().files().getUpload(unknown));
        assertSameRefusal(() -> bob.client().files().complete(file), () -> bob.client().files().complete(unknown));
        assertSameRefusal(() -> bob.client().files().getInfo(file), () -> bob.client().files().getInfo(unknown));
        assertTrue(bob.client().files().delete(List.of(file)).isEmpty());
        assertEquals(FileStatus.UPLOADING, alice.client().files().getUpload(file).file().status());
        assertEquals(List.of(0L), alice.client().files().getUpload(file).missing());
    }

    @Test
    public void testCompleteOnlyWhenWhole()
    {
        TestUser alice = this.register("alice", this.remote);
        FileUpload upload = alice.client().files().create(chunk(), 3, FINAL, null);
        UUID file = upload.file().fileUuid();
        assertError(StandardError.FILE_NOT_COMPLETE, () -> alice.client().files().complete(file));
        alice.client().files().data().put(upload.transfer(), 0, new byte[chunk() + 28], sent -> {});
        alice.client().files().data().put(upload.transfer(), 2, new byte[FINAL], sent -> {});
        assertError(StandardError.FILE_NOT_COMPLETE, () -> alice.client().files().complete(file));
        assertEquals(List.of(1L), alice.client().files().getUpload(file).missing());

        alice.client().files().data().put(upload.transfer(), 1, new byte[chunk() + 28], sent -> {});
        FileInfo first = alice.client().files().complete(file);
        FileInfo again = alice.client().files().complete(file);
        assertEquals(FileStatus.COMPLETE, first.status());
        assertEquals(first.sealedSize(), again.sealedSize());
        assertEquals(first.completed(), again.completed());
        assertError(StandardError.FILE_IMMUTABLE, () -> alice.client().files().getUpload(file));
    }

    @Test
    public void testChunkBoundaries()
    {
        TestUser alice = this.register("alice", this.home);
        FileUpload upload = alice.client().files().create(chunk(), 3, FINAL, null);
        UUID file = upload.file().fileUuid();

        for(long index : new long[]{-1, 3, 4, Integer.MAX_VALUE, 4_294_967_296L, Long.MAX_VALUE})
        {
            assertCleanRefusal(() -> alice.client().files().data().put(upload.transfer(), index, new byte[chunk() + 28], sent -> {}));
        }

        assertCleanRefusal(() -> alice.client().files().data().put(upload.transfer(), 0, new byte[FINAL], sent -> {}));
        assertCleanRefusal(() -> alice.client().files().data().put(upload.transfer(), 2, new byte[chunk() + 28], sent -> {}));
        assertEquals(List.of(0L, 1L, 2L), alice.client().files().getUpload(file).missing());

        assertTrue(alice.client().files().data().put(upload.transfer(), 2, new byte[FINAL], sent -> {}));
        byte[] other = new byte[FINAL];
        other[0] = 1;
        assertFalse(alice.client().files().data().put(upload.transfer(), 2, other, sent -> {}));
        assertTrue(alice.client().files().data().put(upload.transfer(), 0, new byte[chunk() + 28], sent -> {}));
        assertEquals(List.of(1L), alice.client().files().getUpload(file).missing());
        assertError(StandardError.FILE_NOT_COMPLETE, () -> alice.client().files().complete(file));
    }

    @Test
    public void testShapesAreBounded()
    {
        TestUser alice = this.register("alice", this.third);
        for(long count : new long[]{0, -1, Long.MIN_VALUE})
        {
            assertCleanRefusal(() -> alice.client().files().create(chunk(), count, FINAL, null));
        }

        for(int finalSize : new int[]{0, -1, 27, chunk() + 29, Integer.MAX_VALUE})
        {
            assertCleanRefusal(() -> alice.client().files().create(chunk(), 1, finalSize, null));
        }

        assertCleanRefusal(() -> alice.client().files().create(chunk() - 1, 1, FINAL, null));
        assertCleanRefusal(() -> alice.client().files().create(chunk(), 1, FINAL, "nonsense container"));
        assertTrue(alice.client().files().list(1, null).items().isEmpty());
    }

    @Test
    public void testCallers()
    {
        SocialboxClient anonymous = this.anonymous(this.fourth, TransportType.TCP);
        assertCleanRefusal(() -> anonymous.files().create(chunk(), 1, FINAL, null));
        assertNoAccountRefusal(() -> anonymous.files().list(1, null));
        SocialboxClient visitor = this.register("visitor", this.home).client().forDomain(this.fourth);
        assertNoAccountRefusal(() -> visitor.files().list(1, null));
    }

    private static int chunk()
    {
        return (int) ProtocolConstant.FILES_CHUNK_SIZE.getValue();
    }

    private static void assertCleanRefusal(org.junit.jupiter.api.function.Executable call)
    {
        SocialboxException e = assertThrows(SocialboxException.class, call);
        assertTrue(e.getError() != StandardError.INTERNAL_SERVER_ERROR && e.getError() != StandardError.SERVER_ERROR &&
                e.getError() != StandardError.UNKNOWN, e.getMessage());
    }

    static void assertSameRefusal(org.junit.jupiter.api.function.Executable real, org.junit.jupiter.api.function.Executable unknown)
    {
        SocialboxException first = assertThrows(SocialboxException.class, real);
        SocialboxException second = assertThrows(SocialboxException.class, unknown);
        assertEquals(second.getError(), first.getError());
        assertEquals(second.getMessage(), first.getMessage());
    }
}
