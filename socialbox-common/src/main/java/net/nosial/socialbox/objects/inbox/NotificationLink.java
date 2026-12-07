package net.nosial.socialbox.objects.inbox;

/**
 * What a notification is about, in the terms of the function set it comes from, so a client can open it.
 *
 * @param set The function set, such as {@code board}.
 * @param address The function set's address of the thing, such as a board's address.
 * @param item The item within it, such as a post's hexadecimal id, may be null.
 */
public record NotificationLink(String set, String address, String item)
{
    /**
     * The longest set, address or item.
     */
    public static final int MAX_LENGTH = 400;

    /**
     * Returns whether the link is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.set != null && !this.set.isBlank() && this.set.length() <= MAX_LENGTH && this.address != null && !this.address.isBlank() &&
                this.address.length() <= MAX_LENGTH && (this.item == null || this.item.length() <= MAX_LENGTH);
    }
}
