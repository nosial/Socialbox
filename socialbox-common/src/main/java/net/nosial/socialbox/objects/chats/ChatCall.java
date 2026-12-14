package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.p2p.P2pCallOutcome;
import net.nosial.socialbox.enums.p2p.P2pMediaType;

import java.util.List;
import java.util.UUID;

/**
 * A direct call, recorded in its chat as a {@code call} message once it ended, so call history and missed calls reach
 * every device of both accounts like any message.
 *
 * @param callUuid The call.
 * @param media The media it offered.
 * @param outcome How it ended.
 * @param duration How long it was connected (ms), 0 when it never was.
 */
public record ChatCall(UUID callUuid, List<P2pMediaType> media, P2pCallOutcome outcome, long duration)
{
    public static final int MAX_MEDIA = 8;

    /**
     * Normalizes the list.
     */
    public ChatCall
    {
        media = media == null ? List.of() : List.copyOf(media);
    }

    /**
     * Returns whether the record names a call, a known outcome and a duration that is not negative.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.callUuid) && this.media.size() <= MAX_MEDIA && this.outcome != null &&
                this.outcome != P2pCallOutcome.UNKNOWN && this.duration >= 0;
    }
}
