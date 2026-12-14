package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PictureTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testAccountPicture() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.TEAPOT);
        byte[] image = fixture("valid-64.jxl");

        FileReference picture = alice.client().pictures().set(this.write("valid-64.jxl"));
        assertEquals(picture.fileUuid(), alice.client().getSelf().picture().fileUuid());

        Peer seen = john.client().resolvePeer(alice.address());
        assertNotNull(seen.picture());
        assertEquals(picture.fileUuid(), seen.picture().fileUuid());
        assertArrayEquals(image, john.client().pictures().of(seen));

        carol.client().setProxyRemote(true);
        assertArrayEquals(image, carol.client().pictures().download(picture, TestServers.COFFEE));

        SocialboxClient anonymous = this.anonymous(TestServers.COFFEE, TransportType.HTTP);
        assertArrayEquals(image, anonymous.files().downloadBytes(picture));

        assertError(StandardError.PICTURE_INVALID, () -> john.client().pictures().download(picture, TestServers.TEAPOT));

        FileReference replaced = alice.client().pictures().set(this.write("valid-alpha-128.jxl"));
        assertArrayEquals(fixture("valid-alpha-128.jxl"), anonymous.files().downloadBytes(replaced));
        assertError(StandardError.NOT_FOUND, () -> anonymous.files().downloadBytes(picture));

        assertTrue(alice.client().settings().deletePicture());
        assertNull(alice.client().getSelf().picture());
        assertError(StandardError.NOT_FOUND, () -> anonymous.files().downloadBytes(replaced));
        assertArrayEquals(fixture("valid-alpha-128.jxl"), alice.client().files().downloadBytes(replaced));

        FileReference third = alice.client().pictures().set(this.write("valid-1024.jxl"));
        alice.client().files().delete(List.of(third.fileUuid()));
        assertNull(alice.client().getSelf().picture());
    }

    @Test
    public void testRefusedPictures() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        TestUser dave = this.register("dave", TestServers.COFFEE);

        assertProblem(PictureProblem.UNDECODABLE, () -> alice.client().settings().setPicture(this.upload(alice, "truncated.jxl")));
        assertProblem(PictureProblem.UNDECODABLE, () -> alice.client().settings().setPicture(this.upload(alice, "garbled.jxl")));
        assertProblem(PictureProblem.INCORRECT_SIZE, () -> alice.client().settings().setPicture(this.upload(alice, "not-square.jxl")));
        assertProblem(PictureProblem.DIMENSIONS, () -> alice.client().settings().setPicture(this.upload(alice, "too-small.jxl")));
        assertProblem(PictureProblem.FORMAT, () -> dave.client().settings().setPicture(this.upload(dave, "container.jxl")));

        FileReference good = this.upload(alice, "valid-64.jxl");
        assertProblem(PictureProblem.KEY, () -> alice.client().settings().setPicture(withKey(good, FileCryptography.generateKey())));
        assertProblem(PictureProblem.CONTENT_TYPE, () -> alice.client().settings().setPicture(new FileReference(good.location(), good.fileUuid(), good.key(),
                good.name(), "image/png", good.size(), good.chunkSize())));
        assertProblem(PictureProblem.HOST, () -> alice.client().settings().setPicture(new FileReference("alice@" + TestServers.TEAPOT, good.fileUuid(), good.key(),
                good.name(), good.contentType(), good.size(), good.chunkSize())));
        assertProblem(PictureProblem.FILE, () -> alice.client().settings().setPicture(new FileReference(good.location(), good.fileUuid(), good.key(),
                good.name(), good.contentType(), good.size() + 1, good.chunkSize())));

        assertProblem(PictureProblem.FRAMES, () -> bob.client().settings().setPicture(this.upload(bob, "animated-too-many-frames.jxl")));
        assertProblem(PictureProblem.DURATION, () -> bob.client().settings().setPicture(this.upload(bob, "animated-too-long.jxl")));
        assertProblem(PictureProblem.PIXELS, () -> bob.client().settings().setPicture(this.upload(bob, "animated-too-many-pixels.jxl")));

        assertProblem(PictureProblem.FILE, () -> bob.client().settings().setPicture(good));
        int chunkSize = ProtocolConstant.FILES_CHUNK_SIZE.getInt();
        UUID unfinished = dave.client().files().create(chunkSize, 1, FileCryptography.finalChunkSealedSize(1485, chunkSize), null).file().fileUuid();
        assertProblem(PictureProblem.FILE, () -> dave.client().settings().setPicture(new FileReference(dave.address().toString(), unfinished,
                FileCryptography.generateKey(), "p.jxl", Protocol.PICTURE_CONTENT_TYPE, 1485, chunkSize)));

        assertNull(alice.client().getSelf().picture());
        assertProblem(PictureProblem.INCORRECT_SIZE, () -> alice.client().pictures().set(this.write("not-square.jxl")));
        assertTrue(alice.client().settings().setPicture(good));
    }

    @Test
    public void testAnimatedPicture() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        byte[] image = fixture("animated.jxl");

        FileReference picture = alice.client().pictures().set(this.write("animated.jxl"));
        Peer seen = john.client().resolvePeer(alice.address());
        assertEquals(picture.fileUuid(), seen.picture().fileUuid());
        assertArrayEquals(image, john.client().pictures().of(seen));
        assertArrayEquals(image, this.anonymous(TestServers.COFFEE, TransportType.HTTP).files().downloadBytes(picture));

        ChatAddress chat = alice.client().chats().create(uniqueName("anim"), ChatSettings.group("Animated", null)).chat();
        FileReference chatPicture = alice.client().chats().setPicture(chat, this.write("animated.jxl"));
        FileReference named = john.client().chats().resolve(chat).settings().picture();
        assertEquals(chatPicture.fileUuid(), named.fileUuid());
        assertArrayEquals(image, john.client().pictures().download(named, chat.domain()));
    }

    @Test
    public void testBotPicture() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        BotCreated created = alice.client().bots().create(uniqueName("pic") + "bot", "Pictured");
        BotKey key = BotsMethods.load(BotsMethods.export(created.key(), "secret"), "secret");
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(key).connect());

        FileReference picture = bot.pictures().set(this.write("valid-64.jxl"));
        Peer seen = john.client().resolvePeer(created.bot().address());
        assertEquals(picture.fileUuid(), seen.picture().fileUuid());
        assertArrayEquals(fixture("valid-64.jxl"), john.client().pictures().of(seen));
    }

    @Test
    public void testPublicSpacePictures() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);

        BoardAddress board = alice.client().boards().create(uniqueName("pics"), BoardSettings.community("Pictures", null)).board();
        FileReference boardPicture = alice.client().boards().setPicture(board, this.write("valid-64.jxl"));
        FileReference named = john.client().boards().resolve(board).settings().picture();
        assertEquals(boardPicture.fileUuid(), named.fileUuid());
        assertArrayEquals(fixture("valid-64.jxl"), john.client().pictures().download(named, board.domain()));

        ChatAddress chat = alice.client().chats().create(uniqueName("pics"), ChatSettings.group("Pictures", null)).chat();
        FileReference chatPicture = alice.client().chats().setPicture(chat, this.write("valid-alpha-128.jxl"));
        named = john.client().chats().resolve(chat).settings().picture();
        assertEquals(chatPicture.fileUuid(), named.fileUuid());
        assertArrayEquals(fixture("valid-alpha-128.jxl"), john.client().pictures().download(named, chat.domain()));

        FileReference replacement = alice.client().chats().setPicture(chat, this.write("valid-1024.jxl"));
        assertArrayEquals(fixture("valid-1024.jxl"), john.client().pictures().download(replacement, chat.domain()));
        eventually(() ->
        {
            try
            {
                alice.client().files().downloadBytes(chatPicture);
                return false;
            }
            catch(SocialboxException e)
            {
                return e.is(StandardError.NOT_FOUND);
            }
        }, done -> done);

        FileReference invalid = alice.client().files().uploadToContainer(this.write("not-square.jxl"), "p.jxl", Protocol.PICTURE_CONTENT_TYPE,
                board.container(), null);
        BoardSettings current = alice.client().boards().getState(board).getSettings();
        assertProblem(PictureProblem.INCORRECT_SIZE, () -> alice.client().boards().setSettings(board, current.withPicture(invalid)));

        FileReference own = this.upload(alice, "valid-64.jxl");
        assertProblem(PictureProblem.FILE, () -> alice.client().boards().setSettings(board, current.withPicture(own)));

        alice.client().boards().deletePicture(board);
        assertNull(john.client().boards().resolve(board).settings().picture());
        assertError(StandardError.NOT_FOUND, () -> john.client().files().downloadBytes(boardPicture));
    }

    @Test
    public void testPrivateSpacePicture() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().createPrivate(TestServers.COFFEE, BoardSettings.community("Hidden", null));
        FileReference picture = alice.client().boards().setPicture(board, this.write("valid-64.jxl"));
        assertEquals(picture.fileUuid(), alice.client().boards().readPrivate(board).state().getSettings().picture().fileUuid());
        alice.client().boards().deletePicture(board);
        assertNull(alice.client().boards().readPrivate(board).state().getSettings().picture());
    }

    @Test
    public void testHostPicture() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        ServerInfo teapot = alice.client().forDomain(TestServers.TEAPOT).getServer().information();
        assertNotNull(teapot.picture());
        assertTrue(teapot.verifySignature());
        byte[] image = alice.client().pictures().of(teapot);
        assertArrayEquals(fixture("valid-1024.jxl"), image);
        assertNull(alice.client().getServer().information().picture());
    }


    private FileReference upload(TestUser user, String fixture) throws IOException
    {
        FileEntry entry = user.client().files().upload(this.write(fixture), fixture, Protocol.PICTURE_CONTENT_TYPE, null);
        return entry.reference();
    }

    private Path write(String fixture) throws IOException
    {
        Path path = this.directory.resolve(UUID.randomUUID() + "-" + fixture);
        Files.write(path, fixture(fixture));
        return path;
    }

    private static byte[] fixture(String name) throws IOException
    {
        try(InputStream stream = PictureTest.class.getResourceAsStream("/pictures/" + name))
        {
            return stream.readAllBytes();
        }
    }

    private static FileReference withKey(FileReference reference, byte[] key)
    {
        return new FileReference(reference.location(), reference.fileUuid(), key, reference.name(), reference.contentType(), reference.size(),
                reference.chunkSize());
    }

    private static void assertProblem(PictureProblem problem, Executable executable)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, executable);
        assertEquals(StandardError.PICTURE_INVALID, exception.getError(), exception.getMessage());
        assertEquals(problem.getName(), exception.getData("reason"), exception.getMessage());
    }
}
