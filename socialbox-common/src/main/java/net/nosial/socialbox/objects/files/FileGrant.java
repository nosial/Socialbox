package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A peer's access to download a file, given by the file's owner.
 *
 * @param grantee The peer, local or of another domain.
 * @param created When the grant was made (ms).
 * @param expires When it ends (ms), 0 for never.
 */
public record FileGrant(PeerAddress grantee, long created, long expires)
{
}
