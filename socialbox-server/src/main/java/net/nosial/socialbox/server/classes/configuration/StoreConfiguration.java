/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
                Configuration.getLong("store.memory_budget", 1024L * 1024, Long.MAX_VALUE),
                Configuration.getInt("store.inline_max", 64, 1024 * 1024),
                durability(Configuration.getString("store.durability")),
                durability(Configuration.getString("store.durability")) == Durability.ALWAYS ? 0 :
                        Configuration.getLong("store.commit_delay", 0, 10),
                Configuration.getLong("store.snapshot_interval", 10_000, 86_400_000));
    }

    /**
     * Parses the provided durability value string and converts it into a {@link Durability} enum constant.
     * The input value is case-insensitive.
     *
     * @param value The durability value as a string. Valid values are "group", "always", or "none".
     * @return The corresponding {@link Durability} enum constant.
     * @throws IllegalStateException If the input value does not match any valid {@link Durability} constant.
     */
    private static Durability durability(String value)
    {
        try
        {
            return Durability.valueOf(value.toUpperCase(Locale.ROOT));
        }
        catch(IllegalArgumentException e)
        {
            throw new IllegalStateException("store.durability must be group, always or none", e);
        }
    }
}
