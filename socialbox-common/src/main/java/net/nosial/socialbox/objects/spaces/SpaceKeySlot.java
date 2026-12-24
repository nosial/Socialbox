package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.enums.cryptography.Algorithm;

/**
 * The secrets of an epoch of a private space, sealed to one account. A rekey stores one for each account that is to have
 * them, among others made for nobody, and every slot has the same size. The origin therefore learns neither whose a slot is nor
 * how many are real.
 *
 * @param tag What the account finds its slot by.
 * @param encapsulation The key encapsulation to the account's encryption key.
 * @param wrappedKey The wrapped secrets.
 */
public record SpaceKeySlot(byte[] tag, byte[] encapsulation, byte[] wrappedKey)
{
    /**
     * The length of a tag.
     */
    public static final int TAG_LENGTH = 16;

    /**
     * The length of the wrapped secrets, which are the epoch, both secrets, whether the second is there, and the AEAD tag.
     */
    public static final int WRAPPED_LENGTH = 12 + 36 + 36 + 12 + 16;

    /**
     * Returns whether every field has its one length.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.tag != null && this.tag.length == TAG_LENGTH && this.encapsulation != null &&
                this.encapsulation.length == Algorithm.X25519_MLKEM768.getOutputLength() && this.wrappedKey != null && this.wrappedKey.length == WRAPPED_LENGTH;
    }

    /**
     * Returns the slot's size in bytes, as it counts toward the space's room.
     *
     * @return The size.
     */
    public static int size()
    {
        return TAG_LENGTH + Algorithm.X25519_MLKEM768.getOutputLength() + WRAPPED_LENGTH;
    }
}
