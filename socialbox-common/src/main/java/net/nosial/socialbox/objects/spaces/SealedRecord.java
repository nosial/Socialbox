package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.RecordClass;

import java.util.List;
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
 * @param files The files of the space's container the sealed content references, in the clear so the origin keeps them as
 *              long as the record. Only submitted, never served. Readers take files from the sealed content alone.
 */
public record SealedRecord(UUID recordUuid, long epoch, RecordClass recordClass, byte[] sealed, long modseq, long stored, List<UUID> files)
{
    public static final int MAX_FILES = 2 * (int) ProtocolConstant.CHATS_MAX_FILES.getDefault();

    /**
     * Normalizes the files.
     */
    public SealedRecord
    {
        files = files == null ? List.of() : List.copyOf(files);
    }

    /**
     * Creates a record that declares no files.
     *
     * @param recordUuid The record.
     * @param epoch The epoch.
     * @param recordClass The class.
     * @param sealed The sealed record.
     * @param modseq The position, 0 when submitting.
     * @param stored When it was stored, 0 when submitting.
     */
    public SealedRecord(UUID recordUuid, long epoch, RecordClass recordClass, byte[] sealed, long modseq, long stored)
    {
        this(recordUuid, epoch, recordClass, sealed, modseq, stored, List.of());
    }
}
