package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.enums.files.TransferMode;

import java.util.UUID;

/**
 * A stored data plane ticket.
 *
 * @param id The ticket's identifier.
 * @param sealed The ticket, encrypted under the server's internal key. Requests prove it, so its hash would not be enough.
 * @param target The transfer target's name.
 * @param resource The resource of the target.
 * @param sessionUuid The session the ticket was issued to.
 * @param mode What the ticket allows.
 * @param expires When it expires (ms).
 */
public record TransferTicket(byte[] id, byte[] sealed, String target, String resource, UUID sessionUuid, TransferMode mode, long expires)
{

    /**
     * Returns whether the ticket has expired.
     *
     * @param now The current time (ms).
     * @return True if expired.
     */
    public boolean isExpired(long now)
    {
        return now >= this.expires;
    }
}
