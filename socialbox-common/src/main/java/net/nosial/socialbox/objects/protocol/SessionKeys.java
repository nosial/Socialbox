package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

public record SessionKeys(byte[] clientToServer, byte[] serverToClient)
{
    /**
     * Derives the session keys.
     *
     * @param transcript The transcript hash.
     * @param sharedSecret The ephemeral key agreement result.
     * @return The session keys.
     */
    public static SessionKeys derive(byte[] transcript, byte[] sharedSecret)
    {
        byte[] prk = Cryptography.hkdfExtract(transcript, sharedSecret);
        return new SessionKeys(
                Cryptography.hkdfExpand(prk, LpWriter.label(DomainLabel.SESSION_CLIENT_TO_SERVER).toByteArray(), Cryptography.KEY_LENGTH),
                Cryptography.hkdfExpand(prk, LpWriter.label(DomainLabel.SESSION_SERVER_TO_CLIENT).toByteArray(), Cryptography.KEY_LENGTH));
    }
}
