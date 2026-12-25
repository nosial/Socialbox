package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.SessionKeys;

import java.net.InetAddress;
import java.util.UUID;

/**
 * A handshake waiting for the client's finish. Pending handshakes only live in memory; nothing is stored before the
 * client proved possession of its identity key.
 *
 * @param sessionUuid The session identifier.
 * @param transcript The transcript hash.
 * @param keys The derived session keys.
 * @param remote The client's network address, null if unknown.
 * @param finish Who the client is, null until its finish was opened.
 */
public record PendingHandshake(UUID sessionUuid, byte[] transcript, SessionKeys keys, InetAddress remote, ClientFinish finish)
{
    /**
     * Returns this handshake with the client's finish.
     *
     * @param finish The finish.
     * @return The handshake.
     */
    public PendingHandshake finished(ClientFinish finish)
    {
        return new PendingHandshake(this.sessionUuid, this.transcript, this.keys, this.remote, finish);
    }
}
