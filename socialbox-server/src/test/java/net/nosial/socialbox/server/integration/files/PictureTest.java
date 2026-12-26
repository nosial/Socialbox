package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.classes.Pictures;
import java.util.Arrays;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.BOTS}, privateSpaces = true)
public class PictureTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testAccountPicture() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.remote);
        byte[] image = fixture("valid-64.jxl");

        Picture picture = alice.client().pictures().set(this.write("valid-64.jxl"));
        assertEquals(picture, alice.client().getSelf().picture());
        Peer seen = john.client().resolvePeer(alice.address());
        assertEquals(picture, seen.picture());
        assertArrayEquals(image, john.client().pictures().of(seen));

        carol.client().setProxyRemote(true);
        assertArrayEquals(image, carol.client().pictures().download(picture, this.home));
        assertTrue(alice.client().files().list(1, null).items().isEmpty());

        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        assertArrayEquals(image, get(anonymous, picture));
        assertError(StandardError.NOT_FOUND, () -> get(this.anonymous(this.remote, TransportType.HTTP), picture));

        Picture replaced = alice.client().pictures().set(this.write("valid-alpha-128.jxl"));
        assertArrayEquals(fixture("valid-alpha-128.jxl"), get(anonymous, replaced));
        assertError(StandardError.NOT_FOUND, () -> get(anonymous, picture));

        assertTrue(alice.client().pictures().delete());
        assertFalse(alice.client().pictures().delete());
        assertNull(alice.client().getSelf().picture());
        assertError(StandardError.NOT_FOUND, () -> get(anonymous, replaced));
    }

    @Test
    public void testWrongImageIsRefused() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        Picture picture = alice.client().pictures().set(this.write("valid-64.jxl"));
        Picture forged = new Picture(picture.pictureUuid(), Pictures.describe(fixture("valid-1024.jxl"), null).hash(), picture.size(), null);
        assertProblem(PictureProblem.HASH, () -> john.client().pictures().download(forged, this.home));
    }

    @Test
    public void testRefusedPictures() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);

        assertProblem(PictureProblem.UNDECODABLE, () -> alice.client().settings().setPicture(fixture("truncated.jxl")));
        assertProblem(PictureProblem.UNDECODABLE, () -> alice.client().settings().setPicture(fixture("garbled.jxl")));
        assertProblem(PictureProblem.INCORRECT_SIZE, () -> alice.client().settings().setPicture(fixture("not-square.jxl")));
        assertProblem(PictureProblem.DIMENSIONS, () -> alice.client().settings().setPicture(fixture("too-small.jxl")));
        assertProblem(PictureProblem.FORMAT, () -> alice.client().settings().setPicture(fixture("container.jxl")));
        long largest = ProtocolConstant.MAX_PICTURE_SIZE.getValue();
        assertProblem(PictureProblem.SIZE, () -> alice.client().settings().setPicture(new byte[(int) largest + 1]));
        assertProblem(PictureProblem.SIZE, () -> alice.client().settings().setPicture(new byte[2]));

        assertProblem(PictureProblem.FRAMES, () -> bob.client().settings().setPicture(fixture("animated-too-many-frames.jxl")));
        assertProblem(PictureProblem.DURATION, () -> bob.client().settings().setPicture(fixture("animated-too-long.jxl")));
        assertProblem(PictureProblem.PIXELS, () -> bob.client().settings().setPicture(fixture("animated-too-many-pixels.jxl")));

        assertNull(alice.client().getSelf().picture());
        assertProblem(PictureProblem.INCORRECT_SIZE, () -> alice.client().pictures().set(this.write("not-square.jxl")));
        assertNoAccountRefusal(() -> this.anonymous(this.home, TransportType.TCP).settings().setPicture(fixture("valid-64.jxl")));
    }

    @Test
    public void testAnimatedPicture() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        byte[] image = fixture("animated.jxl");
        alice.client().pictures().set(this.write("animated.jxl"));
        assertArrayEquals(image, john.client().pictures().of(john.client().resolvePeer(alice.address())));

        ChatAddress chat = alice.client().chats().create(uniqueName("anim"), ChatSettings.group("Animated", null)).chat();
        alice.client().chats().setPicture(chat, this.write("animated.jxl"));
        assertArrayEquals(image, john.client().chats().downloadPicture(chat, john.client().chats().resolve(chat).settings().picture()));
    }

    @Test
    public void testBotPicture() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BotCreated created = alice.client().bots().create(uniqueName("pic") + "bot", "Pictured");
        BotKey key = BotsMethods.load(BotsMethods.export(created.key(), "secret"), "secret");
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(key).connect());

        Picture picture = bot.pictures().set(this.write("valid-64.jxl"));
        Peer seen = john.client().resolvePeer(created.bot().address());
        assertEquals(picture, seen.picture());
        assertArrayEquals(fixture("valid-64.jxl"), john.client().pictures().of(seen));
    }

    @Test
    public void testPublicSpacePictures() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);

        BoardAddress board = alice.client().boards().create(uniqueName("pics"), BoardSettings.community("Pictures", null)).board();
        Picture boardPicture = alice.client().boards().setPicture(board, this.write("valid-64.jxl"));
        Picture named = john.client().boards().resolve(board).settings().picture();
        assertEquals(boardPicture, named);
        assertArrayEquals(fixture("valid-64.jxl"), john.client().boards().downloadPicture(board, named));
        // It is no file of the board
        assertTrue(alice.client().files().list(board.container(), 1, null).items().isEmpty());

        ChatAddress chat = alice.client().chats().create(uniqueName("pics"), ChatSettings.group("Pictures", null)).chat();
        Picture chatPicture = alice.client().chats().setPicture(chat, this.write("valid-alpha-128.jxl"));
        assertArrayEquals(fixture("valid-alpha-128.jxl"), john.client().chats().downloadPicture(chat, john.client().chats().resolve(chat).settings().picture()));
        alice.client().chats().setPicture(chat, this.write("valid-1024.jxl"));
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        assertError(StandardError.NOT_FOUND, () -> get(anonymous, chatPicture));

        alice.client().boards().deletePicture(board);
        assertNull(john.client().boards().resolve(board).settings().picture());
        assertError(StandardError.NOT_FOUND, () -> get(anonymous, boardPicture));
    }

    @Test
    public void testPublicSpacePicturePermissions() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        Path image = this.write("valid-64.jxl");
        BoardAddress board = alice.client().boards().create(uniqueName("perm"), BoardSettings.community("Permissions", null)).board();
        Picture picture = alice.client().boards().setPicture(board, image);
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().setPicture(board, image));
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().setPicture(board, this.write("garbled.jxl")));

        BoardSettings current = alice.client().boards().getState(board).getSettings();
        alice.client().boards().setSettings(board, current);
        assertArrayEquals(fixture("valid-64.jxl"), john.client().boards().downloadPicture(board, picture));

        assertProblem(PictureProblem.HASH, () -> alice.client().boards().setSettings(board, current.withPicture(Pictures.describe(fixture("valid-1024.jxl"), null))));
        Picture reused = new Picture(picture.pictureUuid(), Pictures.describe(fixture("valid-1024.jxl"), null).hash(), picture.size(), null);
        assertProblem(PictureProblem.HASH, () -> alice.client().boards().setSettings(board, current.withPicture(reused)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().boards().create(uniqueName("perm"), current));
        assertEquals(picture, john.client().boards().resolve(board).settings().picture());
    }

    @Test
    public void testPrivateSpacePicture() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Hidden", null));
        Picture picture = alice.client().boards().setPicture(board, this.write("valid-64.jxl"));
        assertEquals(picture, alice.client().boards().readPrivate(board).state().getSettings().picture());

        SocialboxClient laptop = this.signIn(alice.identity());
        assertArrayEquals(fixture("valid-64.jxl"), laptop.boards().downloadPicture(board, laptop.boards().readPrivate(board).state().getSettings().picture()));
        // The origin holds it sealed
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        byte[] held = anonymous.call(StandardMethod.PICTURES_GET, AbstractMethods.parameters("picture_uuid", picture.pictureUuid()), byte[].class);
        assertFalse(Arrays.equals(fixture("valid-64.jxl"), held));

        alice.client().boards().deletePicture(board);
        assertNull(alice.client().boards().readPrivate(board).state().getSettings().picture());
        assertError(StandardError.NOT_FOUND, () -> get(anonymous, picture));
    }

    // Pinned, only teapot.com has a host picture in docker/test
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


    private static byte[] get(SocialboxClient client, Picture picture)
    {
        return client.call(StandardMethod.PICTURES_GET, AbstractMethods.parameters("picture_uuid", picture.pictureUuid()), byte[].class);
    }

    @Test
    public void testAliasPictures() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BotCreated created = alice.client().bots().create(uniqueName("mask") + "bot", null);
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        byte[] image = fixture("valid-64.jxl");

        Picture picture = bot.bots().putPicture(image);
        assertEquals(picture, bot.bots().putPicture(image), "The same image is kept once");
        assertNotEquals(picture, bot.bots().putPicture(fixture("valid-alpha-128.jxl")));
        assertNull(bot.getSelf().picture(), "An alias picture is not the bot's own");
        UsageEntry usage = bot.getUsage().stream().filter(entry -> entry.scope().equals("pictures")).findFirst().orElseThrow();
        assertEquals(2, usage.items());
        assertEquals(image.length + fixture("valid-alpha-128.jxl").length, usage.bytes());
        assertTrue(usage.bytesLimit() > 0);
        assertTrue(alice.client().getUsage().stream().noneMatch(entry -> entry.scope().equals("pictures")));
        Alias alias = new Alias("john", "John", "telegram").withPicture(picture);
        assertArrayEquals(image, john.client().pictures().of(alias, address));
        assertNull(john.client().pictures().of(alias, john.address()), "Only bots speak for aliases");

        assertProblem(PictureProblem.FRAMES, () -> bot.bots().putPicture(fixture("animated-too-long.jxl")));
        assertProblem(PictureProblem.SIZE, () -> bot.bots().putPicture(new byte[(int) ProtocolConstant.MAX_ALIAS_PICTURE_SIZE.getValue() + 1]));
        assertError(StandardError.FORBIDDEN, () -> alice.client().bots().putPicture(image));

        assertTrue(alice.client().bots().delete(address));
        assertError(StandardError.NOT_FOUND, () -> get(this.anonymous(this.home, TransportType.HTTP), picture));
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

    private static void assertProblem(PictureProblem problem, Executable executable)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, executable);
        assertEquals(StandardError.PICTURE_INVALID, exception.getError(), exception.getMessage());
        assertEquals(problem.getName(), exception.getData("reason"), exception.getMessage());
    }
}
