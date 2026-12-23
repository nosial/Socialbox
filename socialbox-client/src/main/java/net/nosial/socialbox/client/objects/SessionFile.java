package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.files.AuthKeyFile;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An exported session. It holds everything a client needs to continue a session after a restart or a dropped connection
 * without signing in again, for as long as the server still accepts the session. It holds the session's own keys and
 * channel keys but never the account key, so a leaked session file cannot add or revoke sessions. It holds the root
 * secrets only if it was exported with them; otherwise the restored session fetches its own key box, which works for as
 * long as the session is included in the account's newest generation. It always holds the archive keys derived so far
 * (they open only the account's local archives, never its sync data or mail), so a restored session opens its local
 * history before, and without, reaching the server.
 * <p>
 * Only one client may use a session file at a time; two clients continuing the same session would reuse sequence
 * numbers and have their requests rejected as replays.
 *
 * @param address The address the session acts as, null when anonymous.
 * @param domain The server domain.
 * @param transport The transport the session used.
 * @param sessionUuid The session identifier.
 * @param clientToServerKey The client to server session key.
 * @param serverToClientKey The server to client session key.
 * @param seq The last sequence number the client used.
 * @param identityKey The session's signing private key string (or a server's host key), null when anonymous.
 * @param encryptionKey The session's key exchange private key string, null for anonymous and host sessions.
 * @param rootSecrets The root secrets of every generation, oldest first, null if not exported.
 * @param syncHeads The newest head the session saw of each sync collection, so a rolled back collection is noticed.
 * @param logHead The newest head of the account's own log the session saw, so a rolled back log is noticed.
 * @param clientName The client name.
 * @param clientVersion The client version.
 * @param archiveKeys The archive keys of the generations the session knew, oldest first (null where unknown); null if
 *                    not exported.
 * @param origin The address the account was created with, which its key derivations bind; null when it never moved.
 * @param clientKeyEpoch The epoch the client to server key belongs to.
 * @param serverKeyEpoch The epoch the server to client key belongs to.
 * @param boxKeys The private key strings of the newer keys the account's other sessions seal this session's key boxes to, oldest
 *                first. {@code encryptionKey} is the oldest one the session still needs.
 * @param vaults The vault secrets by generation, null if exported without root secrets.
 */
public record SessionFile(PeerAddress address, String domain, TransportType transport, UUID sessionUuid, byte[] clientToServerKey,
                          byte[] serverToClientKey, long seq, String identityKey, String encryptionKey,
                          List<byte[]> rootSecrets, Map<String, Long> syncHeads, AccountLogHead logHead, String clientName,
                          String clientVersion, List<byte[]> archiveKeys, PeerAddress origin, long clientKeyEpoch, long serverKeyEpoch,
                          List<String> boxKeys, Map<Long, byte[]> vaults)
{
    /**
     * Creates the session file of an account that never moved, with the keys the session started with.
     */
    public SessionFile(PeerAddress address, String domain, TransportType transport, UUID sessionUuid, byte[] clientToServerKey,
                       byte[] serverToClientKey, long seq, String identityKey, String encryptionKey,
                       List<byte[]> rootSecrets, Map<String, Long> syncHeads, AccountLogHead logHead, String clientName,
                       String clientVersion, List<byte[]> archiveKeys)
    {
        this(address, domain, transport, sessionUuid, clientToServerKey, serverToClientKey, seq, identityKey, encryptionKey, rootSecrets, syncHeads,
                logHead, clientName, clientVersion, archiveKeys, null, 0, 0, null, null);
    }

    /**
     * Returns this session file without its archive keys.
     *
     * @return The copy.
     */
    public SessionFile withoutArchiveKeys()
    {
        return new SessionFile(this.address, this.domain, this.transport, this.sessionUuid, this.clientToServerKey, this.serverToClientKey,
                this.seq, this.identityKey, this.encryptionKey, this.rootSecrets, this.syncHeads, this.logHead, this.clientName,
                this.clientVersion, null, this.origin, this.clientKeyEpoch, this.serverKeyEpoch, this.boxKeys, this.vaults);
    }

    /**
     * Imports an exported session.
     *
     * @param bytes The file bytes.
     * @param passphrase The passphrase if the file is protected.
     * @return The session file.
     */
    public static SessionFile fromBytes(byte[] bytes, String passphrase)
    {
        return AuthKeyFile.decode(bytes, AuthKeyFile.SESSION, SessionFile.class, passphrase);
    }

    /**
     * Loads a session file.
     *
     * @param path The path.
     * @param passphrase The passphrase if the file is protected.
     * @return The session file.
     * @throws IOException If reading fails.
     */
    public static SessionFile load(Path path, String passphrase) throws IOException
    {
        return AuthKeyFile.load(path, AuthKeyFile.SESSION, SessionFile.class, passphrase);
    }

    /**
     * Exports the session.
     *
     * @param passphrase An optional passphrase that encrypts the file.
     * @return The file bytes.
     */
    public byte[] export(String passphrase)
    {
        return AuthKeyFile.encode(AuthKeyFile.SESSION, this, passphrase);
    }

    /**
     * Saves the session to a file.
     *
     * @param path The path.
     * @param passphrase An optional passphrase that encrypts the file.
     * @throws IOException If writing fails.
     */
    public void save(Path path, String passphrase) throws IOException
    {
        AuthKeyFile.save(path, AuthKeyFile.SESSION, this, passphrase);
    }
}
