package net.nosial.socialbox.classes.cryptography;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TransparencyTreesTest
{
    @Test
    public void testLogKnownValues()
    {
        MerkleLog log = new MerkleLog();
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", HexFormat.of().formatHex(log.root(0)));
        byte[] leaf = MerkleLog.leafHash(new byte[0]);
        assertEquals("6e340b9cffb37a989ca544e6bb780a2c78901d3fb33738768511a30617afa01d", HexFormat.of().formatHex(leaf));
        log.append(leaf);
        assertArrayEquals(leaf, log.root(1));
    }

    @Test
    public void testLogProofs()
    {
        MerkleLog log = new MerkleLog();
        List<byte[]> roots = new ArrayList<>();
        roots.add(log.root(0));
        for(int i = 0; i < 40; i++)
        {
            log.append(MerkleLog.leafHash(("leaf " + i).getBytes(StandardCharsets.UTF_8)));
            roots.add(log.root(log.size()));
        }

        for(int size = 1; size <= 40; size++)
        {
            for(int index = 0; index < size; index++)
            {
                byte[] leaf = MerkleLog.leafHash(("leaf " + index).getBytes(StandardCharsets.UTF_8));
                assertTrue(MerkleLog.verifyInclusion(leaf, index, size, roots.get(size), log.inclusion(index, size)), index + "/" + size);
                assertFalse(MerkleLog.verifyInclusion(MerkleLog.leafHash(new byte[]{1}), index, size, roots.get(size), log.inclusion(index, size)));
            }

            for(int from = 1; from <= size; from++)
            {
                List<byte[]> proof = log.consistency(from, size);
                assertTrue(MerkleLog.verifyConsistency(from, size, roots.get(from), roots.get(size), proof), from + "->" + size);
                assertFalse(MerkleLog.verifyConsistency(from, size, roots.get(from), Cryptography.hash(new byte[]{9}), proof));
            }
        }
    }

    @Test
    public void testMapProofs()
    {
        SparseMerkleMap map = new SparseMerkleMap();
        List<byte[]> keys = new ArrayList<>();
        for(int i = 0; i < 300; i++)
        {
            byte[] key = Cryptography.hash(("key " + i).getBytes(StandardCharsets.UTF_8));
            keys.add(key);
            map.put(key, Cryptography.hash(("value " + i).getBytes(StandardCharsets.UTF_8)));
        }

        byte[] root = map.root();
        for(int i = 0; i < keys.size(); i++)
        {
            byte[] value = Cryptography.hash(("value " + i).getBytes(StandardCharsets.UTF_8));
            List<byte[]> proof = map.prove(keys.get(i));
            assertTrue(proof.size() < 30, "proofs stay logarithmic");
            assertTrue(SparseMerkleMap.verify(root, keys.get(i), value, proof));
            assertFalse(SparseMerkleMap.verify(root, keys.get(i), Cryptography.hash(new byte[]{1}), proof));
        }

        map.put(keys.getFirst(), Cryptography.hash(new byte[]{2}));
        assertFalse(java.util.Arrays.equals(root, map.root()));
        assertTrue(SparseMerkleMap.verify(map.root(), keys.getFirst(), Cryptography.hash(new byte[]{2}), map.prove(keys.getFirst())));
        assertThrows(IllegalArgumentException.class, () -> map.prove(Cryptography.hash(new byte[]{3})));

        SparseMerkleMap one = new SparseMerkleMap();
        one.put(keys.get(5), keys.get(6));
        assertTrue(SparseMerkleMap.verify(one.root(), keys.get(5), keys.get(6), one.prove(keys.get(5))));
        assertEquals(0, one.prove(keys.get(5)).size());
    }

    @Test
    public void testMapCacheStaysCurrent()
    {
        Map<String, byte[]> keysAndValues = new HashMap<>();
        SparseMerkleMap map = new SparseMerkleMap();
        for(int i = 0; i < 120; i++)
        {
            byte[] key = Cryptography.hash(("key " + (i % 3 == 2 ? i / 2 : i) / 2).getBytes(StandardCharsets.UTF_8));
            key[31] = (byte) (i % 2);
            map.put(key, Cryptography.hash(("value " + i).getBytes(StandardCharsets.UTF_8)));
            keysAndValues.put(HexFormat.of().formatHex(key), map.get(key));

            SparseMerkleMap fresh = new SparseMerkleMap();
            keysAndValues.forEach((name, value) -> fresh.put(HexFormat.of().parseHex(name), value));
            assertArrayEquals(fresh.root(), map.root(), "step " + i);
            assertTrue(SparseMerkleMap.verify(map.root(), key, map.get(key), map.prove(key)));
        }
    }

    @Test
    public void testMapRemoveMatchesRebuild()
    {
        Map<String, byte[]> keysAndValues = new HashMap<>();
        SparseMerkleMap map = new SparseMerkleMap();
        List<byte[]> keys = new ArrayList<>();
        for(int i = 0; i < 60; i++)
        {
            byte[] key = Cryptography.hash(("key " + i / 2).getBytes(StandardCharsets.UTF_8));
            key[31] = (byte) (i % 2);
            byte[] value = Cryptography.hash(("value " + i).getBytes(StandardCharsets.UTF_8));
            map.put(key, value);
            keysAndValues.put(HexFormat.of().formatHex(key), value);
            keys.add(key);
        }

        map.root();
        for(int i = 0; i < keys.size(); i += 3)
        {
            byte[] key = keys.get(i);
            assertTrue(map.remove(key));
            assertFalse(map.remove(key));
            keysAndValues.remove(HexFormat.of().formatHex(key));

            SparseMerkleMap fresh = new SparseMerkleMap();
            keysAndValues.forEach((name, value) -> fresh.put(HexFormat.of().parseHex(name), value));
            assertArrayEquals(fresh.root(), map.root(), "removal " + i);
            assertEquals(fresh.size(), map.size());
        }

        keys.forEach(map::remove);
        assertArrayEquals(new byte[32], map.root());
    }
}
