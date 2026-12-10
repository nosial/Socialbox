package net.nosial.socialbox.objects;

import java.util.List;

/**
 * What a {@code accountsRequestCleanup} freed, and the account's usage afterwards.
 *
 * @param freed What each scope cleaned up freed, one entry per scope asked for.
 * @param usage The account's usage after the cleanup, as {@code accountsGetUsage} reports it.
 */
public record CleanupResult(List<Freed> freed, List<UsageEntry> usage)
{
    /**
     * What one scope freed.
     *
     * @param scope The scope ({@code inbox}, {@code direct}, {@code sync}, {@code files}).
     * @param bytes The bytes freed from the scope's quota.
     * @param items The items removed (messages, events, tombstones, files).
     */
    public record Freed(String scope, long bytes, long items)
    {
    }
}
