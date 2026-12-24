package net.nosial.socialbox.server.classes.transport;

import io.netty.handler.codec.http.DefaultHttpHeadersFactory;
import io.netty.handler.codec.http.DefaultHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpVersion;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TicketedRequestTest
{
    private static final byte[] TICKET = Cryptography.hash(new byte[]{1});
    private static final byte[] BODY = {1, 2, 3};

    @Test
    public void testTheProofCoversTheRequest()
    {
        assertTrue(TicketedRequest.data(upload(request -> {}), false).isProvenBy(TICKET));
        assertFalse(TicketedRequest.data(upload(request -> {}), false).isProvenBy(Cryptography.hash(new byte[]{2})));
        assertTrue(TicketedRequest.data(download(null, request -> {}), false).isProvenBy(TICKET));
        assertTrue(TicketedRequest.data(download("bytes=1-2", request -> {}), false).isProvenBy(TICKET));

        assertFalse(TicketedRequest.data(upload(request -> request.headers().set(HttpHeader.CHUNK.getName(), "4")), false).isProvenBy(TICKET), "another chunk");
        assertFalse(TicketedRequest.data(upload(request -> request.headers().set(HttpHeader.REQUEST.getName(), "8")), false).isProvenBy(TICKET), "another number");
        assertFalse(TicketedRequest.data(upload(request -> request.headers().set("Content-Length", "4")), false).isProvenBy(TICKET), "another length");
        assertFalse(TicketedRequest.data(upload(request -> request.headers().set(HttpHeader.BODY_HASH.getName(), Base64Url.encode(Cryptography.hash(new byte[3])))), false)
                .isProvenBy(TICKET), "another body");
        assertFalse(TicketedRequest.data(download("bytes=1-2", request -> request.headers().set("Range", "bytes=1-3")), false).isProvenBy(TICKET), "another range");
        assertFalse(TicketedRequest.data(download("bytes=1-2", request -> request.headers().remove("Range")), false).isProvenBy(TICKET), "no range");
        assertFalse(TicketedRequest.data(download(null, request -> request.setMethod(HttpMethod.HEAD).headers().set("Content-Length", "0")), false).isProvenBy(TICKET),
                "another method");
    }

    @Test
    public void testOneWayToWriteARequest()
    {
        for(HttpHeader header : List.of(HttpHeader.MODE, HttpHeader.TICKET, HttpHeader.REQUEST, HttpHeader.PROOF, HttpHeader.CHUNK, HttpHeader.BODY_HASH))
        {
            assertMalformed(upload(request -> request.headers().remove(header.getName())));
            assertMalformed(upload(request -> request.headers().add(header.getName(), request.headers().get(header.getName()))));
        }

        for(String number : List.of("", "+7", "-7", "07", " 7", "7 ", "0x7", "7.0", "9223372036854775808", "99999999999999999999"))
        {
            assertMalformed(upload(request -> request.headers().set(HttpHeader.REQUEST.getName(), number)));
            assertMalformed(upload(request -> request.headers().set(HttpHeader.CHUNK.getName(), number)));
            assertMalformed(upload(request -> request.headers().set("Content-Length", number)));
        }

        for(String range : List.of("bytes=-5", "bytes=1-2,4-5", "bytes= 1-2", "items=1-2", "bytes=01-2", "bytes=", "bytes=-", "Bytes=1-2", "bytes=1-2 "))
        {
            assertMalformed(download(range, request -> {}));
        }

        assertMalformed(upload(request -> request.headers().set(HttpHeader.PROOF.getName(), request.headers().get(HttpHeader.PROOF.getName()) + "=")));
        assertMalformed(upload(request -> request.headers().set(HttpHeader.TICKET.getName(), Base64Url.encode(TICKET))));
        assertMalformed(upload(request -> request.headers().remove("Content-Length")));
        assertMalformed(upload(request -> request.headers().set("Transfer-Encoding", "chunked")));
        assertMalformed(upload(request -> request.headers().set("Content-Encoding", "gzip")));
        assertMalformed(upload(request -> request.headers().set("Trailer", "Digest")));
        assertMalformed(download(null, request -> request.headers().set("Content-Length", "3")));
    }

    private static void assertMalformed(HttpRequest request)
    {
        SocialboxException refused = assertThrows(SocialboxException.class, () -> TicketedRequest.data(request, false), request.toString());
        assertEquals(StandardError.RPC_BAD_REQUEST, refused.getError());
    }

    private static HttpRequest upload(Consumer<HttpRequest> change)
    {
        HttpRequest request = request(HttpMethod.PUT, 3, null, BODY.length, Cryptography.hash(BODY));
        request.headers().set("Content-Length", BODY.length).set(HttpHeader.BODY_HASH.getName(), Base64Url.encode(Cryptography.hash(BODY)));
        change.accept(request);
        return request;
    }

    private static HttpRequest download(String range, Consumer<HttpRequest> change)
    {
        HttpRequest request = request(HttpMethod.GET, 0, range, 0, TicketProof.emptyHash());
        if(range != null)
        {
            request.headers().set("Range", range);
        }

        change.accept(request);
        return request;
    }

    private static HttpRequest request(HttpMethod method, long chunk, String range, long length, byte[] bodyHash)
    {
        HttpRequest request = new DefaultHttpRequest(HttpVersion.HTTP_1_1, method, "/", DefaultHttpHeadersFactory.headersFactory().withValidation(false));
        request.headers().set(HttpHeader.MODE.getName(), "data").set(HttpHeader.TICKET.getName(), Base64Url.encode(TicketProof.id(TICKET)))
                .set(HttpHeader.REQUEST.getName(), "7").set(HttpHeader.CHUNK.getName(), Long.toString(chunk)).set(HttpHeader.PROOF.getName(),
                        Base64Url.encode(TicketProof.compute(TICKET, method.name(), "data", "/", 7, chunk, range, length, bodyHash)));
        return request;
    }
}
