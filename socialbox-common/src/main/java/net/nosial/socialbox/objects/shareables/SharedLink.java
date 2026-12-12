package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.objects.addresses.Hotlink;

/**
 * A hotlink offered as a card an account, a board, a group chat, one of a space's items, or a file. It
 * carries no keys and grants nothing. What clients show of it comes from resolving it at its origin, and
 * {@code title} is only a placeholder until then. A space is joined, followed or asked for only when the user chooses
 * to, with the user's own session.
 *
 * @param hotlink What is shared.
 * @param title The sharer's name for it, null if none.
 */
public record SharedLink(Hotlink hotlink, String title)
{
    /**
     * The longest title.
     */
    public static final int MAX_TITLE = 500;

    /**
     * Returns whether the link has a sane shape.
     *
     * @return True if well-formed.
     */
    public boolean isWellFormed()
    {
        return this.hotlink != null && Validate.optionalText(this.title, MAX_TITLE);
    }
}
