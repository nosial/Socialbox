package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class ReportsTest
{
    @Test
    public void testDomainShareIsCapped()
    {
        assertEquals(0, Reports.counted(List.of(), 3));
        assertEquals(5, Reports.counted(List.of(2L, 3L), 3));
        assertEquals(4, Reports.counted(List.of(1_000L, 1L), 3));
    }

    @Test
    public void testLinks()
    {
        assertEquals(URI.create("https://bad.example/x?y=1"), Reports.link("HTTPS://Bad.Example/x?y=1#frag"));
        assertNull(Reports.link("ftp://bad.example/"));
        assertNull(Reports.link("javascript:alert(1)"));
        assertNull(Reports.link("https://user:pass@bad.example/"));
        assertNull(Reports.link("https:///nohost"));
        assertNull(Reports.link("https://bad.example/" + "a".repeat(Reports.MAX_LINK)));
    }

    @Test
    public void testLinksInText()
    {
        assertEquals(List.of(URI.create("https://a.example/p"), URI.create("http://b.example")),
                Reports.links("see https://a.example/p. and (http://b.example) and https://a.example/p again, ftp://c.example"));
        StringBuilder many = new StringBuilder();
        for(int i = 0; i < 20; i++)
        {
            many.append("https://x").append(i).append(".example ");
        }

        assertEquals(Reports.MAX_LINKS, Reports.links(many.toString()).size());
        assertEquals(List.of(), Reports.links(null));
    }
    @Test
    public void testAdministratorsReviewWithoutRecipients(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        try
        {
            Files.writeString(file, """
                    instance:
                      domain: example.org
                    management:
                      administrators: ["alice@example.org"]
                    """);
            Configuration.initialize(file);
            assertEquals(List.of(new PeerAddress("alice", "example.org")), Reports.operators());

            Files.writeString(file, """
                    instance:
                      domain: example.org
                    management:
                      administrators: ["alice@example.org"]
                    reports:
                      recipients: ["reviewer@example.org"]
                    """);
            Configuration.initialize(file);
            assertEquals(List.of(new PeerAddress("reviewer", "example.org")), Reports.operators());
        }
        finally
        {
            Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        }
    }
}
