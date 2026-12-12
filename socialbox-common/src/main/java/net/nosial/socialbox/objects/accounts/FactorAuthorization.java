package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The account key's approval of one change to a second factor (setting, updating or deleting a password or one-time
 * password) after registration. Second factors guard new sessions, and only the account key adds sessions, so only it
 * may change them: a stolen session file cannot add a factor its owner does not know. It names the account, the
 * method and the session that sends it, so it is good for nothing else.
 *
 * @param address The account.
 * @param method The method it approves, such as {@code settingsSetPassword}.
 * @param session The session that sends it.
 * @param time When it was made (ms).
 * @param signer The account key.
 * @param signature The signature.
 */
public record FactorAuthorization(PeerAddress address, String method, UUID session, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates and signs an approval.
     *
     * @param address The account.
     * @param method The method it approves.
     * @param session The session that sends it.
     * @param accountKeyPair The account key pair.
     * @return The approval.
     */
    public static FactorAuthorization create(PeerAddress address, StandardMethod method, UUID session, SigningKeyPair accountKeyPair)
    {
        long now = System.currentTimeMillis();
        FactorAuthorization unsigned = new FactorAuthorization(address, method.getName(), session, now, accountKeyPair.publicKey(), new byte[0]);
        return new FactorAuthorization(address, method.getName(), session, now, accountKeyPair.publicKey(), accountKeyPair.sign(unsigned.tbs()));
    }

    /**
     * Returns whether it approves a method for an account's session and was signed by the account key within a window.
     *
     * @param address The account.
     * @param method The method.
     * @param session The session.
     * @param accountKey The account's current key.
     * @param now The current time (ms).
     * @param window How far its time may be from now (ms).
     * @return True if it approves exactly this.
     */
    public boolean approves(PeerAddress address, StandardMethod method, UUID session, TypedKey accountKey, long now, long window)
    {
        return address.equals(this.address) && method.getName().equals(this.method) && session.equals(this.session) && accountKey.equals(this.signer) &&
                Math.abs(now - this.time) <= window && this.verifySignature();
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.FACTOR_CHANGE)
                .str(this.address)
                .str(this.method)
                .uuid(this.session)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.address != null && this.method != null && this.session != null && this.signer != null;
    }
}
