package net.nosial.socialbox.client.interfaces;

@FunctionalInterface
public interface TransferListenerInterface
{
    /**
     * Called as a file upload or download moves, from the transfer's threads (possibly several at once), so keep it
     * quick. The count falls back when a chunk is retried after a failure, and ends at the total once the transfer
     * finished.
     *
     * @param transferred Plaintext bytes of the file transferred so far, including what an interrupted upload stored.
     * @param total The file's plaintext size.
     */
    void onProgress(long transferred, long total);
}
