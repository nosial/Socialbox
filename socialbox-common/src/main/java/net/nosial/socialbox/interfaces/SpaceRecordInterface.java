package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.Standing;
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

    /**
     * Returns the standing the author put beside the record, which shows whose session signed it once the account and
     * its log are gone
     *
     * @return The standing, null if there was none.
     */
    Standing standing();

    /**
     * Returns the scoped pass the author put beside the record, with which the space's members reach it while it is hidden.
     *
     * @return The pass, null if there was none.
     */
    ReachPass pass();

    /**
     * Returns the secret the author put beside a log entry for the account the entry names.
     *
     * @return The sealed secret, null if there was none.
     */
    SealedKey keys();
}
