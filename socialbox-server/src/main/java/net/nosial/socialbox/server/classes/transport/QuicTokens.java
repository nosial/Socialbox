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
import io.netty.handler.codec.quic.Quic;
import io.netty.handler.codec.quic.QuicTokenHandler;
import net.nosial.socialbox.classes.cryptography.Cryptography;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.LongSupplier;

public final class QuicTokens implements QuicTokenHandler
{
    static final long LIFETIME = 30_000;
    private static final int MAC_LENGTH = 16;
    private static final int PREFIX = Long.BYTES + MAC_LENGTH;

    private final byte[] key;
    private final LongSupplier clock;

    /**
     * Creates the token handler.
     *
     * @param key The MAC key.
     * @param clock The clock (ms).
     */
    public QuicTokens(byte[] key, LongSupplier clock)
    {
        this.key = key.clone();
        this.clock = clock;
    }

    @Override
    public boolean writeToken(ByteBuf out, ByteBuf dcid, InetSocketAddress address)
    {
        byte[] id = new byte[dcid.readableBytes()];
        dcid.getBytes(dcid.readerIndex(), id);
        long time = this.clock.getAsLong();
        out.writeLong(time).writeBytes(this.mac(time, address, id)).writeBytes(id);
        return true;
    }

    @Override
    public int validateToken(ByteBuf token, InetSocketAddress address)
    {
        int length = token.readableBytes();
        if(length < PREFIX || length > this.maxTokenLength())
        {
            return -1;
        }

        int start = token.readerIndex();
        long time = token.getLong(start);
        long age = this.clock.getAsLong() - time;
        if(age < 0 || age > LIFETIME)
        {
            return -1;
        }

        byte[] mac = new byte[MAC_LENGTH];
        token.getBytes(start + Long.BYTES, mac);
        byte[] id = new byte[length - PREFIX];
        token.getBytes(start + PREFIX, id);
        return Cryptography.constantTimeEquals(mac, this.mac(time, address, id)) ? PREFIX : -1;
    }

    @Override
    public int maxTokenLength()
    {
        return PREFIX + Quic.MAX_CONN_ID_LEN;
    }

    /**
     * Returns the truncated MAC over a token's time, address and connection id.
     *
     * @param time When the token was made (ms).
     * @param address The client's address.
     * @param id The connection id.
     * @return The MAC.
     */
    private byte[] mac(long time, InetSocketAddress address, byte[] id)
    {
        byte[] ip = address.getAddress() == null ? new byte[0] : address.getAddress().getAddress();
        ByteBuffer data = ByteBuffer.allocate(Long.BYTES + 1 + ip.length + Integer.BYTES + id.length);
        data.putLong(time).put((byte) ip.length).put(ip).putInt(address.getPort()).put(id);
        return Arrays.copyOf(Cryptography.hmac(this.key, data.array()), MAC_LENGTH);
    }
}
