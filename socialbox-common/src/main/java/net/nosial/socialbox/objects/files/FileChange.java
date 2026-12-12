package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.enums.files.FileStatus;

import java.util.UUID;

/**
 * A change of one of the account's files, the data of a {@code files.changed} event.
 *
 * @param fileUuid The file.
 * @param status Its new state.
 */
public record FileChange(UUID fileUuid, FileStatus status)
{
}
