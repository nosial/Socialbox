package net.nosial.socialbox.server.objects;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class CliArgumentsTest
{
    @Test
    public void testAnyOrder()
    {
        CliArguments expected = new CliArguments("example.com", Map.of("--authkey", "host.sbkey"), Set.of("--tls"));
        assertEquals(expected, parse("example.com", "--authkey", "host.sbkey", "--tls"));
        assertEquals(expected, parse("--tls", "--authkey", "host.sbkey", "example.com"));
    }

    @Test
    public void testMistakesAreRefused()
    {
        for(List<String> arguments : List.of(List.<String>of(), List.of("a.com", "b.com"), List.of("a.com", "--unknown"), List.of("a.com", "--authkey"),
                List.of("a.com", "--authkey", "--tls"), List.of("a.com", "--authkey", "x", "--authkey", "y")))
        {
            assertThrows(IllegalArgumentException.class, () -> parse(arguments.toArray(String[]::new)), arguments.toString());
        }
    }

    private static CliArguments parse(String... arguments)
    {
        return CliArguments.parse(List.of(arguments), "domain", Set.of("--authkey", "--host"), Set.of("--password", "--tls"));
    }
}
