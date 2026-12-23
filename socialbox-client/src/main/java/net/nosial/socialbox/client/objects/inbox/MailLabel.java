package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.AccentColor;

import java.util.UUID;

/**
 * A label of the account, a record of the sealed {@code inbox.labels} collection named by its id. Messages name their
 * labels by id in their state; an id without a label is ignored, so deleting a label rewrites no message.
 *
 * @param labelUuid The label.
 * @param name Its name, at most {@link #MAX_NAME} characters.
 * @param color Its accent color, null for none.
 */
public record MailLabel(UUID labelUuid, String name, AccentColor color)
{
    public static final int MAX_NAME = 64;
    public static final int MAX_LABELS = 256;

    /**
     * Returns whether the label has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.labelUuid != null && Validate.text(this.name, MAX_NAME);
    }
}
