package net.nosial.socialbox.server.classes.transport;

import io.netty.buffer.ByteBufUtil;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.abstracts.AbstractStreamingHandler;

public final class WebSocketFrameHandler extends AbstractStreamingHandler<BinaryWebSocketFrame>
{
    /**
     * Creates the handler.
     */
    public WebSocketFrameHandler()
    {
        super(TransportType.WEBSOCKET);
    }

    @Override
    protected byte[] frame(BinaryWebSocketFrame message)
    {
        return ByteBufUtil.getBytes(message.content());
    }
}
