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

package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

public class VerificationException extends RuntimeException
{
    /**
     * Why a check failed.
     */
    public enum Reason
    {
        /**
         * A peer presented an account key other than the one pinned for them ({@link #getPeer()},
         * {@link #getPresentedKey()}).
         */
        KEY_CHANGED,

        /**
         * Another account holds a known address now: its log has another account id, so the account seen there before
         * was deleted rather than moved ({@link #getPeer()}, {@link #getPresentedKey()}).
         */
        ACCOUNT_REPLACED,

        /**
         * A server showed an account log that does not extend the one seen before.
         */
        LOG_FORKED,

        /**
         * An account log does not replay: an entry is unsigned, out of order, or not allowed.
         */
        LOG_INVALID,

        /**
         * A domain's transparency log does not commit to the account log it showed, or a signed head of it is not
         * consistent with one seen before. Either proves the domain showed different views.
         */
        TRANSPARENCY,

        /**
         * A space's log (board, chat) does not replay under the space's rules.
         */
        SPACE_LOG_INVALID,

        /**
         * A signature does not verify, or the signer is not who it claims.
         */
        BAD_SIGNATURE,

        /**
         * A session's standing is not vouched for by its account.
         */
        STANDING_INVALID,

        /**
         * Data does not match its recorded hash or MAC (synced records, files, archives).
         */
        INTEGRITY,

        /**
         * This device was left out of the account's newest keys.
         */
        SESSION_EXCLUDED,

        /**
         * This session published a key this device never made, so somebody else continues a copy of its session file. End the
         * session from another device, or with the account key, and sign in again.
         */
        SESSION_COPIED,

        /**
         * Mail another device of the account kept is missing here, and this device's server neither serves it nor shows its
         * deletion
         */
        INBOX_WITHHELD,

        /**
         * Direct chat events another device of the account received are missing here, and this device's server did not serve
         * them.
         */
        CHATS_WITHHELD,

        /**
         * A domain's DNS record does not match the server reached.
         */
        DNS_MISMATCH,

        /**
         * A domain that this side knows publishes new host keys, in DNS and in its signed information, that no key it knew before
         * endorses ({@link #getDomain()}, {@link #getPreviousKeys()}, {@link #getPresentedKeys()}). Its server started over, or
         * someone took the domain over. Only the user can tell, and nothing is sent there until they accept the new keys.
         */
        HOST_KEY_CHANGED,

        /**
         * Content is not what its sender signed (a message, an invitation, a file reference).
         */
        NOT_GENUINE
    }

    private final Reason reason;
    private final PeerAddress peer;
    private final TypedKey presentedKey;
    private final String domain;
    private final List<HostKeyFingerprint> previousKeys;
    private final List<HostKeyFingerprint> presentedKeys;

    /**
     * Creates the exception.
     *
     * @param reason Why the check failed.
     * @param message A description.
     */
    public VerificationException(Reason reason, String message)
    {
        this(reason, message, null, null, null, List.of(), List.of(), null);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param reason Why the check failed.
     * @param message A description.
     * @param cause The cause.
     */
    public VerificationException(Reason reason, String message, Throwable cause)
    {
        this(reason, message, null, null, null, List.of(), List.of(), cause);
    }

    private VerificationException(Reason reason, String message, PeerAddress peer, TypedKey presentedKey, String domain, List<HostKeyFingerprint> previousKeys,
                                  List<HostKeyFingerprint> presentedKeys, Throwable cause)
    {
        super(message, cause);
        this.reason = reason;
        this.peer = peer;
        this.presentedKey = presentedKey;
        this.domain = domain;
        this.previousKeys = List.copyOf(previousKeys);
        this.presentedKeys = List.copyOf(presentedKeys);
    }

    /**
     * A peer presented an account key other than the one pinned for them.
     *
     * @param peer The peer.
     * @param presentedKey The key presented.
     * @return The exception.
     */
    public static VerificationException keyChanged(PeerAddress peer, TypedKey presentedKey)
    {
        return new VerificationException(Reason.KEY_CHANGED, "The account key of " + peer + " changed", peer, presentedKey, null, List.of(), List.of(), null);
    }

    /**
     * Another account holds an address whose account this side pinned.
     *
     * @param peer The address.
     * @param presentedKey The new account's key.
     * @return The exception.
     */
    public static VerificationException accountReplaced(PeerAddress peer, TypedKey presentedKey)
    {
        return new VerificationException(Reason.ACCOUNT_REPLACED, peer + " belongs to another account now", peer, presentedKey, null, List.of(), List.of(), null);
    }

    /**
     * A known domain publishes host keys that none of its known keys endorses.
     *
     * @param domain The domain.
     * @param previousKeys The keys pinned for it.
     * @param presentedKeys The keys it publishes now, which are what the user accepts or refuses.
     * @return The exception.
     */
    public static VerificationException hostKeyChanged(String domain, List<HostKeyFingerprint> previousKeys, List<HostKeyFingerprint> presentedKeys)
    {
        return new VerificationException(Reason.HOST_KEY_CHANGED, "The host keys of " + domain + " changed without an endorsement by a known key",
                null, null, domain, previousKeys, presentedKeys, null);
    }

    /**
     * Returns why the check failed.
     *
     * @return The reason.
     */
    public Reason getReason()
    {
        return this.reason;
    }

    /**
     * Returns whether the check failed for a reason.
     *
     * @param reason The reason.
     * @return True if it did.
     */
    public boolean is(Reason reason)
    {
        return this.reason == reason;
    }

    /**
     * Returns the peer whose key changed.
     *
     * @return The peer, or null.
     */
    public PeerAddress getPeer()
    {
        return this.peer;
    }

    /**
     * Returns the key the peer presented.
     *
     * @return The key, or null.
     */
    public TypedKey getPresentedKey()
    {
        return this.presentedKey;
    }

    /**
     * Returns the domain whose host keys changed.
     *
     * @return The domain, or null.
     */
    public String getDomain()
    {
        return this.domain;
    }

    /**
     * Returns the host keys known for the domain before.
     *
     * @return Their fingerprints, empty unless the host keys changed.
     */
    public List<HostKeyFingerprint> getPreviousKeys()
    {
        return this.previousKeys;
    }

    /**
     * Returns the host keys the domain publishes now.
     *
     * @return Their fingerprints, empty unless the host keys changed.
     */
    public List<HostKeyFingerprint> getPresentedKeys()
    {
        return this.presentedKeys;
    }
}
