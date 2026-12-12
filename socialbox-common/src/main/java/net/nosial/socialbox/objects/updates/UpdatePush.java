package net.nosial.socialbox.objects.updates;

/**
 * The parameters of {@code UpdateListener.push}, which a server calls on the update listener a client exported to push
 * it one page.
 *
 * @param page The pushed page.
 */
public record UpdatePush(UpdatePage page)
{
}
