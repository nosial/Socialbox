package net.nosial.socialbox.files.archive;

/**
 * A blob that belongs to an archive record: a BLOB section of one of the archive's parts.
 *
 * @param name The blob's name.
 * @param contentType Its content type, may be null.
 * @param size Its size.
 * @param part The part it is in.
 * @param offset The offset of its section.
 */
public record BlobReference(String name, String contentType, long size, int part, long offset)
{
}
