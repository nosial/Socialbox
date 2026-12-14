package net.nosial.socialbox.objects.p2p;

/**
 * A sender's SFrame key for its media in a group call.
 *
 * @param keyId The SFrame key id.
 * @param key The base key.
 */
public record P2pSframeKey(long keyId, byte[] key)
{
    public static final int MIN_KEY = 16;
    public static final int MAX_KEY = 64;

    /**
     * Returns whether the key id is not negative and the key's length is within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.keyId >= 0 && this.key != null && this.key.length >= MIN_KEY && this.key.length <= MAX_KEY;
    }
}
