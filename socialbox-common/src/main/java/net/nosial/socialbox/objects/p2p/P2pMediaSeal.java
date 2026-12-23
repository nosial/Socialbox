package net.nosial.socialbox.objects.p2p;

/**
 * A sender's signed list of the frames it sealed under one SFrame key ({@code p2p} section 6). SFrame keys are shared, so a
 * device that forwards a stream could seal frames of its own in the sender's name. Receivers play frames as they arrive and
 * check them against the list that follows. It names neither the call nor its signer, which the receiver knows and the signature
 * covers.
 *
 * @param keyId The SFrame key.
 * @param first The counter of the first frame listed.
 * @param digests The first {@link #DIGEST_LENGTH} bytes of the hash of each frame as sent, in the order of their counters.
 * @param signature The signature of the sender's session.
 */
public record P2pMediaSeal(long keyId, long first, byte[] digests, byte[] signature)
{
    /**
     * The length of a frame's digest. Only a second preimage helps a forger, and it would have to be found within seconds.
     */
    public static final int DIGEST_LENGTH = 16;

    /**
     * The most frames one list holds, several times what a call makes between two lists.
     */
    public static final int MAX_FRAMES = 2048;

    /**
     * Returns whether the list has a valid shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.keyId >= 0 && this.first >= 0 && this.signature != null && this.digests != null && this.digests.length > 0 &&
                this.digests.length % DIGEST_LENGTH == 0 && this.digests.length <= MAX_FRAMES * DIGEST_LENGTH && this.first <= Long.MAX_VALUE - MAX_FRAMES;
    }

    /**
     * Returns the counter the next list under the same key starts at. One that starts later shows that a list is missing.
     *
     * @return The counter after the last frame listed.
     */
    public long next()
    {
        return this.first + this.digests.length / DIGEST_LENGTH;
    }
}
