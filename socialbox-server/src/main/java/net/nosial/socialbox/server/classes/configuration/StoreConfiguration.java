package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;
import java.util.Locale;

/**
 * The {@code store} section, which sets where and how the server keeps its temporary data. Temporary data is
 * everything not kept for good in the database, such as sessions' update journals, mail and direct chat events held
 * for devices, outbound queues, tickets, pending notifications and join requests.
 *
 * @param path The directory of the store's files.
 * @param memoryBudget How many bytes of values are kept in memory; values past the budget, and every value larger
 *                     than {@code inlineMax}, live in segment files on disk.
 * @param inlineMax The largest value kept in memory.
 * @param durability When journal writes reach the disk; see {@link Durability}.
 * @param commitDelay How long the journal waits for more writes before forcing a batch to disk, in milliseconds
 *                    (0 to 10). Longer batches cost each write a little latency and save fsyncs under load.
 * @param snapshotInterval How often the store writes a snapshot and drops the journals it covers, in milliseconds.
 */
public record StoreConfiguration(Path path, long memoryBudget, int inlineMax, Durability durability, long commitDelay, long snapshotInterval)
{
    /**
     * When the journal reaches the disk. Either way nothing leaves the server before its journal write was handed to
     * the disk; the modes differ only in whether that hand-off is forced.
     */
    public enum Durability
    {
        /**
         * Writes are forced in batches (group commit), after {@code commit_delay}, so what the server acknowledged
         * is on disk.
         */
        GROUP,

        /**
         * Like {@code GROUP} without the delay, so a batch is forced as soon as anything is waiting.
         */
        ALWAYS,

        /**
         * Writes are left to the operating system, so a crash of the machine (not just the process) may lose what was
         * acknowledged. For development only.
         */
        NONE
    }

    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static StoreConfiguration load()
    {
        return new StoreConfiguration(Path.of(Configuration.getString("store.path")),
                Math.max(1024L * 1024, Configuration.getLong("store.memory_budget")),
                Math.clamp(Configuration.getInt("store.inline_max"), 64, 1024 * 1024),
                durability(Configuration.getString("store.durability")),
                durability(Configuration.getString("store.durability")) == Durability.ALWAYS ? 0 :
                        Math.clamp(Configuration.getLong("store.commit_delay"), 0, 10),
                Math.max(10_000, Configuration.getLong("store.snapshot_interval")));
    }

    private static Durability durability(String value)
    {
        return Durability.valueOf(value.toUpperCase(Locale.ROOT));
    }
}
