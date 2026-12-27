package net.nosial.socialbox.server.classes.transport;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.abstracts.AbstractStreamingHandler;

public final class TcpFrameHandler extends AbstractStreamingHandler<ByteBuf>
{
    /**
     * Creates the handler.
     */
    public TcpFrameHandler()
    {
        super(TransportType.TCP);
    }

    @Override
    protected byte[] frame(ByteBuf message)
    {
        return ByteBufUtil.getBytes(message);
    }
}
