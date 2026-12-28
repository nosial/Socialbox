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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Comparator;
import java.util.List;

/**
 * A session's proof of life, stored sealed in the collection {@code core.sessions} and signed by the session
 * itself. The server can neither read nor forge one, so it cannot keep a stolen session alive in the eyes of the
 * account's other sessions; it can only hide heartbeats. Sessions also compare the account log heads in each other's
 * heartbeats to notice a server that shows them different logs.
 *
 * @param address The account.
 * @param signingKey The session's signing key, which signs the heartbeat.
 * @param label The session's human name, which the account log no longer carries.
 * @param lastActive When the session was last used (ms).
 * @param logSeq The seq of the account log head the session last saw.
 * @param logHash The hash of that head.
 * @param sync The sync collection heads the session last verified.
 * @param kexKey The key other sessions seal this session's next key box to, null for the one its log entry names. A session
 *               replaces it regularly, so a copied session file does not open the generations that follow.
 * @param keeper Whether the session's device holds a copy of every file the account owns.
 * @param signer The session's signing key.
 * @param signature The signature.
 */
public record Heartbeat(PeerAddress address, TypedKey signingKey, String label, long lastActive, long logSeq, byte[] logHash, List<CollectionHead> sync,
                        TypedKey kexKey, boolean keeper, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * A sync collection's head as the session last verified it.
     *
     * @param collection The collection.
     * @param head Its head.
     * @param digest Its digest.
     */
    public record CollectionHead(String collection, long head, byte[] digest)
    {
    }

    /**
     * Normalizes the heads, sorted by collection.
     */
    public Heartbeat
    {
        sync = sync == null ? List.of() : sync.stream().sorted(Comparator.comparing(CollectionHead::collection)).toList();
    }

    /**
     * The maximum length of a session label.
     */
    public static final int MAX_LABEL_LENGTH = 64;

    /**
     * Creates and signs a heartbeat.
     *
     * @param address The account.
     * @param sessionKeyPair The session's signing key pair.
     * @param label The session's label.
     * @param head The account log head the session sees.
     * @param sync The sync collection heads the session last verified.
     * @param kexKey The session's newest box key, null for the one in the log.
     * @param keeper Whether this device holds a copy of every file the account owns.
     * @return The heartbeat.
     */
    public static Heartbeat create(PeerAddress address, SigningKeyPair sessionKeyPair, String label, AccountLogHead head, List<CollectionHead> sync, TypedKey kexKey,
                                   boolean keeper)
    {
        String safeLabel = label == null ? "" : label.length() > MAX_LABEL_LENGTH ? label.substring(0, MAX_LABEL_LENGTH) : label;
        long now = System.currentTimeMillis();
        Heartbeat unsigned = new Heartbeat(address, sessionKeyPair.publicKey(), safeLabel, now, head.seq(), head.hash(), sync, kexKey, keeper,
                sessionKeyPair.publicKey(), new byte[0]);
        return new Heartbeat(address, sessionKeyPair.publicKey(), safeLabel, now, head.seq(), head.hash(), sync, kexKey, keeper, sessionKeyPair.publicKey(),
                sessionKeyPair.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.HEARTBEAT)
                .str(this.address)
                .key(this.signingKey)
                .str(this.label)
                .integer(this.lastActive)
                .integer(this.logSeq)
                .lp(this.logHash)
                .integer(this.sync.size());
        this.sync.forEach(head -> writer.str(head.collection()).integer(head.head()).lp(head.digest()));
        return writer.key(this.kexKey).integer(this.keeper ? 1 : 0).key(this.signer).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.address != null && this.signingKey != null && this.signingKey.equals(this.signer) && this.label != null &&
                this.label.length() <= MAX_LABEL_LENGTH && this.logHash != null &&
                (this.kexKey == null || this.kexKey.isAlgorithm(Algorithm.X25519_MLKEM768));
    }
}
