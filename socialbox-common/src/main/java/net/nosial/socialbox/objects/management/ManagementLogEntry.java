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

package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Arrays;
import java.util.UUID;

/**
 * One action an administrator took, as the server's management log keeps it. Entries form a chain, so one that was
 * changed or removed later shows.
 *
 * @param entryUuid The entry's identifier.
 * @param actor The administrator.
 * @param method The management method called.
 * @param target What it acted on, an address, space or report subject.
 * @param detail What it changed, null if the method says it all.
 * @param created When, in milliseconds.
 * @param reason Why, as the administrator put it, null if they did not say.
 * @param seq Its position, from 1 without a gap.
 * @param previous The hash of the entry before, 32 zero bytes for the first.
 * @param hash Its hash.
 */
public record ManagementLogEntry(UUID entryUuid, PeerAddress actor, String method, String target, String detail, long created, String reason, long seq,
                                 byte[] previous, byte[] hash)
{
    /**
     * Creates the entry that follows another.
     *
     * @param domain The server's domain.
     * @param seq Its position.
     * @param previous The hash of the entry before, 32 zero bytes for the first.
     * @param entryUuid Its identifier.
     * @param actor The administrator.
     * @param method The management method called.
     * @param target What it acted on.
     * @param detail What it changed, may be null.
     * @param reason Why, may be null.
     * @param created When, in milliseconds.
     * @return The entry.
     */
    public static ManagementLogEntry create(String domain, long seq, byte[] previous, UUID entryUuid, PeerAddress actor, String method, String target,
                                            String detail, String reason, long created)
    {
        ManagementLogEntry entry = new ManagementLogEntry(entryUuid, actor, method, target, detail, created, reason, seq, previous, null);
        return new ManagementLogEntry(entryUuid, actor, method, target, detail, created, reason, seq, previous, entry.computeHash(domain));
    }

    /**
     * Computes the hash the entry has to have.
     *
     * @param domain The server's domain.
     * @return The 32 byte hash.
     */
    public byte[] computeHash(String domain)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.MANAGEMENT_LOG).str(domain).integer(this.seq).lp(this.previous).uuid(this.entryUuid).str(this.actor)
                .str(this.method).str(this.target).str(this.detail).str(this.reason).integer(this.created).toByteArray());
    }

    /**
     * Returns whether the entry says what its hash covers.
     *
     * @param domain The server's domain.
     * @return True if its hash is right.
     */
    public boolean isIntact(String domain)
    {
        return this.entryUuid != null && this.actor != null && this.previous != null && Arrays.equals(this.hash, this.computeHash(domain));
    }

    /**
     * Returns whether this entry directly follows another.
     *
     * @param before The other entry.
     * @return True if it names the other's hash and position.
     */
    public boolean follows(ManagementLogEntry before)
    {
        return this.seq == before.seq + 1 && Arrays.equals(this.previous, before.hash);
    }
}
