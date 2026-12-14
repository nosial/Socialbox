package net.nosial.socialbox.server.classes;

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

import java.util.List;

public final class ServerIdentity
{
    private static final long INFORMATION_LIFETIME = 3_600_000L;

    private static volatile ServerInfo serverInformation;
    private static volatile byte[] internalKey;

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
     * Returns the DNS record this server's domain must publish.
     *
     * @return The DNS record.
     */
    public static DnsRecord getDnsRecord()
    {
        TransportConfiguration transport = Configuration.getTransportConfiguration();
        return new DnsRecord(transport.getPublishedHost(getDomain()), transport.getPublishedPort(), transport.isTlsEnabled(), getCrypto(),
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
            internalKey = Cryptography.deriveKey(DomainLabel.INTERNAL_KEY, new LpWriter().str(getDomain()).toByteArray(), getHostKeyPair().seed());
        }

        return internalKey;
    }

    /**
     * Checks that a signed object's time is within the allowed window of the server's clock.
     *
     * @param time The time in milliseconds.
     * @throws SocialboxException With EXPIRED if it is outside the window.
     */
    public static void requireCurrent(long time)
    {
        long window = Configuration.getPoliciesConfiguration().actionTimeWindow() * 1000L;
        if(Math.abs(System.currentTimeMillis() - time) > window)
        {
            throw new SocialboxException(StandardError.EXPIRED, "The signed time is outside the allowed window");
        }
    }
}
