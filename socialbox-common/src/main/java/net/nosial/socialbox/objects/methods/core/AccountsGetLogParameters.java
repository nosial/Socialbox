package net.nosial.socialbox.objects.methods.core;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * The parameters of {@code accountsGetLog}.
 *
 * @param peer The account.
 * @param after The seq after which to start, absent for the whole log.
 */
public record AccountsGetLogParameters(@Param("peer") PeerAddress peer,
                                      @Param(value = "after", required = false, min = -1) Long after)
        implements MethodParametersInterface<List<AccountLogEntry>>
{
}
