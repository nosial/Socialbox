package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;

public interface SpaceRecordInterface
{
    /**
     * Returns the log entry the record holds.
     *
     * @return The entry, null for content.
     */
    SpaceEntryInterface entry();

    /**
     * Returns the files the record's content carries.
     *
     * @return The files, empty for none.
     */
    List<FileReference> files();
}
