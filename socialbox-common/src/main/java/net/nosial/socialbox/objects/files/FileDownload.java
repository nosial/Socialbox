package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.objects.transfer.Transfer;

/**
 * A file opened for reading.
 *
 * @param file The file.
 * @param transfer The download transfer; chunks are read with {@code GET /data}.
 */
public record FileDownload(FileInfo file, Transfer transfer)
{
}
