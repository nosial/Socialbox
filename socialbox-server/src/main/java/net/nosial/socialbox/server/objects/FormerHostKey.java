package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

/**
 * A host key this domain signed with before.
 *
 * @param keyPair The key pair.
 * @param replaced When it was replaced, in seconds since the epoch.
 */
public record FormerHostKey(SigningKeyPair keyPair, long replaced)
{
    /**
     * Parses a former key as the configuration writes it.
     *
     * @param value The private key and when it was replaced, e.g. "ml-dsa-65:abc/1798761600".
     * @return The key.
     * @throws CryptographyException If the key is invalid or the time is missing.
     */
    public static FormerHostKey parse(String value)
    {
        int separator = value.lastIndexOf('/');
        try
        {
            long replaced = separator < 0 ? 0 : Long.parseLong(value.substring(separator + 1).trim());
            if(replaced <= 0 || replaced * 1000L > System.currentTimeMillis())
            {
                throw new CryptographyException("A former host key needs the time it was replaced");
            }

            return new FormerHostKey(SigningKeyPair.fromPrivateString(value.substring(0, separator).trim()), replaced);
        }
        catch(NumberFormatException e)
        {
            throw new CryptographyException("Invalid time of a former host key", e);
        }
    }
}
