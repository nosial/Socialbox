package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;

/**
 * The paging parameters of a listing ordered by something other than arrival, which are {@code page} (from 1) and
 * {@code limit}. Parameter records include it as a component without {@link Param}, and its parameters travel beside
 * the record's own.
 *
 * @param page The page number, 1 if absent.
 * @param limit The page size, the server's page limit if absent.
 */
public record PageQuery(@Param(value = "page", required = false, min = 1, max = Integer.MAX_VALUE) Integer page,
                        @Param(value = "limit", required = false, min = 1, max = Integer.MAX_VALUE) Integer limit)
{
    /**
     * Returns the page number.
     *
     * @return The page number, at least 1.
     */
    public int number()
    {
        return this.page == null ? 1 : this.page;
    }
}
