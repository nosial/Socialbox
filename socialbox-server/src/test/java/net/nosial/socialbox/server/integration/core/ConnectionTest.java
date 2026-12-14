package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConnectionTest extends SocialboxTestCase
{
    @Test
    public void testDnsRecords()
    {
        for(String domain : TestServers.ALL)
        {
            DnsRecord record = ServerResolver.getDefault().resolveRecord(domain);
            assertEquals(CryptographyParameters.DEFAULT, record.crypto());
            assertEquals("127.0.0.1", record.host());
            assertFalse(record.tls());
            SocialboxClient client = this.anonymous(domain, TransportType.HTTP);
            assertEquals(List.of(TransportType.TCP, TransportType.WEBSOCKET, TransportType.HTTP), client.getServer().information().transports());
        }
    }

    @ParameterizedTest
    @EnumSource(value = TransportType.class, names = "HTTP3", mode = EnumSource.Mode.EXCLUDE)
    public void testAnonymousPing(TransportType transport)
    {
        for(String domain : TestServers.ALL)
        {
            SocialboxClient client = this.anonymous(domain, transport);
            assertTrue(client.ping());
            assertNull(client.getSessionInfo().address());
            assertTrue(client.getSessionInfo().flags().isEmpty());

            ServerInfo information = client.getServer().information();
            assertEquals(domain, information.domain());
            assertTrue(information.verifySignature());
        }
    }

    @Test
    public void testAnonymousAllowedMethods()
    {
        SocialboxClient client = this.anonymous(TestServers.COFFEE, TransportType.TCP);
        List<String> methods = client.getAllowedMethodNames();
        assertTrue(methods.contains("ping"));
        assertTrue(methods.contains("peersResolve"));
        assertFalse(methods.contains("settingsListInformationFields"));
        assertFalse(methods.contains("syncPut"));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> client.settings().listSessions());
    }

    @Test
    public void testUnknownMethod()
    {
        SocialboxClient client = this.anonymous(TestServers.COFFEE, TransportType.TCP);
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> client.call("doesNotExist", null, 0));
    }

    @Test
    public void testConcurrentRequests() throws InterruptedException
    {
        SocialboxClient client = this.anonymous(TestServers.TEAPOT, TransportType.TCP);
        List<Thread> threads = new ArrayList<>();
        AtomicInteger successes = new AtomicInteger();
        for(int i = 0; i < 50; i++)
        {
            threads.add(Thread.ofVirtual().start(() ->
            {
                if(client.ping())
                {
                    successes.incrementAndGet();
                }
            }));
        }

        for(Thread thread : threads)
        {
            thread.join();
        }

        assertEquals(50, successes.get());
    }
}
