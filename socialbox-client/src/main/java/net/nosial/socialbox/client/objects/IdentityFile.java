/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.files.AuthKeyFile;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.server.HostKey;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * The account key file (the identity file of the protocol), which is the one thing that proves an account is its
 * owner's. It holds the address and the account key, which signs the account log (adding and revoking sessions) and
 * from which the account kex key is derived (the key the root secrets are sealed to for this file). It is created on
 * the owner's device and never leaves the owner's hands; servers and peers only ever see its public half and what it
 * signed. A new device signs in only with it.
 * <p>
 * An exported file is self-contained. Besides the key it carries the domain's algorithms and host keys, and the account
 * log head at export, which the device then requires the server's log to extend. With these a fresh device checks its
 * first contact with the home server instead of trusting it. It never holds passwords, one-time password secrets,
 * session keys or root secrets. Rotating the account key produces a new file; copies of the old one stop working.
 *
 * @param address The account address.
 * @param accountKeyPair The account key pair.
 * @param created When the account was created, in milliseconds.
 * @param rotated When this key replaced the previous one (ms), 0 if it is the account's first key.
 * @param crypto The home domain's algorithms when exported, null if unknown.
 * @param hostKeys The home domain's host keys when exported, empty if unknown.
 * @param logHead The account log head when exported, null if unknown.
 * @param origin The address the account was created with, which its key derivations bind; the address when it never moved.
 */
public record IdentityFile(PeerAddress address, SigningKeyPair accountKeyPair, long created, long rotated, CryptographyParameters crypto, List<HostKey> hostKeys,
                           AccountLogHead logHead, PeerAddress origin)
{
    public static final String EXTENSION = SocialboxFileFormat.AUTHKEY_EXTENSION;

    /**
     * Normalizes the host keys.
     */
    public IdentityFile
    {
        hostKeys = hostKeys == null ? List.of() : List.copyOf(hostKeys);
        origin = origin == null ? address : origin;
    }

    /**
     * Creates the identity of an account that never moved.
     */
    public IdentityFile(PeerAddress address, SigningKeyPair accountKeyPair, long created, long rotated, CryptographyParameters crypto, List<HostKey> hostKeys,
                        AccountLogHead logHead)
    {
        this(address, accountKeyPair, created, rotated, crypto, hostKeys, logHead, null);
    }

    /**
     * Returns the identity after the account moved to another address. The origin stays.
     *
     * @param newAddress The new address.
     * @return The copy.
     */
    public IdentityFile movedTo(PeerAddress newAddress)
    {
        return new IdentityFile(newAddress, this.accountKeyPair, this.created, this.rotated, null, List.of(), null, this.origin);
    }

    /**
     * Creates an identity without exported verification data.
     *
     * @param address The account address.
     * @param accountKeyPair The account key pair.
     * @param created When the account was created, in milliseconds.
     */
    public IdentityFile(PeerAddress address, SigningKeyPair accountKeyPair, long created)
    {
        this(address, accountKeyPair, created, 0, null, null, null);
    }


    /**
     * Creates a new identity with a fresh account key.
     *
     * @param address The address to register.
     * @return The identity.
     */
    public static IdentityFile generate(PeerAddress address)
    {
        return new IdentityFile(address, SigningKeyPair.generate(), System.currentTimeMillis());
    }

    /**
     * Imports an exported identity.
     *
     * @param bytes The file bytes.
     * @param passphrase The passphrase if the file is protected.
     * @return The identity.
     */
    public static IdentityFile fromBytes(byte[] bytes, String passphrase)
    {
        return fromData(AuthKeyFile.decode(bytes, AuthKeyFile.ACCOUNT, Data.class, passphrase));
    }

    /**
     * Loads an identity file.
     *
     * @param path The path.
     * @param passphrase The passphrase if the file is protected.
     * @return The identity.
     * @throws IOException If reading fails.
     */
    public static IdentityFile load(Path path, String passphrase) throws IOException
    {
        return fromData(AuthKeyFile.load(path, AuthKeyFile.ACCOUNT, Data.class, passphrase));
    }

    /**
     * Returns a copy carrying what a fresh device needs to verify its first contact, which is the domain's algorithms
     * and host keys and the account log head, as this (connected, verified) client knows them. Export this copy.
     *
     * @param crypto The home domain's algorithms.
     * @param hostKeys The home domain's host keys.
     * @param logHead The account log head.
     * @return The copy.
     */
    public IdentityFile withVerification(CryptographyParameters crypto, List<HostKey> hostKeys, AccountLogHead logHead)
    {
        return new IdentityFile(this.address, this.accountKeyPair, this.created, this.rotated, crypto, hostKeys, logHead, this.origin);
    }

    /**
     * Creates the identity that replaces this one, a fresh account key for the same account. It takes effect once
     * {@link #rotateAccountKey(AccountState, IdentityFile)} is appended to the account log (with a new generation).
     *
     * @return The next identity.
     */
    public IdentityFile next()
    {
        return new IdentityFile(this.address, SigningKeyPair.generate(), this.created, System.currentTimeMillis(), this.crypto, this.hostKeys, null, this.origin);
    }

    /**
     * Signs an entry, with this (current) account key, that replaces the account key with the next identity's.
     *
     * @param head The account log so far.
     * @param next The next identity.
     * @return The signed entry.
     */
    public AccountLogEntry rotateAccountKey(AccountState head, IdentityFile next)
    {
        return AccountLogEntry.create(head, this.address, AccountLogEntryType.ACCOUNT_KEY_ROTATE, next.accountKeyPair().publicKey(), next.accountKexKeyPair().publicKey(), null, this.accountKeyPair);
    }

    /**
     * Creates the first entry of the account's log, which sets the account key. Sent in the hello so a new account can
     * be registered; for a moved account it names the origin, which asks the server to take the account in.
     *
     * @return The signed entry.
     */
    public AccountLogEntry genesis()
    {
        return AccountLogEntry.genesis(this.origin, this.accountKeyPair, this.accountKexKeyPair().publicKey());
    }

    /**
     * Signs an entry that adds a session to the account log.
     *
     * @param head The account log so far.
     * @param session The session's keys.
     * @return The signed entry.
     */
    public AccountLogEntry addSession(AccountState head, SessionIdentity session)
    {
        return this.addSession(head, session.signingKeyPair().publicKey(), session.kexKeyPair().publicKey());
    }

    /**
     * Signs an entry that adds a session of another install to the account log.
     *
     * @param head The account log so far.
     * @param sessionKey The session's signing key.
     * @param kexKey The session's key exchange key.
     * @return The signed entry.
     */
    public AccountLogEntry addSession(AccountState head, TypedKey sessionKey, TypedKey kexKey)
    {
        return AccountLogEntry.create(head, this.address, AccountLogEntryType.SESSION_ADD, sessionKey, kexKey, null, this.accountKeyPair);
    }

    /**
     * Signs an entry that revokes one of the account's sessions.
     *
     * @param head The account log so far.
     * @param sessionKey The signing key of the session to revoke.
     * @param blocksHead The account's block list head now, null if empty.
     * @param revocationsHead The account's grant revocation list head now, null if empty.
     * @return The signed entry.
     */
    public AccountLogEntry revokeSession(AccountState head, TypedKey sessionKey, RelationshipHead blocksHead, RelationshipHead revocationsHead)
    {
        return this.revokeSession(head, sessionKey, blocksHead, revocationsHead, false, List.of());
    }

    /**
     * Signs an entry that revokes one of the account's sessions, saying whether the session was taken. A retired
     * session's signatures still count when dated before the revocation, and a compromised one's count only where devices
     * stored them before, or in the space logs the entry vouches for.
     *
     * @param head The account log so far.
     * @param sessionKey The signing key of the session to revoke.
     * @param blocksHead The account's block list head now, null if empty.
     * @param revocationsHead The account's grant revocation list head now, null if empty.
     * @param compromised Whether the user believes the session was taken.
     * @param spaceHeads The space log heads the entry vouches for, only for a compromised session.
     * @return The signed entry.
     */
    public AccountLogEntry revokeSession(AccountState head, TypedKey sessionKey, RelationshipHead blocksHead, RelationshipHead revocationsHead,
                                         boolean compromised, List<byte[]> spaceHeads)
    {
        return compromised ? AccountLogEntry.revokeCompromised(head, this.address, sessionKey, blocksHead, revocationsHead, spaceHeads, this.accountKeyPair) :
                AccountLogEntry.create(head, this.address, AccountLogEntryType.SESSION_REVOKE, sessionKey, null, null, blocksHead, revocationsHead, 0, this.accountKeyPair);
    }

    /**
     * Returns the account kex key pair, derived from the account key. Key boxes for the identity file are sealed to
     * it, so the identity file never stores a root secret.
     *
     * @return The key pair.
     */
    public KeyExchangeKeyPair accountKexKeyPair()
    {
        return SyncCryptography.accountKexKeyPair(this.origin, this.accountKeyPair);
    }

    /**
     * Exports the identity.
     *
     * @param passphrase An optional passphrase that encrypts the file.
     * @return The file bytes.
     */
    public byte[] export(String passphrase)
    {
        return AuthKeyFile.encode(AuthKeyFile.ACCOUNT, this.toData(), passphrase);
    }

    /**
     * Saves the identity to a file.
     *
     * @param path The path.
     * @param passphrase An optional passphrase that encrypts the file.
     * @throws IOException If writing fails.
     */
    public void save(Path path, String passphrase) throws IOException
    {
        AuthKeyFile.save(path, AuthKeyFile.ACCOUNT, this.toData(), passphrase);
    }

    /**
     * Returns the identity's serialized form.
     *
     * @return The data.
     */
    private Data toData()
    {
        return new Data(this.address, this.accountKeyPair.toPrivateString(), this.created, this.rotated, this.crypto, this.hostKeys, this.logHead, this.origin);
    }

    /**
     * Builds an identity from its serialized form.
     *
     * @param data The serialized form.
     * @return The identity.
     */
    private static IdentityFile fromData(Data data)
    {
        return new IdentityFile(data.address(), SigningKeyPair.fromPrivateString(data.accountKey()), data.created(), data.rotated(), data.crypto(), data.hostKeys(), data.logHead(),
                data.origin());
    }

    /**
     * The serialized form of an identity.
     *
     * @param address The address.
     * @param accountKey The account private key string.
     * @param created The creation time.
     * @param rotated When the key replaced the previous one, 0 if never.
     * @param crypto The home domain's algorithms, may be null.
     * @param hostKeys The home domain's host keys, may be null.
     * @param logHead The account log head when exported, may be null.
     * @param origin The address the account was created with, null when it never moved.
     */
    public record Data(PeerAddress address, String accountKey, long created, long rotated, CryptographyParameters crypto, List<HostKey> hostKeys, AccountLogHead logHead,
                       PeerAddress origin)
    {
    }
}
