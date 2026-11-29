package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A local check that refused what a server or a peer presented: something is not genuine, or not what was seen
 * before. These are the failures the protocol exists to catch, raised on the side that checks (usually the client),
 * never sent over the wire. A server that meets one on a client's input answers that call with a standard error.
 */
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
         * A server showed an account log that does not extend the one seen before.
         */
        LOG_FORKED,

        /**
         * An account log does not replay: an entry is unsigned, out of order, or not allowed.
         */
        LOG_INVALID,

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
         * A domain's DNS record does not match the server reached.
         */
        DNS_MISMATCH,

        /**
         * Content is not what its sender signed (a message, an invitation, a file reference).
         */
        NOT_GENUINE
    }

    private final Reason reason;
    private final PeerAddress peer;
    private final TypedKey presentedKey;

    /**
     * Creates the exception.
     *
     * @param reason Why the check failed.
     * @param message A description.
     */
    public VerificationException(Reason reason, String message)
    {
        this(reason, message, null, null, null);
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
        this(reason, message, null, null, cause);
    }

    private VerificationException(Reason reason, String message, PeerAddress peer, TypedKey presentedKey, Throwable cause)
    {
        super(message, cause);
        this.reason = reason;
        this.peer = peer;
        this.presentedKey = presentedKey;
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
        return new VerificationException(Reason.KEY_CHANGED, "The account key of " + peer + " changed", peer, presentedKey, null);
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
}
