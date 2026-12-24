package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.List;

/**
 * A page of an account log, the result of {@code accountsGetLog}.
 *
 * @param entries The entries, oldest first.
 * @param receipts The override receipts that name one of the entries. Each is the proof the account's home server made of the
 *                 log's new head when it took an override.
 */
public record AccountLogPage(List<AccountLogEntry> entries, List<TransparencyProof> receipts)
{
    public static final int MAX_RECEIPTS = 16;

    /**
     * Normalizes the lists.
     */
    public AccountLogPage
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        receipts = receipts == null ? List.of() : List.copyOf(receipts);
    }
}
