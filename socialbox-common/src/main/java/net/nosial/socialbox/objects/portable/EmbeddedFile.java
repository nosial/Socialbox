package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.objects.files.FileReference;

/**
 * An attachment carried inside a portable file, so the file stands on its own.
 *
 * @param reference The attachment's reference, as the content names it.
 * @param data Its plaintext.
 */
public record EmbeddedFile(FileReference reference, byte[] data)
{
    /**
     * Returns whether the data has the reference's size.
     *
     * @return True if it does.
     */
    public boolean isWellFormed()
    {
        return this.reference != null && this.data != null && this.data.length == this.reference.size();
    }
}
