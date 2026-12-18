package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerMethodsTest extends SocialboxTestCase
{
    @Test
    public void testInfoIsSigned()
    {
        ServerInfo info = this.anonymous(this.home, TransportType.TCP).getServerInfo();
        assertEquals(this.home, info.domain());
        assertTrue(info.keys().stream().map(HostKey::key).anyMatch(info.hostKey()::equals), "signed by a key it does not list");
        assertTrue(Cryptography.verify(info.hostKey(), info.tbs(), info.signature()), "the signature does not hold");
        assertTrue(info.issued() <= System.currentTimeMillis() + 60_000, "issued in the future");
        assertTrue(info.transports().contains(TransportType.TCP));
    }

    @Test
    public void testPropertiesWithinBounds()
    {
        for(String domain : this.servers)
        {
            Map<String, Object> properties = this.anonymous(domain, TransportType.TCP).getServerInfo().properties();
            for(ServerProperty property : ServerProperty.values())
            {
                Object value = properties.get(property.getName());
                if(value instanceof Number number && !property.isBoolean())
                {
                    assertTrue(number.longValue() >= property.getMinimum() && number.longValue() <= property.getMaximum(),
                            domain + " advertises " + property.getName() + " = " + number);
                }
            }
        }
    }

    @Test
    public void testSameForEveryCaller()
    {
        List<SocialboxClient> callers = List.of(this.register("user", this.remote).client(), this.register("visitor", this.third).client()
                .forDomain(this.remote), this.anonymous(this.remote, TransportType.TCP), this.anonymous(this.remote, TransportType.HTTP));
        ServerInfo reference = callers.getFirst().getServerInfo();
        for(SocialboxClient caller : callers)
        {
            assertTrue(caller.ping());
            ServerInfo info = caller.getServerInfo();
            assertEquals(reference.domain(), info.domain());
            assertEquals(reference.hostKey(), info.hostKey());
            assertEquals(reference.capabilities(), info.capabilities());
            assertEquals(reference.properties(), info.properties());
            assertEquals(reference.transports(), info.transports());
        }
    }
}
