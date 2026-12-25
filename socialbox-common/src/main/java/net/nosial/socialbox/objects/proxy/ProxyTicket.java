package net.nosial.socialbox.objects.proxy;

import java.util.List;

/**
 * A ticket to tunnel requests to another Socialbox server through the home server (proxy). It is a secret bound to the
 * session it was issued to and to one target domain. Requests prove it and never carry it.
 *
 * @param ticket 32 random bytes.
 * @param domain The target domain.
 * @param expires When it stops working (ms).
 * @param keys The fingerprints of the host keys the home server found in the domain's DNS record.
 */
public record ProxyTicket(byte[] ticket, String domain, long expires, List<byte[]> keys)
{
}
