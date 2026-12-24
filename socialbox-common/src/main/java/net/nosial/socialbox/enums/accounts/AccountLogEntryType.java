package net.nosial.socialbox.enums.accounts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum AccountLogEntryType implements NamedEnumInterface
{
    /**
     * The first entry of every log, signed by the account key. {@code key} is the account key and {@code kex_key} the
     * account kex key, derived from the account key, which key boxes for the identity file are sealed to.
     */
    GENESIS,

    /**
     * Adds a session, signed by the account key. {@code key} is the session's signing key and {@code kex_key} the key
     * its key boxes are sealed to.
     */
    SESSION_ADD,

    /**
     * Revokes the session whose signing key is {@code key}, signed by the account key. Final. Names the account's
     * relationship list heads ({@code blocks_head}, {@code revocations_head}), past which nothing the session signed
     * counts.
     */
    SESSION_REVOKE,

    /**
     * Starts a new root secret generation, signed by the account key or by an active session. {@code key} is the
     * account's encryption key derived from the new root secret, which others seal to, and {@code members} lists the
     * signing keys of the sessions that receive the new root secret.
     */
    GENERATION,

    /**
     * Replaces the account key with {@code key} and the account kex key with {@code kex_key}, signed by the current
     * account key or by the recovery key. The next entry signed by the account key must be signed by the new key.
     */
    ACCOUNT_KEY_ROTATE,

    /**
     * Sets the recovery key to {@code key}, signed by the account key or by the recovery key. The entry at {@code seq} 1 is
     * always one, and none removes the key. The recovery key outranks the account key within the override window.
     */
    RECOVERY_KEY_SET,

    /**
     * Moves the account to {@code address}, on another domain, signed by the account key or by the recovery key. Every
     * later entry carries that address.
     */
    MOVE
}
