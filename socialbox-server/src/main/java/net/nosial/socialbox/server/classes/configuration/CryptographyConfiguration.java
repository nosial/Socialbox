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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.HostKeyEndorsement;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.objects.FormerHostKey;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The {@code cryptography} section.
 *
 * @param hostKeyPair The host key pair the server signs with.
 * @param hostKeyExpires The expiry of the host key in seconds since the epoch, 0 for never.
 * @param additionalHostKeys Further public host keys still published during a rotation.
 * @param formerHostKeys Host key pairs this domain used before, each with the time it was replaced. They no longer sign anything but endorsements
 *                       of the published keys, which let servers and clients that pinned an old key accept the
 *                       new one. The host key endorses them in turn, so standings they signed still show who
 *                       wrote the content of accounts that are gone. To rotate, move the old private key here, set
 *                       the new one as {@code host_private_key}, and publish both public keys in DNS until every
 *                       peer has seen the new key. Keep the old private key here afterwards, unless it was
 *                       stolen, since whoever holds it could make up such standings.
 */
public record CryptographyConfiguration(SigningKeyPair hostKeyPair, long hostKeyExpires, List<HostKey> additionalHostKeys,
                                        List<FormerHostKey> formerHostKeys)
{
    /**
     * Loads the section.
     *
     * @return The section.
     * @throws IllegalStateException If the host key is missing or invalid.
     */
    public static CryptographyConfiguration load()
    {
        String privateKey = Configuration.getString("cryptography.host_private_key");
        if(privateKey.isEmpty())
        {
            throw new IllegalStateException("cryptography.host_private_key (SB_CRYPTOGRAPHY_HOST_PRIVATE_KEY) must be set; generate one with 'generate-host-key'");
        }

        SigningKeyPair hostKeyPair;
        try
        {
            hostKeyPair = SigningKeyPair.fromPrivateString(privateKey);
        }
        catch(RuntimeException e)
        {
            throw new IllegalStateException("cryptography.host_private_key is not a valid ml-dsa-65 private key", e);
        }

        List<HostKey> additional = new ArrayList<>();
        for(String key : Configuration.getList("cryptography.additional_host_keys"))
        {
            additional.add(HostKey.parse(key));
        }

        List<FormerHostKey> former = new ArrayList<>();
        for(String key : Configuration.getList("cryptography.previous_host_private_keys"))
        {
            try
            {
                former.add(FormerHostKey.parse(key));
            }
            catch(RuntimeException e)
            {
                throw new IllegalStateException("cryptography.previous_host_private_keys takes ml-dsa-65 private keys, each followed by a slash and the time it was replaced in seconds since 1970", e);
            }
        }

        CryptographyConfiguration configuration = new CryptographyConfiguration(hostKeyPair, Configuration.getLong("cryptography.host_key_expires"), List.copyOf(additional),
                List.copyOf(former));
        if((long) configuration.successors().size() * (former.size() + 1) - 1 > ServerResolver.MAX_ENDORSEMENTS)
        {
            throw new IllegalStateException("cryptography.previous_host_private_keys and cryptography.additional_host_keys hold more keys than a server may endorse");
        }

        return configuration;
    }

    /**
     * Returns every published host key, the signing key first and then the additional keys.
     *
     * @return The published host keys.
     */
    public List<HostKey> getPublishedKeys()
    {
        List<HostKey> keys = new ArrayList<>();
        keys.add(new HostKey(this.hostKeyPair.publicKey(), this.hostKeyExpires));
        keys.addAll(this.additionalHostKeys);
        return List.copyOf(keys);
    }

    /**
     * Returns what the domain's keys say of each other. Every former key names the published ones as its successors, and the
     * key in use does so for the additional ones. The key in use vouches for what the former ones signed, as far as there is
     * room, the last replaced first.
     *
     * @param domain The domain.
     * @return The endorsements.
     */
    public List<HostKeyEndorsement> endorse(String domain)
    {
        long now = System.currentTimeMillis();
        List<HostKeyEndorsement> endorsements = new ArrayList<>();
        for(TypedKey successor : this.successors())
        {
            this.formerHostKeys.forEach(former -> endorsements.add(HostKeyEndorsement.successor(domain, successor, former.replaced() * 1000L, former.keyPair())));
            if(!successor.equals(this.hostKeyPair.publicKey()))
            {
                endorsements.add(HostKeyEndorsement.successor(domain, successor, now, this.hostKeyPair));
            }
        }

        this.formerHostKeys.stream().sorted(Comparator.comparingLong(FormerHostKey::replaced).reversed())
                .limit(ServerResolver.MAX_ENDORSEMENTS - endorsements.size())
                .forEach(former -> endorsements.add(HostKeyEndorsement.former(domain, former.keyPair().publicKey(), former.replaced() * 1000L, this.hostKeyPair)));
        return List.copyOf(endorsements);
    }

    /**
     * Returns the published keys that were not replaced yet.
     */
    private List<TypedKey> successors()
    {
        return this.getPublishedKeys().stream().map(HostKey::key).filter(key -> this.formerHostKeys.stream()
                .noneMatch(former -> former.keyPair().publicKey().equals(key))).toList();
    }

    /**
     * Returns when the last published key expires.
     *
     * @return The time in seconds since the epoch, 0 for never.
     */
    public long getLastExpiry()
    {
        List<HostKey> published = this.getPublishedKeys();
        return published.stream().anyMatch(key -> key.expires() == 0) ? 0 : published.stream().mapToLong(HostKey::expires).max().orElse(0);
    }
}
