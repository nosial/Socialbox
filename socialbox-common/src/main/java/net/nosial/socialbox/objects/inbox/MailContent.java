package net.nosial.socialbox.objects.inbox;

/**
 * The content of an {@code inbox.mail} message.
 *
 * @param text The plain text body, may be null.
 * @param html The HTML body, may be null. Clients render it without fetching remote content.
 */
public record MailContent(String text, String html)
{
}
