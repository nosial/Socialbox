package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.enums.spaces.RecordClass;

import java.util.UUID;

/**
 * One record of a private space (a private board or group chat) as its origin server stores it: opaque and padded.
 *
 * @param recordUuid 16 random bytes chosen by the writer.
 * @param recordClass Governance or content, in the clear for the origin's cleanup.
 * @param epoch The epoch whose content key sealed it.
 * @param sealed The sealed, padded record.
 * @param modseq Its position in the space's record stream (0 when submitting).
 * @param stored When the origin stored it (ms, 0 when submitting), members refuse a record whose signed time lies
 *               further after it than the clock skew, so nobody dates what it writes past a mute's or ban's end.
 */
public record SealedRecord(UUID recordUuid, long epoch, RecordClass recordClass, byte[] sealed, long modseq, long stored)
{
}
