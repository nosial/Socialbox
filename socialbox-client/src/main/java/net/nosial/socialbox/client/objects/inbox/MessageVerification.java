package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * Whether a received message is what its sender signed, checked by this client against the sender's account log.
 *
 * @param status The outcome.
 * @param reason Why it is not verified, null when verified.
 * @param signer The session key that signed the stamp, null if none could be read.
 * @param logSeq The seq of the sender's log head it was checked against, -1 if not checked.
 */
public record MessageVerification(Status status, String reason, TypedKey signer, long logSeq)
{
    /**
     * Returns whether the message is verified.
     *
     * @return True if verified.
     */
    public boolean isVerified()
    {
        return this.status == Status.VERIFIED;
    }

    /**
     * The outcome of a verification.
     */
    public enum Status
    {
        /**
         * Signed by a session of the sender and addressed to this account; nothing was altered.
         */
        VERIFIED,

        /**
         * The sender's account log does not extend the pinned one: the sender's keys changed and the user must
         * decide.
         */
        KEY_CHANGED,

        /**
         * This account holds evidence that a server showed it two account logs, or a domain two transparency histories,
         * that cannot both be true. Only signed data this device fetched itself counts, never what a sender claims.
         */
        FORKED,

        /**
         * What the sender says it saw (its witness) disagrees with what this account sees, and nothing proves which side
         * lies. Either the sender or a server in between does, so clients show it against the sender and never blame a
         * server for it
         */
        WITNESS_INVALID,

        /**
         * The sender's log could not be fetched right now; try again later.
         */
        UNAVAILABLE,

        /**
         * Forged, altered, misaddressed or malformed. Clients show it as such, or hide it.
         */
        INVALID
    }
}
