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

package net.nosial.socialbox.client.transports;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.function.LongConsumer;

final class CappedBody implements HttpResponse.BodySubscriber<byte[]>
{
    private static final int INITIAL_CAPACITY = 64 * 1024;

    private final CompletableFuture<byte[]> body = new CompletableFuture<>();
    private final ByteArrayOutputStream buffer;
    private final int maxSize;
    private final LongConsumer received;
    private Flow.Subscription subscription;

    /**
     * Creates the reader.
     *
     * @param maxSize The largest size the body may have.
     * @param received Told each piece's size.
     */
    CappedBody(int maxSize, LongConsumer received)
    {
        this.buffer = new ByteArrayOutputStream(Math.min(maxSize, INITIAL_CAPACITY));
        this.maxSize = maxSize;
        this.received = received;
    }

    /**
     * Returns a body handler that reads every response, whatever its status, up to a size.
     *
     * @param maxSize The largest size a body may have.
     * @return The handler.
     */
    static HttpResponse.BodyHandler<byte[]> handler(int maxSize)
    {
        return info -> new CappedBody(maxSize, ignored -> {});
    }

    @Override
    public CompletionStage<byte[]> getBody()
    {
        return this.body;
    }

    @Override
    public void onSubscribe(Flow.Subscription subscription)
    {
        this.subscription = subscription;
        subscription.request(Long.MAX_VALUE);
    }

    @Override
    public void onNext(List<ByteBuffer> items)
    {
        for(ByteBuffer item : items)
        {
            if(this.body.isDone())
            {
                return;
            }

            int length = item.remaining();
            if(length > this.maxSize - this.buffer.size())
            {
                this.subscription.cancel();
                this.body.completeExceptionally(new IOException("The response is larger than " + this.maxSize + " bytes"));
                return;
            }

            byte[] piece = new byte[length];
            item.get(piece);
            this.buffer.writeBytes(piece);
            this.received.accept(length);
        }
    }

    @Override
    public void onError(Throwable throwable)
    {
        this.body.completeExceptionally(throwable);
    }

    @Override
    public void onComplete()
    {
        this.body.complete(this.buffer.toByteArray());
    }
}
