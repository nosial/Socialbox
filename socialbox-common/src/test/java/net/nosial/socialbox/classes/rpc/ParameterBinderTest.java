package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.methods.PageQuery;
import net.nosial.socialbox.annotations.Param;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class ParameterBinderTest
{
    @Test
    public void testConstruct()
    {
        Sample sample = ParameterBinder.construct(Sample.class, PeerAddress.parse("john@example.com"), "vault", null, List.of("a", "b"));
        assertEquals(PeerAddress.parse("john@example.com"), sample.peer());
        assertEquals("vault", sample.name());
        assertEquals(List.of("a", "b"), sample.tags());
        assertNull(sample.count());
    }

    @Test
    public void testInvalid()
    {
        assertError(() -> ParameterBinder.construct(Sample.class, null, "vault", null, null));
        assertError(() -> ParameterBinder.read(Sample.class, "peer", () -> PeerAddress.parse("not an address")));
        assertError(() -> ParameterBinder.construct(Sample.class, PeerAddress.parse("john@example.com"), "x".repeat(65), null, null));
        assertError(() -> ParameterBinder.construct(Sample.class, PeerAddress.parse("john@example.com"), "vault", 11, null));
        assertError(() -> ParameterBinder.construct(Sample.class, PeerAddress.parse("john@example.com"), "vault", null, List.of("a", "b", "c", "d")));
    }

    /**
     * Asserts that binding fails with an argument error.
     *
     * @param binding The binding.
     */
    private static void assertError(Executable binding)
    {
        SocialboxException error = assertThrows(SocialboxException.class, binding);
        if(error.getError() != StandardError.RPC_INVALID_ARGUMENTS && error.getError() != StandardError.INVALID_ADDRESS)
        {
            throw new AssertionError("Unexpected error " + error.getError());
        }
    }

    @Test
    public void testGroups()
    {
        Paged absent = ParameterBinder.construct(Paged.class, "query", null);
        assertEquals(new PageQuery(null, null), absent.page());
        assertEquals(1, absent.page().number());

        Paged given = ParameterBinder.construct(Paged.class, "query", new PageQuery(3, 20));
        assertEquals(new PageQuery(3, 20), given.page());

        SocialboxException e = assertThrows(SocialboxException.class,
                () -> ParameterBinder.construct(Paged.class, "query", new PageQuery(0, 20)));
        assertEquals(StandardError.RPC_INVALID_ARGUMENTS, e.getError());
    }

    /**
     * Parameters with a group.
     *
     * @param query A required text.
     * @param page The paging group.
     */
    public record Paged(@Param("query") String query, PageQuery page)
    {
    }

    /**
     * Sample parameters.
     *
     * @param peer A required address.
     * @param name A required, length limited name.
     * @param count An optional, bounded number.
     * @param tags An optional, size limited list.
     */
    public record Sample(@Param("peer") PeerAddress peer, @Param(value = "name", maxLength = 64) String name,
                         @Param(value = "count", required = false, min = 0, max = 10) Integer count,
                         @Param(value = "tags", required = false, maxItems = 3) List<String> tags)
    {
    }
}
