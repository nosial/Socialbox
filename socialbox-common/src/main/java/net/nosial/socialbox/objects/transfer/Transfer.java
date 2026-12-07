package net.nosial.socialbox.objects.transfer;

import net.nosial.socialbox.enums.files.TransferMode;

/**
 * A data plane transfer (section 6.7). It is a ticket an RPC method issues, with which the session moves chunks over
 * {@code GET /data} or {@code PUT /data} on the same host, whichever transport its RPC uses. The ticket is a bearer
 * capability bound to the session, the resource and the mode; the server keeps only its hash and re-checks the session
 * and its access on every chunk. Chunks are sealed end to end, so the data plane adds no encryption of its own.
 *
 * @param ticket The 32 byte ticket, sent as {@code Socialbox-Ticket} (base64url).
 * @param mode What the ticket allows.
 * @param expires When the ticket expires (ms). A new one is asked for with the method that issued it.
 */
public record Transfer(byte[] ticket, TransferMode mode, long expires)
{
    /**
     * The length of a ticket.
     */
    public static final int TICKET_LENGTH = 32;
}
