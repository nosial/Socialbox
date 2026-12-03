package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The server's answer to a client hello.
 *
 * @param version The protocol version.
 * @param sessionUuid The session identifier.
 * @param encapsulation The key encapsulation to the client's ephemeral key, whose secret keys the session.
 * @param hostKey The host key that signs the transcript.
 * @param signature The host key's signature over the transcript.
 */
public record ServerHello(String version, UUID sessionUuid, byte[] encapsulation, TypedKey hostKey, byte[] signature)
{
}
