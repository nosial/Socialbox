package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.objects.transfer.Transfer;

import java.util.List;

/**
 * An upload in progress, with the file, an upload transfer, and the chunks still missing.
 *
 * @param file The file.
 * @param transfer The upload transfer; chunks are written with {@code PUT /data}.
 * @param missing The indexes of missing chunks, lowest first, at most a page of them.
 * @param missingCount How many chunks are missing in total.
 */
public record FileUpload(FileInfo file, Transfer transfer, List<Long> missing, long missingCount)
{
}
