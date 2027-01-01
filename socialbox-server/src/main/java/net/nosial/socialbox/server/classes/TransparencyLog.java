/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.cryptography.SparseMerkleMap;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TransparencyLog
{
    private static final SparseMerkleMap MAP = new SparseMerkleMap();
    private static final MerkleLog HISTORY = new MerkleLog();
    private static final Map<PeerAddress, AccountLogHead> HEADS = new HashMap<>();
    private static TransparencyHead head;
    private static boolean loaded;

    /**
     * Records an account's new log head.
     *
     * @param address The local account.
     * @param logHead The head, null for a closed account.
     */
    public static synchronized void update(PeerAddress address, AccountLogHead logHead)
    {
        load();
        AccountLogHead value = logHead == null ? new AccountLogHead(-1, new byte[0]) : logHead;
        HEADS.put(address, value);
        MAP.put(Transparency.key(address), Transparency.value(value.seq(), value.hash()));
        commit();
    }

    /**
     * Takes an erased or deleted account out of the map, as a rebuild from the database would.
     *
     * @param address The local account.
     */
    public static synchronized void remove(PeerAddress address)
    {
        load();
        if(HEADS.remove(address) != null && MAP.remove(Transparency.key(address)))
        {
            commit();
        }
    }

    /**
     * Returns where a local account stands, with the proofs a client checks.
     *
     * @param address The local account.
     * @param knownSize The history size the asker last saw, 0 for none.
     * @return The proof.
     * @throws SocialboxException With NOT_FOUND if the map holds no such account.
     */
    public static synchronized TransparencyProof prove(PeerAddress address, long knownSize)
    {
        settle();
        AccountLogHead logHead = HEADS.get(address);
        if(logHead == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such account in this domain's transparency log");
        }

        List<byte[]> consistency = knownSize > 0 && knownSize < head.size() ? HISTORY.consistency(knownSize, head.size()) : List.of();
        return new TransparencyProof(head, logHead.seq(), logHead.hash(), MAP.prove(Transparency.key(address)), HISTORY.inclusion(head.size() - 1, head.size()), consistency);
    }

    /**
     * Returns the proof that the history of one size is a prefix of a larger one.
     *
     * @param from The smaller size, at least 1.
     * @param to The larger size, at most the history's.
     * @return The proof.
     * @throws SocialboxException With NOT_FOUND if the history is not that large.
     */
    public static synchronized List<byte[]> consistency(long from, long to)
    {
        settle();
        if(from < 1 || from > to || to > HISTORY.size())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "The transparency history has " + HISTORY.size() + " maps");
        }

        return HISTORY.consistency(from, to);
    }

    /**
     * Returns the current signed head.
     *
     * @return The head.
     */
    public static synchronized TransparencyHead head()
    {
        settle();
        return head;
    }

    /**
     * Loads the transparency log state into memory if it has not already been loaded.
     */
    private static void load()
    {
        if(loaded)
        {
            return;
        }

        for(Object[] row : DatabaseConnection.query("""
                SELECT a.username, l.entry
                FROM account_log l
                JOIN accounts a ON a.uuid=l.account_uuid
                WHERE l.seq=(SELECT MAX(m.seq) FROM account_log m WHERE m.account_uuid=l.account_uuid)
                """, resultSet -> new Object[]{resultSet.getString("username"),
                Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), AccountLogEntry.class)}))
        {
            AccountLogEntry entry = (AccountLogEntry) row[1];
            PeerAddress address = new PeerAddress((String) row[0], ServerIdentity.getDomain());
            HEADS.put(address, new AccountLogHead(entry.seq(), entry.hash()));
            MAP.put(Transparency.key(address), Transparency.value(entry.seq(), entry.hash()));
        }

        List<byte[]> roots = DatabaseConnection.query("SELECT map_root FROM transparency_epochs ORDER BY idx", resultSet -> resultSet.getBytes("map_root"));
        roots.forEach(root -> HISTORY.append(Transparency.epochLeaf(HISTORY.size(), root)));
        loaded = true;
        if(!roots.isEmpty() && Arrays.equals(roots.getLast(), MAP.root()))
        {
            head = TransparencyHead.create(ServerIdentity.getDomain(), HISTORY.size(), HISTORY.root(HISTORY.size()), MAP.root(), ServerIdentity.getHostKeyPair());
        }
    }

    /**
     * Loads the log and commits the map if the signed head does not cover it, as after a commit that failed.
     */
    private static void settle()
    {
        load();
        if(head == null || !Arrays.equals(head.mapRoot(), MAP.root()))
        {
            commit();
        }
    }

    /**
     * Commits the current transparency map state as a new epoch.
     */
    private static void commit()
    {
        byte[] root = MAP.root();
        long index = HISTORY.size();
        DatabaseConnection.update("INSERT INTO transparency_epochs (idx, map_root, created) VALUES (?, ?, ?)", index, root, System.currentTimeMillis());
        HISTORY.append(Transparency.epochLeaf(index, root));
        head = TransparencyHead.create(ServerIdentity.getDomain(), HISTORY.size(), HISTORY.root(HISTORY.size()), root, ServerIdentity.getHostKeyPair());
    }
}
