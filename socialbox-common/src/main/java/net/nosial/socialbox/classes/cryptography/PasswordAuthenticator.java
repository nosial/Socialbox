package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import java.util.UUID;

public final class PasswordAuthenticator
{
    private static final int SALT_LENGTH = 16;

    /**
     * Derives the key that goes into every password of an account, from its account key.
     *
     * @param origin The address the account was created with.
     * @param accountKeyPair The account key pair.
     * @return The 32 byte password key.
     */
    public static byte[] passwordKey(PeerAddress origin, SigningKeyPair accountKeyPair)
    {
        return Cryptography.deriveKey(DomainLabel.PASSWORD_KEY, new LpWriter().str(origin).toByteArray(), accountKeyPair.seed());
    }

    /**
     * Derives the signing key of a password at one server.
     *
     * @param origin The address the account was created with.
     * @param passwordKey The account's password key.
     * @param domain The domain of the server.
     * @param password The password.
     * @return The key pair.
     */
    public static SigningKeyPair derive(PeerAddress origin, byte[] passwordKey, String domain, String password)
    {
        return Cryptography.signingKeyPairFromSeed(seed(origin, passwordKey, domain, password));
    }

    /**
     * Generates a seed for deriving a signing key of a password for a specific server.
     *
     * @param origin The address the account was created with.
     * @param passwordKey The account's password key.
     * @param domain The domain of the server.
     * @param password The password.
     * @return The seed as a byte array.
     */
    static byte[] seed(PeerAddress origin, byte[] passwordKey, String domain, String password)
    {
        byte[] salt = Arrays.copyOf(Cryptography.hash(LpWriter.label(DomainLabel.PASSWORD).str(origin).toByteArray()), SALT_LENGTH);
        byte[] stretched = Cryptography.fileKey(password, salt);
        return Cryptography.hmac(passwordKey, LpWriter.label(DomainLabel.PASSWORD).str(domain).lp(stretched).toByteArray());
    }

    /**
     * Returns the bytes an answer signs, which hold it to one server, one method and one session.
     *
     * @param domain The domain of the server.
     * @param method The method called.
     * @param session The session that answers.
     * @param sessionKey The session's signing key.
     * @return The bytes.
     */
    public static byte[] tbs(String domain, String method, UUID session, TypedKey sessionKey)
    {
        return LpWriter.label(DomainLabel.PASSWORD_PROOF).str(domain).str(method).uuid(session).key(sessionKey).toByteArray();
    }

    /**
     * Returns the value of a new password an approval of the account key binds.
     *
     * @param key The public key of the password.
     * @return The bytes.
     */
    public static byte[] value(TypedKey key)
    {
        return new LpWriter().key(key).toByteArray();
    }
}
