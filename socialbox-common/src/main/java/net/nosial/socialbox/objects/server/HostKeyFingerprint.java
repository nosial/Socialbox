package net.nosial.socialbox.objects.server;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.security.MessageDigest;
import java.util.Arrays;

/**
 * A host key as DNS publishes and clients pin it: its fingerprint ({@link TypedKey#fingerprint()}) and expiry.
 * Post-quantum keys do not fit a DNS record, so the record names fingerprints and the server presents the full keys
 * in its signed information, where each is checked against its fingerprint.
 *
 * @param fingerprint The 32 byte key fingerprint.
 * @param expires The expiry in seconds since the epoch, 0 for never.
 */
public record HostKeyFingerprint(byte[] fingerprint, long expires)
{
    /**
     * Validates and copies the fingerprint.
     */
    public HostKeyFingerprint
    {
        if(fingerprint == null || fingerprint.length != Cryptography.HASH_LENGTH)
        {
            throw new CryptographyException("Host key fingerprints are 32 bytes");
        }

        fingerprint = fingerprint.clone();
    }

    /**
     * Returns the fingerprint of a host key.
     *
     * @param hostKey The host key.
     * @return Its fingerprint, with the same expiry.
     */
    public static HostKeyFingerprint of(HostKey hostKey)
    {
        return new HostKeyFingerprint(hostKey.key().fingerprint(), hostKey.expires());
    }

    /**
     * Parses the DNS form, {@code <base64url(fingerprint)>/<expires>} or {@code <base64url(fingerprint)>} (never expires).
     *
     * @param value The value.
     * @return The fingerprint.
     * @throws SocialboxException If the value is malformed.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static HostKeyFingerprint parse(String value)
    {
        try
        {
            int separator = value.lastIndexOf('/');
            if(separator < 0)
            {
                return new HostKeyFingerprint(Base64Url.decode(value.trim()), 0);
            }

            return new HostKeyFingerprint(Base64Url.decode(value.substring(0, separator).trim()), Long.parseLong(value.substring(separator + 1).trim()));
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed host key fingerprint", e);
        }
    }

    /**
     * Returns whether this is the fingerprint of a key.
     *
     * @param key The key.
     * @return True if the fingerprints are equal.
     */
    public boolean matches(TypedKey key)
    {
        return key != null && MessageDigest.isEqual(this.fingerprint, key.fingerprint());
    }

    /**
     * Returns whether the key has expired.
     *
     * @param nowMillis The current time in milliseconds.
     * @return True if expired.
     */
    public boolean isExpired(long nowMillis)
    {
        return this.expires != 0 && this.expires * 1000L <= nowMillis;
    }

    @Override
    public byte[] fingerprint()
    {
        return this.fingerprint.clone();
    }

    @JsonValue
    @Override
    public String toString()
    {
        return Base64Url.encode(this.fingerprint) + "/" + this.expires;
    }

    @Override
    public boolean equals(Object other)
    {
        return other instanceof HostKeyFingerprint(byte[] otherFingerprint, long otherExpires) && this.expires == otherExpires &&
                Arrays.equals(this.fingerprint, otherFingerprint);
    }

    @Override
    public int hashCode()
    {
        return 31 * Arrays.hashCode(this.fingerprint) + Long.hashCode(this.expires);
    }
}
