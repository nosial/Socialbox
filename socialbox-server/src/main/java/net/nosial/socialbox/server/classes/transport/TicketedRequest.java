/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes.transport;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpRequest;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.List;
import java.util.regex.Pattern;

/**
 * What a data or proxy request says it does, read in the one form such a request may have. A proxy in front of the
 * server must never read another request in the same bytes, so anything written differently is refused.
 *
 * @param id The identifier of the ticket.
 * @param number The number of the request.
 * @param proof The proof sent.
 * @param bodyHash The hash the body has to have.
 * @param method The HTTP method.
 * @param mode The mode the proof names, empty for none.
 * @param path The path the proof names.
 * @param chunk The chunk index.
 * @param range The {@code Range} header, null for none.
 * @param length The body's length.
 */
public record TicketedRequest(byte[] id, long number, byte[] proof, byte[] bodyHash, String method, String mode, String path, int chunk, String range, long length)
{
    private static final Pattern NUMBER = Pattern.compile("0|[1-9][0-9]{0,18}");
    private static final Pattern RANGE = Pattern.compile("bytes=(0|[1-9][0-9]{0,17})-(0|[1-9][0-9]{0,17})?");

    /**
     * Reads a data request.
     *
     * @param request The request.
     * @param multiplexed Whether it came over HTTP/3, whose codec adds a transfer coding of its own.
     * @return What it says.
     * @throws SocialboxException With RPC_BAD_REQUEST if it is written in any other form.
     */
    public static TicketedRequest data(HttpRequest request, boolean multiplexed)
    {
        HttpHeaders headers = request.headers();
        long length = length(request, multiplexed);
        long chunk = number(required(headers, HttpHeader.CHUNK));
        String range = single(headers, HttpHeaderNames.RANGE);
        if(chunk > Integer.MAX_VALUE || (range != null && !RANGE.matcher(range).matches()))
        {
            throw malformed("The chunk or the range is malformed");
        }

        return new TicketedRequest(bytes(required(headers, HttpHeader.TICKET), TicketProof.ID_LENGTH), number(required(headers, HttpHeader.REQUEST)),
                bytes(required(headers, HttpHeader.PROOF), Cryptography.KEY_LENGTH), bodyHash(request, HttpHeader.BODY_HASH, length), request.method().name(),
                required(headers, HttpHeader.MODE), request.uri(), (int) chunk, range, length);
    }

    /**
     * Reads a tunneled request.
     *
     * @param request The request.
     * @param multiplexed Whether it came over HTTP/3, whose codec adds a transfer coding of its own.
     * @return What it says.
     * @throws SocialboxException With RPC_BAD_REQUEST if it is written in any other form.
     */
    public static TicketedRequest proxy(HttpRequest request, boolean multiplexed)
    {
        HttpHeaders headers = request.headers();
        long length = length(request, multiplexed);
        required(headers, HttpHeader.MODE);
        String mode = single(headers, HttpHeader.PROXY_MODE.getName());
        return new TicketedRequest(bytes(required(headers, HttpHeader.PROXY_TICKET), TicketProof.ID_LENGTH), number(required(headers, HttpHeader.PROXY_REQUEST)),
                bytes(required(headers, HttpHeader.PROXY_PROOF), Cryptography.KEY_LENGTH), bodyHash(request, HttpHeader.PROXY_BODY_HASH, length), request.method().name(),
                mode == null ? "" : mode, required(headers, HttpHeader.PROXY_PATH), 0, null, length);
    }

    /**
     * Returns whether the sender holds a ticket.
     *
     * @param ticket The ticket.
     * @return True if the proof covers this request.
     */
    public boolean isProvenBy(byte[] ticket)
    {
        return Cryptography.constantTimeEquals(this.proof, TicketProof.compute(ticket, this.method, this.mode, this.path, this.number, this.chunk, this.range,
                this.length, this.bodyHash));
    }

    /**
     * Returns the length of the body, which is given in Content-Length and in no other way.
     *
     * @param request The request.
     * @param multiplexed Whether it has a stream of its own.
     * @return The length.
     * @throws SocialboxException With RPC_BAD_REQUEST if the headers give it in another way or not at all.
     */
    private static long length(HttpRequest request, boolean multiplexed)
    {
        HttpHeaders headers = request.headers();
        if((!multiplexed && headers.contains(HttpHeaderNames.TRANSFER_ENCODING)) || headers.contains(HttpHeaderNames.CONTENT_ENCODING) ||
                headers.contains(HttpHeaderNames.TRAILER) || request.decoderResult().isFailure())
        {
            throw malformed("The body travels without any coding or trailers");
        }

        String declared = single(headers, HttpHeaderNames.CONTENT_LENGTH);
        boolean body = !request.method().name().equals("GET");
        long length = declared == null ? 0 : number(declared);
        if(body ? declared == null : length > 0)
        {
            throw malformed(body ? "Content-Length is missing" : "A GET has no body");
        }

        return length;
    }

    /**
     * Reads the header that holds the hash of the body. Without a body it may be left out.
     *
     * @param request The request.
     * @param header The header.
     * @param length The body's length.
     * @return The hash.
     * @throws SocialboxException With RPC_BAD_REQUEST if it is missing or malformed.
     */
    private static byte[] bodyHash(HttpRequest request, HttpHeader header, long length)
    {
        String value = single(request.headers(), header.getName());
        if(length == 0 && value == null)
        {
            return TicketProof.emptyHash();
        }

        return bytes(required(request.headers(), header), Cryptography.KEY_LENGTH);
    }

    /**
     * Returns a header that must be there.
     *
     * @param headers The request headers.
     * @param header The header.
     * @return Its value.
     * @throws SocialboxException With RPC_BAD_REQUEST if it is missing or appears more than once.
     */
    private static String required(HttpHeaders headers, HttpHeader header)
    {
        String value = single(headers, header.getName());
        if(value == null)
        {
            throw malformed(header.getName() + " is missing");
        }

        return value;
    }

    /**
     * Returns a header that may appear once at most.
     *
     * @param headers The request headers.
     * @param name The header's name.
     * @return Its value, null if it is missing.
     * @throws SocialboxException With RPC_BAD_REQUEST if it appears more than once.
     */
    private static String single(HttpHeaders headers, CharSequence name)
    {
        List<String> values = headers.getAll(name);
        if(values.size() > 1)
        {
            throw malformed(name + " appears more than once");
        }

        return values.isEmpty() ? null : values.getFirst();
    }

    /**
     * Reads a number.
     *
     * @param value The text.
     * @return The number.
     * @throws SocialboxException With RPC_BAD_REQUEST if it is malformed.
     */
    private static long number(String value)
    {
        try
        {
            if(NUMBER.matcher(value).matches())
            {
                return Long.parseLong(value);
            }
        }
        catch(NumberFormatException e)
        {
            // Beyond 2^63 - 1
        }

        throw malformed("A number is malformed");
    }

    /**
     * Reads Base64url bytes of a fixed length.
     *
     * @param value The text.
     * @param length The length.
     * @return The bytes.
     * @throws SocialboxException With RPC_BAD_REQUEST if they are malformed or of another length.
     */
    private static byte[] bytes(String value, int length)
    {
        try
        {
            byte[] decoded = Base64Url.decode(value);
            if(decoded.length == length)
            {
                return decoded;
            }
        }
        catch(IllegalArgumentException e)
        {
            // Not canonical base64url
        }

        throw malformed("A ticket header is malformed");
    }

    /**
     * Creates the error that refuses a malformed request.
     *
     * @param message What is wrong with it.
     * @return The error.
     */
    private static SocialboxException malformed(String message)
    {
        return new SocialboxException(StandardError.RPC_BAD_REQUEST, message);
    }
}
