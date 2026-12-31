package com.gpd.remoting.transport.netty4;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

import com.gpd.remoting.common.Constants;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.Response;


/**
 * Answers server heartbeat requests before business responses reach the remoting client
 * handler.
 */
public class NettyClientHeartBeatHandler extends ChannelInboundHandlerAdapter {
  /**
   * Consumes requests carrying the heartbeat marker and sends a response with the same
   * marker.
   * All other decoded objects continue to the downstream handler.
   */
  @Override
  public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
    if (msg instanceof Request && Constants.PING_MESSAGE.equals(((Request) msg).getData())) {
      // The server recognizes the heartbeat reply by its result marker, so this reply does
      // not need a request correlation ID.
      Response resp = new Response();
      resp.setResult(Constants.PING_MESSAGE);
      ctx.writeAndFlush(resp);
    } else {
      ctx.fireChannelRead(msg);
    }
  }

}
