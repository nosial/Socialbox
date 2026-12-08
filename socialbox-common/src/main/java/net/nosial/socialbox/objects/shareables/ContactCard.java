package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * An account offered as a contact (section 2.6). It is a suggestion, never a pin: the receiving client resolves the
 * address at its own domain and accepts the card only if that account's log has this account key and extends this
 * head. It never replaces a contact the user already pinned.
 *
 * @param address The account.
 * @param accountKey Its account key as the sharer verified it.
 * @param logSeq The sharer's pinned head of its log.
 * @param logHash The head's hash.
 * @param displayName The name the sharer shows for it, a label only; null if none.
 */
public record ContactCard(PeerAddress address, TypedKey accountKey, long logSeq, byte[] logHash, String displayName)
{
    /**
     * The longest display name.
     */
    public static final int MAX_NAME = 256;

    /**
     * Returns whether the card has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.address != null && !this.address.isHost() && this.accountKey != null && this.logSeq >= 0 && this.logHash != null &&
                this.logHash.length == Cryptography.HASH_LENGTH && Validate.optionalText(this.displayName, MAX_NAME);
    }
}
