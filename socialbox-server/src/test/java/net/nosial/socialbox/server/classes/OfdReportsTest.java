package net.nosial.socialbox.server.classes;

import net.nosial.jfederation.enums.ContentType;
import net.nosial.jfederation.enums.IncidentType;
import net.nosial.jfederation.records.ContentInput;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OfdReportsTest
{
    @Test
    public void testIncidents()
    {
        assertEquals(IncidentType.SPAM, OfdReports.incident("spam"));
        assertEquals(IncidentType.SERVICE_ABUSE, OfdReports.incident("harassment"));
        assertEquals(IncidentType.ILLEGAL_CONTENT, OfdReports.incident("illegal"));
        assertEquals(IncidentType.SCAM, OfdReports.incident("impersonation"));
        assertEquals(IncidentType.OTHER, OfdReports.incident("other"));
    }

    @Test
    public void testEntities()
    {
        assertEquals("alice@example.com", OfdReports.entity(Reports.Subject.of(PeerAddress.parse("alice@example.com"), "t", null, null, List.of())));
        assertEquals("bad.example", OfdReports.entity(new Reports.Subject(null, "bad.example", null, "t", null, null, List.of())));
        assertEquals("bad.example", OfdReports.entity(new Reports.Subject(null, "bad.example", "https://bad.example/", "t", null, null, List.of())));
        assertNull(OfdReports.entity(new Reports.Subject(null, "Bad.Example", null, "t", null, null, List.of())));
        assertNull(OfdReports.entity(new Reports.Subject(null, "bad.example:8080", null, "t", null, null, List.of())));
    }

    @Test
    public void testEvidence()
    {
        Reports.Subject message = Reports.Subject.of(PeerAddress.parse("alice@example.com"), "t", null, "buy at https://bad.example/x", List.of());
        List<ContentInput> evidence = OfdReports.evidence(message, "spam");
        assertEquals(2, evidence.size());
        assertTrue(evidence.stream().allMatch(ContentInput::confidential));
        assertNull(evidence.getFirst().contentType(), "TEXT is the default and is not sent");
        assertEquals(true, evidence.getFirst().metadata().get("verified"));
        assertEquals(ContentType.URL, evidence.get(1).contentType());
        assertEquals("https://bad.example/x", evidence.get(1).textContent());
        assertNull(evidence.getFirst().note());

        Reports.Subject link = new Reports.Subject(null, "bad.example", "https://bad.example/", "t", null, null, List.of());
        List<ContentInput> claim = OfdReports.evidence(link, "spam");
        assertEquals(1, claim.size());
        assertEquals(ContentType.URL, claim.getFirst().contentType());
        assertFalse((Boolean) claim.getFirst().metadata().get("verified"));
    }
}
