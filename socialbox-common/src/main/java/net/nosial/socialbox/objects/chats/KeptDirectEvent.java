package net.nosial.socialbox.objects.chats;

/**
 * A direct chat's event as a device keeps it in its history and hands it to the account's other devices. It is kept opened,
 * because the key it was sealed under is deleted 30 days after a rekey replaced it. The history and the handoff file are
 * sealed themselves, and the event's own signature still shows who wrote it.
 *
 * @param envelope The envelope it came in, without its sealed part once opened.
 * @param event The event, null while the device lacks the key that opens it.
 */
public record KeptDirectEvent(ChatEnvelope envelope, DirectEvent event)
{
    /**
     * Keeps an opened event without what it was sealed in.
     *
     * @param envelope The envelope it came in.
     * @param event The event.
     * @return The kept event.
     */
    public static KeptDirectEvent opened(ChatEnvelope envelope, DirectEvent event)
    {
        return new KeptDirectEvent(new ChatEnvelope(envelope.chatUuid(), envelope.eventUuid(), envelope.epoch(), null, envelope.seq()), event);
    }
}
