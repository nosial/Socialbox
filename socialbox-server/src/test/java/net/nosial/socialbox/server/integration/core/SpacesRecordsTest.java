package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import org.junit.jupiter.api.io.TempDir;
import java.util.function.Supplier;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.CHATS, privateSpaces = true)
public class SpacesRecordsTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testDeclaredFiles() throws IOException
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient other = this.anonymous(this.home, TransportType.HTTP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        byte[] content = Cryptography.randomBytes(900);
        Path source = this.directory.resolve("sealed.bin");
        Files.write(source, content);
        byte[] container = SpaceCryptography.digestContainer(space.space.container());
        FileReference file = session.files().uploadToContainer(source, "sealed.bin", "application/octet-stream", space.space.container(), () ->
                Codec.encode(Encoding.MSGPACK, space.proof(session, StandardMethod.FILES_CREATE, container, false)));
        Supplier<byte[]> access = () -> Codec.encode(Encoding.MSGPACK, space.proof(other, StandardMethod.FILES_OPEN, container, false));
        assertError(StandardError.NOT_FOUND, () -> other.files().downloadBytesHere(file, access));

        SealedRecord plain = space.record();
        SealedRecord declaring = declaring(plain, RecordClass.CONTENT, List.of(file.fileUuid()));
        // Nobody between the writer and the origin changes what a record declares
        SpaceProof plainProof = space.proof(session, StandardMethod.SPACES_PUT_RECORDS, SpaceCryptography.digestPut(List.of(plain)), false);
        assertError(StandardError.ACCESS_INVALID, () -> space.put(session, List.of(declaring), plainProof));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> space.put(session, List.of(declaring(plain, RecordClass.LOG, List.of(file.fileUuid())))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> space.put(session, List.of(declaring(plain, RecordClass.CONTENT, List.of(UUID.randomUUID())))));
        assertTrue(space.get(session, 0, 0).items().isEmpty());

        space.put(session, List.of(declaring));
        assertTrue(space.get(session, 0, 0).items().getFirst().files().isEmpty());
        assertArrayEquals(content, other.files().downloadBytesHere(file, access));

        assertEquals(1, space.purge(session, List.of(declaring.recordUuid()), true));
        eventually(() ->
        {
            try
            {
                other.files().downloadBytesHere(file, access);
                return false;
            }
            catch(SocialboxException e)
            {
                return e.is(StandardError.NOT_FOUND);
            }
        }, gone -> gone);
    }

    private static SealedRecord declaring(SealedRecord record, RecordClass recordClass, List<UUID> files)
    {
        return new SealedRecord(record.recordUuid(), record.epoch(), recordClass, record.sealed(), 0, 0, files);
    }

    @Test
    public void testCreateOnce()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        assertTrue(space.create(session));
        assertError(StandardError.CONFLICT, () -> space.create(this.anonymous(this.home, TransportType.HTTP)));

        SpaceFixture elsewhere = SpaceFixture.of(this.remote);
        assertError(StandardError.NOT_FOUND, () -> elsewhere.create(session));
        SpaceFixture renamed = SpaceFixture.of(this.home);
        renamed.nonce[0] ^= 1;
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> renamed.create(session));
    }

    @Test
    public void testRecordsRoundTrip()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        List<SealedRecord> written = IntStream.range(0, 5).mapToObj(i -> space.record()).toList();
        List<SealedRecord> stored = space.put(session, written);
        assertEquals(written.stream().map(SealedRecord::recordUuid).toList(), stored.stream().map(SealedRecord::recordUuid).toList());

        List<UUID> read = new ArrayList<>();
        long after = 0;
        for(int round = 0; round < 10; round++)
        {
            var page = space.get(session, after, 2);
            page.items().forEach(record -> read.add(record.recordUuid()));
            assertTrue(page.items().size() <= 2);
            after = page.cursor();
            if(!page.more())
            {
                break;
            }
        }

        assertEquals(written.stream().map(SealedRecord::recordUuid).toList(), read);
        assertEquals(1, space.purge(session, List.of(written.getFirst().recordUuid()), true));
        assertEquals(0, space.purge(session, List.of(written.getFirst().recordUuid()), true));
        assertError(StandardError.ACCESS_INVALID, () -> space.purge(session, List.of(written.get(1).recordUuid()), false));
        assertEquals(4, space.get(session, 0, 0).items().size());
    }

    @Test
    public void testMalformedRecords()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.HTTP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        SealedRecord good = space.record();
        SealedRecord twice = space.record();
        List<List<SealedRecord>> bad = List.of(
                List.of(good, new SealedRecord(UUID.randomUUID(), 2, good.recordClass(), good.sealed(), 0, 0)),
                List.of(good, new SealedRecord(UUID.randomUUID(), 1, good.recordClass(), Cryptography.randomBytes(300), 0, 0)),
                List.of(good, twice, twice),
                IntStream.range(0, 33).mapToObj(i -> space.record()).toList());
        for(List<SealedRecord> batch : bad)
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> space.put(session, batch));
        }

        assertTrue(space.get(session, 0, 0).items().isEmpty());
    }

    @Test
    public void testProofsAreBound()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient other = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        List<SealedRecord> records = List.of(space.record());
        byte[] digest = SpaceCryptography.digestPut(records);

        SpaceProof mine = space.proof(session, StandardMethod.SPACES_PUT_RECORDS, digest, false);
        assertError(StandardError.ACCESS_INVALID, () -> space.put(other, records, mine));
        assertError(StandardError.ACCESS_INVALID, () -> space.put(session, records, space.proof(session, StandardMethod.SPACES_GET_RECORDS, digest,
                false)));
        assertError(StandardError.ACCESS_INVALID, () -> space.put(session, List.of(space.record()), mine));
        assertError(StandardError.ACCESS_INVALID, () -> space.put(session, records, space.proofAt(session, StandardMethod.SPACES_PUT_RECORDS, digest,
                System.currentTimeMillis() - 3_600_000L)));
        assertTrue(space.get(session, 0, 0).items().isEmpty());

        SpaceFixture unknown = SpaceFixture.of(this.home);
        assertError(StandardError.NOT_FOUND, () -> unknown.put(session, List.of(unknown.record())));
        assertEquals(1, space.put(session, records, mine).size());
    }

    @Test
    public void testUsageAndDelete()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.HTTP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        space.put(session, List.of(space.record(), space.record()));
        byte[] container = SpaceCryptography.digestContainer(space.space.toString());
        assertError(StandardError.ACCESS_INVALID, () -> usage(session, space, space.proof(session, StandardMethod.SPACES_GET_USAGE, container, false)));
        UsageEntry usage = usage(session, space, space.proof(session, StandardMethod.SPACES_GET_USAGE, container, true));
        assertTrue(usage.bytes() > 0, "the records count for nothing");

        byte[] delete = SpaceCryptography.digestDelete(space.space.toString());
        assertError(StandardError.ACCESS_INVALID, () -> space.delete(session, space.proof(session, StandardMethod.SPACES_DELETE, delete, true)));
        assertTrue(space.delete(session, space.ownerProof(session, StandardMethod.SPACES_DELETE, delete)));
        assertFalse(space.delete(session, space.ownerProof(session, StandardMethod.SPACES_DELETE, delete)));
        assertError(StandardError.FORBIDDEN, () -> space.put(session, List.of(space.record())));
    }

    private static UsageEntry usage(SocialboxClient session, SpaceFixture space, SpaceProof proof)
    {
        return session.call(StandardMethod.SPACES_GET_USAGE, AbstractMethods.parameters("space", space.space.toString(), "proof", proof),
                UsageEntry.class);
    }
}
