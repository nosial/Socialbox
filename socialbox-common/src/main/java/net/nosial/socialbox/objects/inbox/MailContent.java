package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.List;

/**
 * The content of an {@code inbox.mail} message.
 *
 * @param text The body, {@link TextFormat#RICH} markup whose images are files of the message's items; may
 *             be null.
 */
public record MailContent(String text)
{
    /**
     * Returns whether the body is valid markup with the message's items.
     *
     * @param items The message's items, may be null.
     * @return True if valid.
     */
    public boolean isWellFormed(List<Shareable> items)
    {
        return Markup.isValid(this.text, TextFormat.RICH, items);
    }

    /**
     * Returns the body as a reader shows it, parsed as Rich markup (literal text if it is invalid).
     *
     * @param items The message's items, which hold its images.
     * @return The nodes.
     */
    public List<Markup.Node> body(List<Shareable> items)
    {
        return Markup.render(this.text, TextFormat.RICH, items);
    }

    /**
     * Returns the body without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.RICH);
    }
}
