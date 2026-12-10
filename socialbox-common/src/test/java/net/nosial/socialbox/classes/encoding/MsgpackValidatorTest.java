package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.protocol.TransportError;
import org.junit.jupiter.api.Test;
import org.msgpack.core.MessageBufferPacker;
import org.msgpack.core.MessagePack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MsgpackValidatorTest
{
    @Test
    public void testOversizedHeaders() throws IOException
    {
        // str32 claiming 64 MiB, bin32 claiming 64 MiB, array32 and map32 claiming 2^31 - 1 entries
        assertRejected(new byte[]{(byte) 0xdb, 0x04, 0x00, 0x00, 0x00, 'a'});
        assertRejected(new byte[]{(byte) 0xc6, 0x04, 0x00, 0x00, 0x00, 1});
        assertRejected(new byte[]{(byte) 0xdd, 0x7f, (byte) 0xff, (byte) 0xff, (byte) 0xff, 1});
        assertRejected(new byte[]{(byte) 0xdf, 0x7f, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xa1, 'a', 1});
    }

    @Test
    public void testDepth()
    {
        byte[] deep = new byte[MsgpackValidator.MAX_DEPTH + 2];
        Arrays.fill(deep, (byte) 0x91);
        deep[deep.length - 1] = (byte) 0xc0;
        assertRejected(deep);

        String json = "[".repeat(MsgpackValidator.MAX_DEPTH + 1) + "]".repeat(MsgpackValidator.MAX_DEPTH + 1);
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.JSON, json.getBytes(StandardCharsets.UTF_8), Object.class));
    }

    @Test
    public void testElementLimit() throws IOException
    {
        int count = MsgpackValidator.MAX_ELEMENTS + 1;
        try(MessageBufferPacker packer = MessagePack.newDefaultBufferPacker())
        {
            packer.packArrayHeader(count);
            for(int i = 0; i < count; i++)
            {
                packer.packNil();
            }

            assertRejected(packer.toByteArray());
        }

        // JSON counts tokens (a map entry is two), so its bound is twice the number of values
        String json = "[" + "0,".repeat(2 * MsgpackValidator.MAX_ELEMENTS) + "0]";
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.JSON, json.getBytes(StandardCharsets.UTF_8), Object.class));
    }

    @Test
    public void testValueModel() throws IOException
    {
        assertRejected(new byte[]{(byte) 0xd6, (byte) 0xff, 0, 0, 0, 0});
        assertRejected(new byte[]{(byte) 0x81, 0x01, 0x01});
        assertRejected(new byte[]{(byte) 0x82, (byte) 0xa1, 'a', 1, (byte) 0xa1, 'a', 2});
        assertRejected(new byte[]{(byte) 0xa2, (byte) 0xc3, 0x28});
        assertRejected(new byte[]{(byte) 0xcf, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff});
        assertRejected(new byte[]{(byte) 0xc1});
        assertRejected(new byte[]{0x01, 0x02});
        assertRejected(new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.JSON, "{\"a\":1,\"a\":2}".getBytes(StandardCharsets.UTF_8), Object.class));
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.JSON, "{} {}".getBytes(StandardCharsets.UTF_8), Object.class));
    }

    @Test
    public void testBinary() throws IOException
    {
        byte[] data = {1, 2, 3, (byte) 0xff};
        Holder holder = new Holder(data, "text");
        byte[] msgpack = Codec.encode(Encoding.MSGPACK, holder);
        assertTrue(Arrays.toString(msgpack).contains(Arrays.toString(new byte[]{(byte) 0xc4, 4, 1, 2, 3, (byte) 0xff}).replace("[", "").replace("]", "")));
        assertArrayEquals(data, Codec.decode(Encoding.MSGPACK, msgpack, Holder.class).data());
        assertTrue(new String(Codec.encode(Encoding.JSON, holder), StandardCharsets.UTF_8).contains(Base64Url.encode(data)));
        assertArrayEquals(data, Codec.decode(Encoding.JSON, Codec.encode(Encoding.JSON, holder), Holder.class).data());

        // A binary value where text is expected is refused rather than silently re-encoded
        MessageBufferPacker packer = MessagePack.newDefaultBufferPacker();
        packer.packMapHeader(1).packString("text").packBinaryHeader(2).writePayload(new byte[]{1, 2});
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.MSGPACK, packer.toByteArray(), Holder.class));

        // Plain values keep binary values binary, so they encode exactly like the typed value
        Object plain = Codec.toPlain(holder);
        assertTrue(((Map<?, ?>) plain).get("data") instanceof byte[]);
        assertArrayEquals(msgpack, Codec.encode(Encoding.MSGPACK, plain));
        assertArrayEquals(Codec.encode(Encoding.JSON, holder), Codec.encode(Encoding.JSON, plain));
    }

    @Test
    public void testStrictBase64Url()
    {
        assertArrayEquals(new byte[]{(byte) 0xfb, (byte) 0xff}, Base64Url.decode("-_8"));
        assertThrows(IllegalArgumentException.class, () -> Base64Url.decode("-_8="));
        assertThrows(IllegalArgumentException.class, () -> Base64Url.decode("+/8"));
        assertThrows(IllegalArgumentException.class, () -> Base64Url.decode("-_9"));
    }

    @Test
    public void testGarbage()
    {
        byte[] garbage = new byte[256];
        for(int seed = 0; seed < 2000; seed++)
        {
            new Random(seed).nextBytes(garbage);
            try
            {
                Codec.decode(Encoding.MSGPACK, garbage, TransportError.class);
            }
            catch(IllegalArgumentException e)
            {
                // Expected
            }
        }

        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.MSGPACK, new byte[]{(byte) 0x92, 1}, List.class));
    }

    private static void assertRejected(byte[] data)
    {
        assertThrows(IllegalArgumentException.class, () -> MsgpackValidator.validate(data));
        assertThrows(IllegalArgumentException.class, () -> Codec.decode(Encoding.MSGPACK, data, Object.class));
    }

    /**
     * A value with one binary and one text field.
     *
     * @param data The binary field.
     * @param text The text field.
     */
    public record Holder(byte[] data, String text)
    {
    }
}
