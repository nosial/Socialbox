package net.nosial.socialbox.objects.contacts;

/**
 * The content of a {@code core.request} message: someone who knows the address asks for first contact. The recipient's
 * server seals it with its host key, so the pass inside, whose grant the requester signed and made out to the recipient,
 * is what proves who asks.
 *
 * @param pass The requester's contact pass for the recipient, with its grant.
 * @param note A short plain text note, may be null.
 */
public record ContactRequest(ReachPass pass, String note)
{
}
