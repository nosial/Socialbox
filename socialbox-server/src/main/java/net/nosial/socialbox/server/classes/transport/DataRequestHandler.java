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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.DefaultFileRegion;
import io.netty.channel.ChannelFutureListener;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.DefaultHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpChunkedInput;
import io.netty.handler.codec.http.HttpContent;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.LastHttpContent;
import io.netty.handler.codec.quic.QuicStreamChannel;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.stream.ChunkedNioFile;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.ReferenceCountUtil;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.PeerAttestations;
import net.nosial.socialbox.server.classes.ProxyRelay;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class DataRequestHandler extends ChannelInboundHandlerAdapter
{
    private static final Logger log = LoggerFactory.getLogger(DataRequestHandler.class);

    private static final int CHUNKED_READ_SIZE = 64 * 1024;
    private static final long PAUSE_THRESHOLD = 4L * 1024 * 1024;
    private static final long RESUME_THRESHOLD = 1024L * 1024;
    private static final ByteBuf END = Unpooled.EMPTY_BUFFER;

    private Exchange exchange;
    private boolean refused;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message)
    {
        if(this.refused)
        {
            ReferenceCountUtil.release(message);
            return;
        }

        if(message instanceof HttpRequest request)
        {
            String mode = request.headers().get(HttpHeader.MODE.getName());
            boolean ticketed = HttpRoute.DATA_GET.getMode().equals(mode) || HttpRoute.PROXY_GET.getMode().equals(mode);
            if((ticketed && !request.uri().equals(HttpRoute.RPC.getPath())) || request.headers().getAll(HttpHeader.MODE.getName()).size() > 1)
            {
                this.refuse(ctx, message, new SocialboxException(StandardError.RPC_BAD_REQUEST, "The request target is / and its mode is named once"));
                return;
            }

            String path = request.uri().contains("?") ? request.uri().substring(0, request.uri().indexOf('?')) : request.uri();
            HttpRoute route = HttpRoute.match(request.method().name(), path, mode);
            if(route == null && path.equals(HttpRoute.RPC.getPath()))
            {
                this.refuse(ctx, message, new SocialboxException(StandardError.RPC_BAD_REQUEST, "Requests to / name their mode in " + HttpHeader.MODE.getName()));
                return;
            }

            if(route != HttpRoute.DATA_GET && route != HttpRoute.DATA_PUT)
            {
                if(this.exchange != null)
                {
                    // A pipelined request behind a data request, whose order of responses cannot be kept
                    ReferenceCountUtil.release(message);
                    ctx.close();
                    return;
                }

                if(HttpRoute.PROXY_GET.getMode().equals(mode) && Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.PROXY))
                {
                    try
                    {
                        ProxyRelay.admit(TicketedRequest.proxy(request, isMultiplexed(ctx)));
                    }
                    catch(SocialboxException e)
                    {
                        this.refuse(ctx, message, e);
                        return;
                    }
                }

                ctx.fireChannelRead(message);
                return;
            }

            ReferenceCountUtil.release(message);
            HttpRequestHandler rpc = ctx.pipeline().get(HttpRequestHandler.class);
            if(this.exchange != null || (rpc != null && !rpc.isIdle()))
            {
                ctx.close();
                return;
            }

            this.exchange = new Exchange(ctx, request, route == HttpRoute.DATA_PUT ? TransferMode.UPLOAD : TransferMode.DOWNLOAD);
            this.exchange.start();
            return;
        }

        if(message instanceof HttpContent content && this.exchange != null)
        {
            this.exchange.content(content);
            return;
        }

        ctx.fireChannelRead(message);
    }

    /**
     * Refuses a request before its body is read and closes the connection, since the body that follows is not read.
     *
     * @param ctx The channel context.
     * @param message The request.
     * @param error Why.
     */
    private void refuse(ChannelHandlerContext ctx, Object message, SocialboxException error)
    {
        ReferenceCountUtil.release(message);
        this.refused = true;
        HttpRequestHandler rpc = ctx.pipeline().get(HttpRequestHandler.class);
        if(this.exchange != null || (rpc != null && !rpc.isIdle()))
        {
            ctx.close();
            return;
        }

        FullHttpResponse refusal = HttpRequestHandler.dataError(error);
        HttpUtil.setContentLength(refusal, refusal.content().readableBytes());
        ctx.writeAndFlush(refusal).addListener(ChannelFutureListener.CLOSE);
    }

    /**
     * Returns whether a request arrived on a stream of its own, as HTTP/3 requests do.
     *
     * @param ctx The channel's context.
     * @return True if it did.
     */
    private static boolean isMultiplexed(ChannelHandlerContext ctx)
    {
        return ctx.channel() instanceof QuicStreamChannel;
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception
    {
        // A transfer in progress is not idle, even while the client is slow to read a download
        if(event instanceof IdleStateEvent && this.exchange != null)
        {
            return;
        }

        super.userEventTriggered(ctx, event);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception
    {
        if(this.exchange != null)
        {
            this.exchange.abort();
        }

        super.channelInactive(ctx);
    }

    /**
     * Returns the client's network address.
     *
     * @param ctx The channel context.
     * @return The address, or null if unknown.
     */
    private static InetAddress remote(ChannelHandlerContext ctx)
    {
        return ConnectionGuard.remoteOf(ctx.channel());
    }

    /**
     * One data request and its response. Created and fed on the channel's event loop; the blocking work (tickets,
     * access, disk) runs on virtual threads and hands results back to the event loop.
     */
    private final class Exchange
    {
        private final ChannelHandlerContext ctx;
        private final HttpRequest request;
        private final TransferMode mode;
        private final boolean keepAlive;
        private final LinkedBlockingQueue<ByteBuf> pending;
        private final AtomicLong buffered;
        private volatile boolean failed;
        private volatile boolean finished;
        private volatile PeerAttestations.Attested attested;
        private boolean paused;
        private long received;
        private long expected;

        /**
         * Creates an exchange.
         *
         * @param ctx The channel context.
         * @param request The request.
         * @param mode Download or upload.
         */
        private Exchange(ChannelHandlerContext ctx, HttpRequest request, TransferMode mode)
        {
            this.ctx = ctx;
            this.request = request;
            this.mode = mode;
            this.keepAlive = HttpUtil.isKeepAlive(request);
            this.pending = new LinkedBlockingQueue<>();
            this.buffered = new AtomicLong();
            this.expected = -1;
        }

        /**
         * Starts the exchange. It stops reading until the request is checked, then checks it on a virtual thread.
         */
        private void start()
        {
            this.ctx.channel().config().setAutoRead(false);
            InetAddress connection = remote(this.ctx);
            InetAddress remote = HttpRequestHandler.clientAddress(connection, this.request.headers());
            String peer = this.request.headers().get(HttpHeader.PEER.getName());
            String method = this.request.method().name();
            SocialboxServer.EXECUTOR.execute(() ->
            {
                try
                {
                    TicketedRequest ticketed = TicketedRequest.data(this.request, isMultiplexed(this.ctx));
                    // Bulk bytes bind no body because the chunk is already bound to its ticket
                    this.attested = PeerAttestations.verify(peer, method, HttpRoute.DATA_GET.getPath(), null, connection);
                    if(this.mode == TransferMode.DOWNLOAD)
                    {
                        this.download(ticketed, remote);
                    }
                    else
                    {
                        this.upload(ticketed, remote);
                    }
                }
                catch(SocialboxException | CryptographyException | VerificationException e)
                {
                    this.fail(e);
                }
                catch(IllegalArgumentException e)
                {
                    this.fail(new SocialboxException(StandardError.BAD_REQUEST, "Malformed data request"));
                }
                catch(RuntimeException | IOException e)
                {
                    this.fail(SocialboxException.internal("A data request failed", e));
                }
            });
        }

        /**
         * Serves a download. Runs on a virtual thread.
         *
         * @param ticketed What the request says.
         * @param remote The client's address.
         * @throws IOException If the chunk cannot be opened.
         */
        private void download(TicketedRequest ticketed, InetAddress remote) throws IOException
        {
            DataTransfers.Permit addressPermit = PeerAttestations.within(this.attested, () -> DataTransfers.acquireAddress(remote));
            DataTransfers.Permit identityPermit = null;
            FileChannel channel = null;
            try
            {
                DataTransfers.Resolved resolved = DataTransfers.resolve(ticketed, TransferMode.DOWNLOAD);
                identityPermit = DataTransfers.acquireIdentity(resolved.session());
                Path path = resolved.target().resolveRead(resolved.ticket(), ticketed.chunk());
                if(path == null || !Files.isRegularFile(path))
                {
                    throw new SocialboxException(StandardError.TRANSFER_INVALID, "No such chunk");
                }

                channel = FileChannel.open(path, StandardOpenOption.READ);
                long size = channel.size();
                long[] span = parseRange(ticketed.range(), size);
                if(span == null)
                {
                    channel.close();
                    HttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
                    response.headers().set(HttpHeaderNames.CONTENT_RANGE, "bytes */" + size);
                    HttpUtil.setContentLength(response, 0);
                    this.respond(response, null, 0, 0, addressPermit, identityPermit);
                    return;
                }

                boolean partial = ticketed.range() != null;
                HttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, partial ? HttpResponseStatus.PARTIAL_CONTENT : HttpResponseStatus.OK);
                response.headers().set(HttpHeaderNames.CONTENT_TYPE, HttpHeaderValues.APPLICATION_OCTET_STREAM);
                response.headers().set(HttpHeaderNames.ACCEPT_RANGES, HttpHeaderValues.BYTES);
                response.headers().set(HttpHeaderNames.CACHE_CONTROL, HttpHeaderValues.NO_STORE);
                if(partial)
                {
                    response.headers().set(HttpHeaderNames.CONTENT_RANGE, "bytes " + span[0] + "-" + (span[0] + span[1] - 1) + "/" + size);
                }

                HttpUtil.setContentLength(response, span[1]);
                this.respond(response, channel, span[0], span[1], addressPermit, identityPermit);
            }
            catch(IOException | RuntimeException e)
            {
                if(channel != null)
                {
                    channel.close();
                }

                if(identityPermit != null)
                {
                    identityPermit.close();
                }

                addressPermit.close();
                throw e;
            }
        }

        /**
         * Checks an upload and starts receiving it. Runs on a virtual thread.
         *
         * @param ticketed What the request says.
         * @param remote The client's address.
         * @throws IOException If the staging file cannot be created.
         */
        private void upload(TicketedRequest ticketed, InetAddress remote) throws IOException
        {
            DataTransfers.Permit addressPermit = PeerAttestations.within(this.attested, () -> DataTransfers.acquireAddress(remote));
            DataTransfers.Permit identityPermit = null;
            try
            {
                DataTransfers.Resolved resolved = DataTransfers.resolve(ticketed, TransferMode.UPLOAD);
                identityPermit = DataTransfers.acquireIdentity(resolved.session());
                int index = ticketed.chunk();
                long expectedSize = resolved.target().expectedSize(resolved.ticket(), index);
                if(ticketed.length() != expectedSize)
                {
                    throw new SocialboxException(StandardError.CHUNK_INVALID, "Content-Length must be the chunk's exact sealed size, " + expectedSize);
                }

                Path staged = resolved.target().stagingPath(resolved.ticket(), index);
                Files.createDirectories(staged.getParent());
                FileChannel channel = FileChannel.open(staged, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                DataTransfers.Permit identity = identityPermit;
                boolean expectsContinue = HttpUtil.is100ContinueExpected(this.request);
                this.ctx.executor().execute(() ->
                {
                    this.expected = expectedSize;
                    if(this.received > expectedSize)
                    {
                        this.fail(new SocialboxException(StandardError.CHUNK_INVALID, "The body is longer than Content-Length"));
                        return;
                    }

                    if(expectsContinue)
                    {
                        this.ctx.writeAndFlush(new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.CONTINUE));
                    }

                    this.ctx.channel().config().setAutoRead(true);
                });

                // The writer drains the body to disk in order, then commits
                SocialboxServer.EXECUTOR.execute(() -> this.write(resolved, index, staged, channel, addressPermit, identity, expectedSize, ticketed.bodyHash()));
            }
            catch(IOException | RuntimeException e)
            {
                if(identityPermit != null)
                {
                    identityPermit.close();
                }

                addressPermit.close();
                throw e;
            }
        }

        /**
         * Receives a part of the body on the event loop.
         *
         * @param content The part.
         */
        private void content(HttpContent content)
        {
            boolean last = content instanceof LastHttpContent;
            if(!this.failed && !this.finished && ((this.mode == TransferMode.DOWNLOAD && content.content().isReadable()) ||
                    (content instanceof LastHttpContent end && !end.trailingHeaders().isEmpty())))
            {
                content.release();
                this.fail(new SocialboxException(StandardError.RPC_BAD_REQUEST, "A data request has no trailers, and a GET no body"));
                return;
            }

            if(this.mode == TransferMode.DOWNLOAD || this.failed || this.finished)
            {
                content.release();
                return;
            }

            ByteBuf data = content.content();
            this.received += data.readableBytes();
            if(this.expected >= 0 && this.received > this.expected)
            {
                content.release();
                this.fail(new SocialboxException(StandardError.CHUNK_INVALID, "The body is longer than Content-Length"));
                return;
            }

            if(data.isReadable())
            {
                this.buffered.addAndGet(data.readableBytes());
                this.pending.add(data.retain());
            }

            content.release();
            if(last)
            {
                this.pending.add(END);
            }

            if(!this.paused && this.buffered.get() > PAUSE_THRESHOLD)
            {
                this.paused = true;
                this.ctx.channel().config().setAutoRead(false);
            }
        }

        /**
         * Writes the body to the staging file and commits it. Runs on a virtual thread, so it checks the body against
         * the size it is given; {@code expected} belongs to the event loop and may not be set yet when a small body
         * arrived with the headers.
         *
         * @param resolved What the ticket allows.
         * @param index The chunk's index.
         * @param staged The staging file.
         * @param channel The staging file, open for writing.
         * @param addressPermit The transfer slot of the client's address.
         * @param identityPermit The transfer slot of the client's identity.
         * @param expectedSize The body's size.
         * @param bodyHash The hash of the body the proof covers.
         */
        private void write(DataTransfers.Resolved resolved, int index, Path staged, FileChannel channel, DataTransfers.Permit addressPermit,
                           DataTransfers.Permit identityPermit, long expectedSize, byte[] bodyHash)
        {
            boolean committed = false;
            try(addressPermit; identityPermit)
            {
                long written = 0;
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try(channel)
                {
                    while(true)
                    {
                        ByteBuf data = this.pending.poll(Configuration.getTransportConfiguration().idleTimeout(), TimeUnit.MILLISECONDS);
                        if(data == null)
                        {
                            throw new SocialboxException(StandardError.CHUNK_INVALID, "The body stopped arriving");
                        }

                        if(data == END)
                        {
                            break;
                        }

                        int size = data.readableBytes();
                        try
                        {
                            for(ByteBuffer part : data.nioBuffers())
                            {
                                digest.update(part);
                            }

                            while(data.isReadable())
                            {
                                written += data.readBytes(channel, written, data.readableBytes());
                            }
                        }
                        finally
                        {
                            data.release();
                        }

                        if(this.buffered.addAndGet(-size) < RESUME_THRESHOLD)
                        {
                            this.ctx.executor().execute(this::resume);
                        }

                        if(this.failed)
                        {
                            return;
                        }
                    }

                    if(written != expectedSize)
                    {
                        throw new SocialboxException(StandardError.CHUNK_INVALID, "The body is shorter than Content-Length");
                    }

                    if(!Cryptography.constantTimeEquals(digest.digest(), bodyHash))
                    {
                        throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The body is not the one the proof covers");
                    }

                    channel.force(true);
                }

                boolean stored = resolved.target().commitWrite(resolved.ticket(), index, staged);
                committed = true;
                TransientStore.barrier();
                this.respond(status(stored ? HttpResponseStatus.CREATED : HttpResponseStatus.OK), null, 0, 0, null, null);
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                this.fail(e);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            catch(IOException | GeneralSecurityException | RuntimeException e)
            {
                this.fail(SocialboxException.internal("Failed to store an uploaded chunk", e));
            }
            finally
            {
                if(!committed)
                {
                    try
                    {
                        Files.deleteIfExists(staged);
                    }
                    catch(IOException e)
                    {
                        log.warn("Failed to remove the staging file {}", staged, e);
                    }
                }

                this.drain();
            }
        }

        /**
         * Resumes reading once the writer caught up. Runs on the event loop.
         */
        private void resume()
        {
            if(this.paused && !this.failed && this.buffered.get() < RESUME_THRESHOLD)
            {
                this.paused = false;
                this.ctx.channel().config().setAutoRead(true);
            }
        }

        /**
         * Writes the response on the event loop, first the head and then the chunk's bytes if any, and finishes the
         * exchange.
         *
         * @param response The response head (or a full response).
         * @param file The chunk to stream, null for none.
         * @param offset Where in the chunk to start.
         * @param length How many bytes to send.
         * @param addressPermit The address's slot, released once written, may be null.
         * @param identityPermit The identity's slot, released once written, may be null.
         */
        private void respond(HttpResponse response, FileChannel file, long offset, long length, DataTransfers.Permit addressPermit,
                             DataTransfers.Permit identityPermit)
        {
            this.finished = true;
            this.ctx.executor().execute(() ->
            {
                if(!this.ctx.channel().isActive())
                {
                    closeQuietly(file);
                    release(addressPermit, identityPermit);
                    return;
                }

                response.headers().set(HttpHeaderNames.CONNECTION, this.keepAlive ? HttpHeaderValues.KEEP_ALIVE : HttpHeaderValues.CLOSE);
                this.ctx.write(response);
                ChannelFuture last;
                if(file == null)
                {
                    last = this.ctx.writeAndFlush(LastHttpContent.EMPTY_LAST_CONTENT);
                }
                else if(this.ctx.pipeline().get(SslHandler.class) == null && !(this.ctx.channel() instanceof QuicStreamChannel))
                {
                    // Zero copy, so the kernel moves the bytes from the file to the socket; the region closes the file. QUIC
                    // encrypts in user space, so its streams read the file in chunks like TLS
                    this.ctx.write(new DefaultFileRegion(file, offset, length));
                    last = this.ctx.writeAndFlush(LastHttpContent.EMPTY_LAST_CONTENT);
                }
                else
                {
                    try
                    {
                        last = this.ctx.writeAndFlush(new HttpChunkedInput(new ChunkedNioFile(file, offset, length, CHUNKED_READ_SIZE)));
                    }
                    catch(IOException e)
                    {
                        closeQuietly(file);
                        this.ctx.close();
                        release(addressPermit, identityPermit);
                        return;
                    }
                }

                last.addListener(future ->
                {
                    release(addressPermit, identityPermit);
                    this.done(future.isSuccess() && this.keepAlive);
                });
            });
        }

        /**
         * Answers with an error and ends the exchange. Uploads whose body was not read are answered and closed, since
         * the rest of the body cannot be told apart from the next request.
         *
         * @param error The error.
         */
        private void fail(Throwable error)
        {
            if(this.failed)
            {
                return;
            }

            this.failed = true;
            this.pending.add(END);
            boolean malformed = error instanceof SocialboxException refused && refused.getError() == StandardError.RPC_BAD_REQUEST;
            FullHttpResponse response = HttpRequestHandler.dataError(error);
            HttpUtil.setContentLength(response, response.content().readableBytes());
            this.ctx.executor().execute(() ->
            {
                this.finished = true;
                this.drain();
                if(!this.ctx.channel().isActive())
                {
                    response.release();
                    return;
                }

                boolean reusable = this.keepAlive && this.mode == TransferMode.DOWNLOAD && !malformed;
                response.headers().set(HttpHeaderNames.CONNECTION, reusable ? HttpHeaderValues.KEEP_ALIVE : HttpHeaderValues.CLOSE);
                this.ctx.writeAndFlush(response).addListener(future -> this.done(future.isSuccess() && reusable));
            });
        }

        /**
         * Ends the exchange on the event loop, after which the connection takes the next request or closes.
         *
         * @param reuse Whether the connection stays open.
         */
        private void done(boolean reuse)
        {
            if(DataRequestHandler.this.exchange == this)
            {
                DataRequestHandler.this.exchange = null;
            }

            if(reuse)
            {
                this.ctx.channel().config().setAutoRead(true);
                this.ctx.read();
            }
            else
            {
                this.ctx.close();
            }
        }

        /**
         * Aborts the exchange when the connection closes.
         */
        private void abort()
        {
            this.failed = true;
            this.pending.add(END);
        }

        /**
         * Releases buffered body parts the writer no longer takes.
         */
        private void drain()
        {
            ByteBuf data;
            while((data = this.pending.poll()) != null)
            {
                if(data != END)
                {
                    data.release();
                }
            }
        }
    }

    /**
     * Returns what a byte range of a chunk covers.
     *
     * @param range The Range header, {@code bytes=first-last} or {@code bytes=first-}, null for the whole chunk.
     * @param size The chunk's size.
     * @return The offset and length, or null if the range cannot be satisfied.
     */
    static long[] parseRange(String range, long size)
    {
        if(range == null)
        {
            return new long[]{0, size};
        }

        int dash = range.indexOf('-');
        long start = Long.parseLong(range, "bytes=".length(), dash, 10);
        long end = dash == range.length() - 1 ? size - 1 : Math.min(Long.parseLong(range.substring(dash + 1)), size - 1);
        return start >= size || end < start ? null : new long[]{start, end - start + 1};
    }

    /**
     * Builds a body-less response.
     *
     * @param status The status.
     * @return The response.
     */
    private static HttpResponse status(HttpResponseStatus status)
    {
        HttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, status);
        HttpUtil.setContentLength(response, 0);
        return response;
    }

    /**
     * Releases transfer slots.
     *
     * @param permits The permits, may be null.
     */
    private static void release(DataTransfers.Permit... permits)
    {
        for(DataTransfers.Permit permit : permits)
        {
            if(permit != null)
            {
                permit.close();
            }
        }
    }

    /**
     * Closes a file, ignoring errors.
     *
     * @param file The file, may be null.
     */
    private static void closeQuietly(FileChannel file)
    {
        if(file == null)
        {
            return;
        }

        try
        {
            file.close();
        }
        catch(IOException e)
        {
            log.debug("Failed to close a chunk", e);
        }
    }
}
