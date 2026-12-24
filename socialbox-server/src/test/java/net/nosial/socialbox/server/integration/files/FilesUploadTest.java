package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.HttpHeader;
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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
    public void testOnlyTheProvenRequestCounts() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        FileUpload upload = alice.client().files().create(chunk(), 1, FINAL, null);
        byte[] ticket = upload.transfer().ticket();
        String endpoint = alice.client().getServer().record().getEndpoint(TransportType.HTTP);
        byte[] body = new byte[FINAL];
        byte[] other = new byte[FINAL];
        other[0] = 1;

        assertEquals(400, put(endpoint, ticket, ticket, 1, body, body));
        assertEquals(404, put(endpoint, TicketProof.id(ticket), Cryptography.randomBytes(32), 1, body, body));
        assertEquals(400, put(endpoint, TicketProof.id(ticket), ticket, 1, body, other));
        assertEquals(List.of(0L), alice.client().files().getUpload(upload.file().fileUuid()).missing());

        assertEquals(404, put(endpoint, TicketProof.id(ticket), ticket, 1, body, body), "a number counted twice");
        assertEquals(201, put(endpoint, TicketProof.id(ticket), ticket, 2, body, body));
        assertEquals(404, put(endpoint, TicketProof.id(ticket), ticket, 2, body, body), "a request was repeated");
        assertEquals(FileStatus.COMPLETE, alice.client().files().complete(upload.file().fileUuid()).status());
    }

    private static int put(String endpoint, byte[] id, byte[] key, long number, byte[] proven, byte[] sent) throws Exception
    {
        byte[] hash = Cryptography.hash(proven);
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + (endpoint.endsWith("/") ? "" : "/"))).header(HttpHeader.MODE.getName(), "data")
                .header(HttpHeader.TICKET.getName(), Base64Url.encode(id)).header(HttpHeader.CHUNK.getName(), "0")
                .header(HttpHeader.REQUEST.getName(), Long.toString(number)).header(HttpHeader.BODY_HASH.getName(), Base64Url.encode(hash))
                .header(HttpHeader.PROOF.getName(), Base64Url.encode(TicketProof.compute(key, "PUT", "data", "/", number, 0, null, proven.length, hash)))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(sent)).build();
        try(HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build())
        {
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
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
