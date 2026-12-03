package net.nosial.socialbox.objects.updates;

import java.util.List;

/**
 * The updates a session wants, which streams are pushed to it and polled by default, and which event
 * types of the account journal it hears. Bots use it to receive only what they act on.
 *
 * @param streams The streams; empty for the session's own streams.
 * @param types The event types of the {@code account} stream; empty for all of them.
 */
public record UpdateSelection(List<String> streams, List<String> types)
{
    /**
     * Normalizes the lists.
     */
    public UpdateSelection
    {
        streams = streams == null ? List.of() : List.copyOf(streams);
        types = types == null ? List.of() : List.copyOf(types);
    }
}
