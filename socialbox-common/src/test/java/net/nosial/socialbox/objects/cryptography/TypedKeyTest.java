package net.nosial.socialbox.objects.cryptography;

import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TypedKeyTest
{
    private static byte[] raw(Algorithm algorithm, int seed)
    {
        byte[] raw = new byte[algorithm.getPublicKeyLength()];
        Arrays.fill(raw, (byte) seed);
        return raw;
    }

    @Test
    public void testConstruction()
    {
        assertThrows(CryptographyException.class, () -> new TypedKey(null, new byte[1952]));
        assertThrows(CryptographyException.class, () -> new TypedKey(Algorithm.ML_DSA_65, null));
        assertThrows(CryptographyException.class, () -> new TypedKey(Algorithm.HKDF_SHA256, new byte[32]));
        assertThrows(CryptographyException.class, () -> new TypedKey(Algorithm.ML_DSA_65, raw(Algorithm.X25519_MLKEM768, 1)));
        assertThrows(CryptographyException.class, () -> new TypedKey(Algorithm.X25519_MLKEM768, raw(Algorithm.ML_DSA_65, 1)));
        assertThrows(CryptographyException.class, () -> new TypedKey(Algorithm.ML_DSA_65, new byte[0]));
    }

    @Test
    public void testDefensiveCopies()
    {
        byte[] bytes = raw(Algorithm.ML_DSA_65, 7);
        TypedKey key = new TypedKey(Algorithm.ML_DSA_65, bytes);
        bytes[0] = 99;
        key.raw()[1] = 99;
        assertArrayEquals(raw(Algorithm.ML_DSA_65, 7), key.raw());
    }

    @Test
    public void testEqualityAndFingerprint()
    {
        TypedKey key = new TypedKey(Algorithm.ML_DSA_65, raw(Algorithm.ML_DSA_65, 7));
        TypedKey same = new TypedKey(Algorithm.ML_DSA_65, raw(Algorithm.ML_DSA_65, 7));
        TypedKey other = new TypedKey(Algorithm.ML_DSA_65, raw(Algorithm.ML_DSA_65, 8));

        assertEquals(key, same);
        assertEquals(key.hashCode(), same.hashCode());
        assertNotEquals(key, other);
        assertEquals(key, TypedKey.parse(key.toString()));
        assertArrayEquals(key.fingerprint(), same.fingerprint());
        assertEquals(32, key.fingerprint().length);
        assertFalse(Arrays.equals(key.fingerprint(), other.fingerprint()));
    }

    @Test
    public void testMalformedText()
    {
        String body = new TypedKey(Algorithm.ML_DSA_65, raw(Algorithm.ML_DSA_65, 7)).toString().substring("ml-dsa-65:".length());
        for(String bad : new String[]{null, "", ":" + body, "ML-DSA-65:" + body, "ml-dsa-65:" + body + "=", "ml-dsa-65:" + body + "A",
                "ml-dsa-65 :" + body, "x25519-mlkem768:" + body})
        {
            assertThrows(CryptographyException.class, () -> TypedKey.parse(bad), String.valueOf(bad));
        }

        // Unknown names of an enum with a default constant read as that constant, so Algorithm must never have one, or
        // a name this code does not know would be taken for a real algorithm
        assertNull(NamedEnumInterface.getDefault(Algorithm.class));
        assertThrows(CryptographyException.class, () -> Algorithm.parse("ml-dsa-87"));

        assertThrows(CryptographyException.class, () -> TypedKey.parsePrivate("ml-dsa-65:AAAA"));
        assertThrows(CryptographyException.class, () -> TypedKey.parsePrivate("hkdf-sha256:" + "A".repeat(43)));
    }
}
