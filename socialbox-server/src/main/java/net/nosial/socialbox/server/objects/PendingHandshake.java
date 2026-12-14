package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SessionKeys;

import java.net.InetAddress;
import java.util.UUID;

/**
 * A handshake waiting for the client's finish. Pending handshakes only live in memory; nothing is stored before the
 * client proved possession of its identity key.
 *
 * @param sessionUuid The session identifier.
 * @param hello The client hello.
 * @param transcript The transcript hash.
 * @param keys The derived session keys.
 * @param created When the hello was answered, in milliseconds.
 */
public record PendingHandshake(UUID sessionUuid, ClientHello hello, byte[] transcript, SessionKeys keys, long created, InetAddress remote)
{
}
