package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * The first message of the handshake. It does not say who is calling, which only the server learns, from the
 * {@link ClientFinish}.
 *
 * @param version The protocol version.
 * @param crypto The algorithms the client uses, which must equal the server's.
 * @param ephemeralKey The client's ephemeral key exchange key.
 * @param serverDomain The domain the client believes it is talking to.
 */
public record ClientHello(String version, CryptographyParameters crypto, TypedKey ephemeralKey, String serverDomain)
{
}
