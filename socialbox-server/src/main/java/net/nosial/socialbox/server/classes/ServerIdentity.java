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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.objects.FormerHostKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;

public final class ServerIdentity
{
    private static final long INFORMATION_LIFETIME = 3_600_000L;
    private static final long EXPIRY_NOTICE = 30L * 86_400_000L;
    private static final long EXPIRY_REMINDER = 86_400_000L;

    private static final Logger log = LoggerFactory.getLogger(ServerIdentity.class);

    private static volatile ServerInfo serverInformation;
    private static volatile byte[] internalKey;
    private static volatile long reminded;

    /**
     * Returns the domain this server serves.
     *
     * @return The domain.
     */
    public static String getDomain()
    {
        return Configuration.getInstanceConfiguration().domain();
    }

    /**
     * Returns whether an address belongs to this server.
     *
     * @param address The address.
     * @return True if local.
     */
    public static boolean isLocal(PeerAddress address)
    {
        return address != null && getDomain().equals(address.domain());
    }

    /**
     * Returns the host key pair.
     *
     * @return The host key pair.
     */
    public static SigningKeyPair getHostKeyPair()
    {
        return Configuration.getCryptographyConfiguration().hostKeyPair();
    }

    /**
     * Returns the algorithms this server requires.
     *
     * @return The crypto parameters.
     */
    public static CryptographyParameters getCrypto()
    {
        return CryptographyParameters.DEFAULT;
    }

    /**
     * Returns the signed server information, re-signed every hour.
     *
     * @return The server information.
     */
    public static ServerInfo getServerInfo()
    {
        ServerInfo information = serverInformation;
        if(information == null || System.currentTimeMillis() - information.issued() > INFORMATION_LIFETIME)
        {
            TransportConfiguration transport = Configuration.getTransportConfiguration();
            information = ServerInfo.create(getDomain(), getCrypto(), Configuration.getCryptographyConfiguration().getPublishedKeys(),
                    List.copyOf(transport.enabled()), Configuration.getCapabilitiesConfiguration().advertised(), Configuration.getLimitsConfiguration().properties(),
                    PictureManager.get(PeerAddress.host(getDomain()).toString()),
                    getHostKeyPair(),
                    Configuration.getCryptographyConfiguration().endorse(getDomain()));
            serverInformation = information;
        }

        return information;
    }

    /**
     * Drops the signed server information, so the next request signs it again (after the host's picture changed).
     */
    public static void invalidate()
    {
        serverInformation = null;
    }

    /**
     * Warns the operator once a day when the last published host key is about to expire. Clients pinned to it take a new key only
     * if it vouched for that one in time.
     */
    public static void warnBeforeExpiry()
    {
        long now = System.currentTimeMillis();
        long expires = Configuration.getCryptographyConfiguration().getLastExpiry() * 1000L;
        if(expires != 0 && expires - now < EXPIRY_NOTICE && now - reminded >= EXPIRY_REMINDER)
        {
            reminded = now;
            log.warn("The last host key expires on {}. Publish a new one beside it before then, or every client and server refuses this domain", Instant.ofEpochMilli(expires));
        }
    }

    /**
     * Returns the DNS record this server's domain must publish.
     *
     * @return The DNS record.
     */
    public static DnsRecord getDnsRecord()
    {
        TransportConfiguration transport = Configuration.getTransportConfiguration();
        return new DnsRecord(transport.getPublishedHost(getDomain()), transport.getPublishedPort(), transport.isTlsPublished(), getCrypto(),
                Configuration.getCryptographyConfiguration().getPublishedKeys().stream().map(HostKeyFingerprint::of).toList());
    }

    /**
     * Returns the key that encrypts data only this server reads back (stored session keys), derived from the host key.
     *
     * @return The internal key.
     */
    public static byte[] getInternalKey()
    {
        if(internalKey == null)
        {
            internalKey = internalKey(getHostKeyPair());
        }

        return internalKey;
    }

    /**
     * Returns the internal key derived from a host key pair.
     *
     * @param hostKeyPair The host key pair.
     * @return The internal key.
     */
    private static byte[] internalKey(SigningKeyPair hostKeyPair)
    {
        return Cryptography.deriveKey(DomainLabel.INTERNAL_KEY, new LpWriter().str(getDomain()).toByteArray(), hostKeyPair.seed());
    }

    /**
     * Opens a value this server sealed with its internal key. The internal key follows the host key, so what was sealed before
     * the host key changed opens with the keys this domain used before.
     *
     * @param sealed The sealed value.
     * @param aad The additional data it was sealed with.
     * @return The value.
     * @throws CryptographyException If none of the keys opens it.
     */
    public static byte[] unseal(byte[] sealed, byte[] aad)
    {
        try
        {
            return Cryptography.unseal(getInternalKey(), sealed, aad);
        }
        catch(CryptographyException e)
        {
            for(FormerHostKey former : Configuration.getCryptographyConfiguration().formerHostKeys())
            {
                try
                {
                    return Cryptography.unseal(internalKey(former.keyPair()), sealed, aad);
                }
                catch(CryptographyException ignored)
                {
                    // Sealed with another one
                }
            }

            throw e;
        }
    }

    /**
     * Checks that a signed object's time is within the allowed window of the server's clock.
     *
     * @param time The time in milliseconds.
     * @throws SocialboxException With EXPIRED if it is outside the window.
     */
    public static void requireCurrent(long time)
    {
        long window = ProtocolConstant.ACTION_TIME_WINDOW.getValue();
        if(Math.abs(System.currentTimeMillis() - time) > window)
        {
            throw new SocialboxException(StandardError.EXPIRED, "The signed time is outside the allowed window");
        }
    }
}
