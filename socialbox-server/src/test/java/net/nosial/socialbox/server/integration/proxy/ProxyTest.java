package net.nosial.socialbox.server.integration.proxy;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.proxy.ProxyTicket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.PROXY)
public class ProxyTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testTunneledSession() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        byte[] content = Cryptography.randomBytes(2 * 65536 + 7);
        Path source = this.directory.resolve("tunneled.bin");
        Files.write(source, content);
        FileEntry entry = john.client().files().upload(source, "tunneled.bin", "application/octet-stream", null);
        john.client().files().grant(entry.reference().fileUuid(), List.of(alice.address()));

        alice.client().setProxyRemote(true);
        SocialboxClient teapot = alice.client().forDomain(this.remote);
        assertNotNull(teapot.getTunnel());
        assertEquals(TransportType.HTTP, teapot.getTransportType());
        assertEquals(alice.address(), teapot.getSelf().address());
        assertArrayEquals(content, alice.client().files().downloadBytes(entry.reference()));
    }

    @Test
    public void testRefusals() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        assertError(StandardError.PROXY_REFUSED, () -> alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", this.home),
                Object.class));
        assertError(StandardError.PROXY_REFUSED, () -> alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", "nowhere.invalid"),
                Object.class));

        String home = alice.client().getServer().record().getEndpoint(TransportType.HTTP);
        HttpClient http = HttpClient.newHttpClient();
        HttpResponse<byte[]> forged = http.send(HttpRequest.newBuilder(URI.create(home + "/")).header(HttpHeader.MODE.getName(), "proxy").header(HttpHeader.PROXY_TICKET.getName(),
                "AAAA").header(HttpHeader.PROXY_PATH.getName(), "/info").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(404, forged.statusCode());
        assertEquals(String.valueOf(StandardError.PROXY_TICKET_INVALID.getCode()), forged.headers().firstValue(HttpHeader.ERROR.getName()).orElse(null));

        ProxyTicket ticket = alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", this.remote), ProxyTicket.class);
        String encoded = Base64Url.encode(ticket.ticket());
        HttpResponse<byte[]> other = http.send(HttpRequest.newBuilder(URI.create(home + "/")).header(HttpHeader.MODE.getName(), "proxy").header(HttpHeader.PROXY_TICKET.getName(), encoded)
                .header(HttpHeader.PROXY_PATH.getName(), "/admin").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(403, other.statusCode());
        HttpResponse<byte[]> info = http.send(HttpRequest.newBuilder(URI.create(home + "/")).header(HttpHeader.MODE.getName(), "proxy").header(HttpHeader.PROXY_TICKET.getName(), encoded)
                .header(HttpHeader.PROXY_PATH.getName(), "/info").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, info.statusCode());
        assertTrue(new String(info.body()).contains(this.remote));
    }

    @Test
    public void testOpenRefusals()
    {
        TestUser alice = this.register("alice", this.home);
        String upper = this.home.toUpperCase(Locale.ROOT);
        String mixed = Character.toUpperCase(this.home.charAt(0)) + this.home.substring(1);
        for(String self : List.of(upper, mixed, this.home + "."))
        {
            assertError(StandardError.PROXY_REFUSED, () -> alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", self), Object.class));
        }

        for(String nowhere : List.of("", "localhost", "127.0.0.1", "[::1]", "a".repeat(64) + ".com"))
        {
            assertCleanAnswer("a tunnel to " + nowhere, () -> alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", nowhere), Object.class));
        }

        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(anonymous, visitor))
        {
            assertNoAccountRefusal(() -> caller.call(StandardMethod.PROXY_OPEN, Map.of("domain", this.third), Object.class));
        }

        ProxyTicket ticket = alice.client().call(StandardMethod.PROXY_OPEN, Map.of("domain", this.remote.toUpperCase(Locale.ROOT)),
                ProxyTicket.class);
        assertEquals(this.remote, ticket.domain());
    }
}
