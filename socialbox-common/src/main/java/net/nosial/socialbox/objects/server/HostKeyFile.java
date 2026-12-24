package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.files.AuthKeyFile;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

import java.io.IOException;
import java.nio.file.Path;

/**
 * A server's key file, which its operator signs in with as {@code host@domain}. It holds the server's host private key
 * itself, so whoever has the file can act as the server anywhere.
 *
 * @param address The server, {@code host@domain}.
 * @param hostKey The host private key, as the server's configuration holds it.
 * @param created When the file was made (ms).
 */
public record HostKeyFile(PeerAddress address, String hostKey, long created)
{
    /**
     * Creates the key file of a server.
     *
     * @param domain The server's domain.
     * @param hostKeyPair Its host key pair.
     * @return The key file.
     */
    public static HostKeyFile of(String domain, SigningKeyPair hostKeyPair)
    {
        return new HostKeyFile(PeerAddress.host(domain), hostKeyPair.toPrivateString(), System.currentTimeMillis());
    }

    /**
     * Loads a key file.
     *
     * @param path The path.
     * @param password The password, null for a file in the clear.
     * @return The key file.
     * @throws IOException If reading fails.
     */
    public static HostKeyFile load(Path path, String password) throws IOException
    {
        return AuthKeyFile.load(path, AuthKeyFile.HOST, HostKeyFile.class, password);
    }

    /**
     * Saves the key file, readable only by its owner where the file system allows.
     *
     * @param path The path.
     * @param password The password, null to keep it in the clear.
     * @throws IOException If writing fails.
     */
    public void save(Path path, String password) throws IOException
    {
        AuthKeyFile.save(path, AuthKeyFile.HOST, this, password);
    }

    /**
     * Returns the host key pair, to connect with.
     *
     * @return The key pair.
     */
    public SigningKeyPair hostKeyPair()
    {
        return SigningKeyPair.fromPrivateString(this.hostKey);
    }
}
