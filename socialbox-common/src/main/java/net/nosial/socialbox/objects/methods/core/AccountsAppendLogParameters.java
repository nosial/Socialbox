package net.nosial.socialbox.objects.methods.core;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;

import java.util.List;

/**
 * The parameters of {@code accountsAppendLog}.
 *
 * @param entries The entries, which must follow the current head of the log.
 * @param boxes The key boxes of the generation the entries start, one per included session and one for the account kex key.
 * @param link The root chain link of the generation, which is the previous generation's root secret sealed under
 *             the new one; required with every generation after the first.
 */
public record AccountsAppendLogParameters(
        @Param(value = "entries", maxItems = MAX_ENTRIES) List<AccountLogEntry> entries,
        @Param(value = "boxes", required = false, maxItems = AccountLogEntry.MAX_MEMBERS + 1) List<KeyBox> boxes,
        @Param(value = "link", required = false) RootLink link)
        implements MethodParametersInterface<AccountLogHead>
{
    /**
     * The most entries one call appends.
     */
    public static final int MAX_ENTRIES = 16;
}
