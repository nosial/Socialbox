package net.nosial.socialbox.objects.proxy;

/**
 * A ticket to tunnel requests to another Socialbox server through the home server (proxy). It is a bearer
 * capability bound to the session it was issued to and to one target domain; servers keep only its hash.
 *
 * @param ticket 32 random bytes.
 * @param domain The target domain.
 * @param expires When it stops working (ms).
 */
public record ProxyTicket(byte[] ticket, String domain, long expires)
{
}
