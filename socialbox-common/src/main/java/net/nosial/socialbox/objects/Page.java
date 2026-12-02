package net.nosial.socialbox.objects;

import java.util.List;

public record Page<T>(List<T> items, int page, boolean more)
{
    /**
     * Builds a page from rows fetched with one row more than the page size, which tells whether more follow.
     *
     * @param rows The rows, up to {@code size + 1}.
     * @param page The page number.
     * @param size The page size.
     * @param <T> The item type.
     * @return The page.
     */
    public static <T> Page<T> of(List<T> rows, int page, int size)
    {
        boolean more = rows.size() > size;
        return new Page<>(List.copyOf(more ? rows.subList(0, size) : rows), page, more);
    }
}
