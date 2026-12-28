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
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

public final class TransparencyHeads
{
    private static final Logger log = LoggerFactory.getLogger(TransparencyHeads.class);
    private static final Cache<String, TransparencyHead> FRESH = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofHours(1)).build();

    /**
     * Returns the newest head held of another domain, which is asked for a newer one at most once an hour.
     *
     * @param domain The domain.
     * @return The head, signed by the domain.
     * @throws SocialboxException With NOT_FOUND if none could be had.
     */
    public static TransparencyHead get(String domain)
    {
        TransparencyHead fresh = FRESH.getIfPresent(domain);
        if(fresh != null)
        {
            return fresh;
        }

        TransparencyHead held = held(domain);
        TransparencyHead newest = held;
        try
        {
            newest = Federation.withExternal(domain, client -> refresh(client, domain, held));
            if(newest != held)
            {
                DatabaseConnection.update("INSERT INTO transparency_heads (domain, head) VALUES (?, ?) ON DUPLICATE KEY UPDATE head=VALUES(head)", domain,
                        Codec.encode(Encoding.MSGPACK, newest));
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            log.debug("No newer transparency head of {}: {}", domain, e.getMessage());
        }

        if(newest == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No transparency head of that domain is held");
        }

        FRESH.put(domain, newest);
        return newest;
    }

    /**
     * Returns whether a head an override receipt carries was signed by its domain and fits the head this server holds of it. A
     * smaller history never has a later time, so a receipt that was dated back contradicts what this server saw meanwhile.
     *
     * @param head The head, with a valid signature.
     * @return True if it fits, or if this server never held a head of that domain.
     */
    public static boolean agrees(TransparencyHead head)
    {
        if(!Federation.getResolver().wasTrustedKey(head.domain(), head.hostKey(), head.time()))
        {
            return false;
        }

        TransparencyHead held = held(head.domain());
        return held == null || Transparency.isOrdered(held, head) && Federation.withExternal(head.domain(),
                client -> client.transparency().isConsistent(held, head.size(), head.historyRoot())
        );
    }

    /**
     * Returns the head this server holds of a domain, or null if none.
     *
     * @param domain The domain.
     * @return The head, or null.
     */
    private static TransparencyHead held(String domain)
    {
        return DatabaseConnection.queryOne("SELECT head FROM transparency_heads WHERE domain=?", resultSet ->
                Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("head"), TransparencyHead.class), domain);
    }

    /**
     * Asks a domain for its head and takes it only if it extends the one held. A domain that started over has new host keys, so
     * what the old ones signed no longer binds it.
     *
     * @param client The client to the domain.
     * @param domain The domain.
     * @param held The head this server holds of the domain, or null if none.
     * @return The head to hold, which may be the same as held.
     */
    private static TransparencyHead refresh(SocialboxClient client, String domain, TransparencyHead held)
    {
        TransparencyHead head = client.call(StandardMethod.TRANSPARENCY_GET_HEAD, AbstractMethods.parameters(), TransparencyHead.class);
        if(head == null || !domain.equals(head.domain()) || !head.verifySignature() || !Federation.getResolver().isTrustedKey(domain, head.hostKey()))
        {
            throw new VerificationException(VerificationException.Reason.TRANSPARENCY, "It gave a head it did not sign");
        }

        if(held == null || !Federation.getResolver().isTrustedKey(domain, held.hostKey()))
        {
            return head;
        }

        if(head.size() <= held.size())
        {
            if(head.size() == held.size() && !Arrays.equals(head.historyRoot(), held.historyRoot()))
            {
                log.warn("{} signed two transparency histories of the same size", domain);
            }

            return held;
        }

        List<byte[]> proof = List.of(client.call(StandardMethod.TRANSPARENCY_GET_CONSISTENCY, AbstractMethods.parameters("from", held.size(), "to", head.size()),
                byte[][].class));
        if(MerkleLog.verifyConsistency(held.size(), head.size(), held.historyRoot(), head.historyRoot(), proof))
        {
            return head;
        }

        log.warn("{} signed a transparency history that does not extend the one it showed before", domain);
        return held;
    }
}
