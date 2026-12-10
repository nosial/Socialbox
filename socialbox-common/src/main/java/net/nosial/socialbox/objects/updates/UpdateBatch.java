package net.nosial.socialbox.objects.updates;

import java.util.List;

/**
 * The answer of {@code updatesPoll} and {@code updatesSubscribe}. It holds one page per stream asked for, in the order
 * asked. Ephemeral signals (typing) are only pushed.
 *
 * @param streams The pages.
 */
public record UpdateBatch(List<UpdatePage> streams)
{
    public UpdateBatch
    {
        streams = streams == null ? List.of() : List.copyOf(streams);
    }
}
