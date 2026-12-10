package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.classes.encoding.capnp.CapnpSchema;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import org.capnproto.MessageBuilder;
import org.capnproto.MessageReader;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class CapnpTest
{
    private static final StructSchema ERROR = CapnpSchema.get().struct("core.capnp:Error");
    private static final StructSchema UUID = CapnpSchema.get().struct("core.capnp:Uuid");
    private static final StructSchema SEALED_KEY = CapnpSchema.get().struct("objects/cryptography.capnp:SealedKey");

    @Test
    public void testRoundTrip()
    {
        MessageBuilder message = new MessageBuilder();
        CapnpStruct.Builder error = message.initRoot(ERROR.factory());
        error.setLong(ERROR.field("code"), -1003);
        error.setText(ERROR.field("message"), "Session not found");

        byte[] packed = Capnp.pack(message);
        CapnpStruct.Reader read = Capnp.unpack(packed, 1024).getRoot(ERROR.factory());

        assertEquals(-1003, read.getLong(ERROR.field("code")));
        assertEquals("Session not found", read.getText(ERROR.field("message")));
    }

    @Test
    public void testZeroRunBomb()
    {
        byte[] bomb = new byte[200];

        for(int i = 0; i < bomb.length; i += 2)
        {
            bomb[i] = 0x00;
            bomb[i + 1] = (byte) 0xFF;
        }

        assertThrows(IllegalArgumentException.class, () -> Capnp.unpack(bomb, 64 * 1024));
    }

    @Test
    public void testMalformed()
    {
        MessageBuilder message = new MessageBuilder();
        message.initRoot(UUID.factory()).setLong(UUID.field("hi"), 1);
        byte[] packed = Capnp.pack(message);

        assertThrows(IllegalArgumentException.class, () -> Capnp.unpack(Arrays.copyOf(packed, packed.length - 1), 1024));

        byte[] trailing = Arrays.copyOf(packed, packed.length + 2);
        trailing[packed.length] = 0x01;
        trailing[packed.length + 1] = 0x01;
        assertThrows(IllegalArgumentException.class, () -> Capnp.unpack(trailing, 1024));

        // One segment claiming 1,000 words, with nothing after the table.
        byte[] lying = Capnp.unpackBytes(packed, 1024);
        lying[4] = (byte) 0xE8;
        lying[5] = 0x03;
        assertThrows(IllegalArgumentException.class, () -> Capnp.unpack(repack(Arrays.copyOf(lying, 8)), 1024));
    }

    @Test
    public void testUnpackMatchesRuntime()
    {
        MessageBuilder message = new MessageBuilder();
        CapnpStruct.Builder key = message.initRoot(SEALED_KEY.factory());
        key.setText(SEALED_KEY.field("recipient"), "alice@example.com");
        byte[] raw = new byte[1952];
        Arrays.fill(raw, (byte) 0x5A);
        key.setData(SEALED_KEY.field("encapsulation"), raw);

        byte[] packed = Capnp.pack(message);
        MessageReader read = Capnp.unpack(packed, 8192);
        CapnpStruct.Reader root = read.getRoot(SEALED_KEY.factory());
        assertEquals("alice@example.com", root.getText(SEALED_KEY.field("recipient")));
        assertArrayEquals(raw, root.getData(SEALED_KEY.field("encapsulation")));
    }

    /**
     * Packs an array of bytes by applying a custom tag and structure.
     *
     * The method takes an input byte array (`unpacked`), processes it in chunks of 8 bytes,
     * and produces a new byte array where each chunk is prefixed with a `0xFF` byte and ends with a `0x00` byte.
     *
     * @param unpacked The input byte array to be repacked. Its length must be a multiple of 8.
     * @return A new byte array containing the repacked structure. Each 8-byte chunk from the input is prefixed
     *         with `0xFF` and suffixed with `0x00`.
     */
    private static byte[] repack(byte[] unpacked)
    {
        // Every word as a 0xFF tag with no run, so it unpacks to exactly these bytes.
        byte[] out = new byte[unpacked.length / 8 * 10];
        int pos = 0;

        for(int i = 0; i < unpacked.length; i += 8)
        {
            out[pos++] = (byte) 0xFF;
            System.arraycopy(unpacked, i, out, pos, 8);
            pos += 8;
            out[pos++] = 0;
        }

        return out;
    }
}
