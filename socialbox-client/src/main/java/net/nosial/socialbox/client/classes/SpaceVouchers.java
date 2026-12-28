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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class SpaceVouchers
{
    private final SpaceAddressInterface space;
    private final Supplier<? extends Collection<? extends SpaceEntryInterface>> source;
    private final BiFunction<PeerAddress, TypedKey, AccountSession> sessions;
    private final Map<String, Set<ByteBuffer>> covered = new HashMap<>();
    private Map<ByteBuffer, SpaceEntryInterface> log;

    /**
     * Creates the vouchers of one reading of a log.
     *
     * @param space The space.
     * @param source Reads the log's entries, asked once and only when a compromised session signed one.
     * @param sessions Returns a session of an account by its key, null if its log lists none.
     */
    public SpaceVouchers(SpaceAddressInterface space, Supplier<? extends Collection<? extends SpaceEntryInterface>> source,
                         BiFunction<PeerAddress, TypedKey, AccountSession> sessions)
    {
        this.space = space;
        this.source = source;
        this.sessions = sessions;
    }

    /**
     * Returns whether an entry counts although the session that signed it was compromised.
     *
     * @param entry The entry.
     * @return True if a head its revocation names is the entry or follows it.
     */
    public boolean covers(SpaceEntryInterface entry)
    {
        AccountSession session = this.sessions.apply(entry.actor(), entry.signer());
        if(session == null || !session.compromised() || session.spaceHeads().isEmpty() ||
                session.added() > entry.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue())
        {
            return false;
        }

        return this.covered.computeIfAbsent(entry.actor() + "|" + entry.signer(), key -> this.coveredBy(session.spaceHeads())).contains(ByteBuffer.wrap(entry.hash()));
    }

    /**
     * Determines and returns the set of byte buffer entries that are covered (trusted) within the log,
     * based on a list of specified head entries.
     *
     * @param heads A list of byte arrays representing the head entries to validate coverage for.
     *              These are the entries whose chains are considered for inclusion in the set of vouched entries.
     * @return A set of ByteBuffer objects representing the entries that are vouched for, covering all reachable
     *         entries beginning from the specified head entries.
     */
    private Set<ByteBuffer> coveredBy(List<byte[]> heads)
    {
        if(this.log == null)
        {
            this.log = this.source.get().stream().collect(Collectors.toMap(entry -> ByteBuffer.wrap(entry.hash()), entry -> entry, (first, second) -> first));
        }

        Set<ByteBuffer> named = heads.stream().map(ByteBuffer::wrap).collect(Collectors.toSet());
        Set<ByteBuffer> vouched = new HashSet<>();
        this.log.forEach((hash, entry) ->
        {
            if(!named.contains(ByteBuffer.wrap(SpaceCryptography.logHead(this.space, entry.seq(), entry.hash()))))
            {
                return;
            }

            ByteBuffer at = hash;
            while(this.log.containsKey(at) && vouched.add(at))
            {
                byte[] previous = this.log.get(at).prev();
                at = ByteBuffer.wrap(previous == null ? new byte[0] : previous);
            }
        });

        return vouched;
    }
}
