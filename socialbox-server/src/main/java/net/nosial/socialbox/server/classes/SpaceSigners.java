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

import com.github.benmanes.caffeine.cache.Cache;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.protocol.Visit;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

public final class SpaceSigners
{
    private static final Logger log = LoggerFactory.getLogger(SpaceSigners.class);

    private static final long REFRESH = 5 * 60_000;
    private static final Cache<String, Long> ISSUED = Caches.create();

    /**
     * Remembers a session key that just signed something for a space, in the background. A home server that cannot be
     * reached is asked again with the author's next object.
     *
     * @param spaceId The space's internal id.
     * @param session The author's session.
     */
    public static void record(long spaceId, SessionRow session)
    {
        PeerAddress author = session.getAddress();
        TypedKey signer = session.getIdentityKey();
        Visit visit = session.getVisit();
        byte[] hash = hash(signer);
        String key = spaceId + "|" + HexFormat.of().formatHex(hash);
        Long issued = ISSUED.getIfPresent(key);
        if(spaceId == SpaceIds.NONE || (issued != null && System.currentTimeMillis() - issued < REFRESH))
        {
            return;
        }

        SocialboxServer.EXECUTOR.execute(() ->
        {
            try
            {
                Standing standing = ServerIdentity.isLocal(author) ? Federation.issueStanding(author, signer, true) : Federation.fetchRecentStanding(author, visit);
                if(!standing.isGood())
                {
                    return;
                }

                byte[] encoded = Codec.encode(Encoding.MSGPACK, standing);
                DatabaseConnection.update("""
                        INSERT INTO space_signers (space_id, signer, first, newest, issued)
                        VALUES (?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE newest=IF(VALUES(issued)>issued, VALUES(newest), newest), issued=GREATEST(issued, VALUES(issued))
                        """, spaceId, hash, encoded, encoded, standing.issued());
                ISSUED.put(key, standing.issued());
            }
            catch(RuntimeException e)
            {
                log.debug("No standing of {} for what it signed", author, e);
            }
        });
    }

    /**
     * Returns the standings held for session keys.
     *
     * @param spaceId The space's internal id.
     * @param signers The keys.
     * @return Up to two standings for each key known.
     */
    public static List<Standing> list(long spaceId, List<TypedKey> signers)
    {
        List<Standing> standings = new ArrayList<>();
        for(TypedKey signer : signers)
        {
            DatabaseConnection.query("SELECT first, newest FROM space_signers WHERE space_id=? AND signer=?", resultSet ->
            {
                Standing first = Codec.decode(Encoding.MSGPACK, resultSet.getBytes("first"), Standing.class);
                Standing newest = Codec.decode(Encoding.MSGPACK, resultSet.getBytes("newest"), Standing.class);
                standings.add(first);
                if(newest.issued() != first.issued())
                {
                    standings.add(newest);
                }

                return null;
            }, spaceId, hash(signer));
        }

        return standings;
    }

    /**
     * Returns the hash of a session key, which is stored in the database instead of the key itself.
     *
     * @param signer The session key.
     * @return The hash.
     */
    private static byte[] hash(TypedKey signer)
    {
        return Cryptography.hash(new LpWriter().key(signer).toByteArray());
    }
}
