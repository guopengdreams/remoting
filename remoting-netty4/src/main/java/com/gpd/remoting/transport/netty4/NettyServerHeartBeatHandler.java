package com.gpd.remoting.transport.netty4;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.common.Constants;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.Response;

/**
 * Uses Netty idle events to send liveness probes and close sockets when the peer remains
 * silent.
 */
public class NettyServerHeartBeatHandler extends ChannelDuplexHandler {
  private static final Logger logger = LoggerFactory.getLogger(NettyServerHeartBeatHandler.class);

  /**
   * Consumes heartbeat replies before they reach request handling.
   * The marker in the response result identifies a heartbeat reply without a pending
   * future.
   */
  @Override
  public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
    if (msg instanceof Response && Constants.PING_MESSAGE.equals(((Response) msg).getResult())) {
      logger
          .info("<!-- server recevie heart beat from [" + ctx.channel().remoteAddress() + "] -->");
    } else {
      ctx.fireChannelRead(msg);
    }
  }

  /**
   * Responds to idle events from the upstream IdleStateHandler.
   * Other user events continue along the pipeline.
   */
  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
    if (evt instanceof IdleStateEvent) {
      IdleStateEvent e = (IdleStateEvent) evt;
      if (e.state() == IdleState.READER_IDLE) {
        // Read inactivity indicates the peer has stopped sending. Closing also triggers
        // normal disconnect processing.
        ctx.close();
      } else if (e.state() == IdleState.WRITER_IDLE) {
        logger.info("<!-- server send heart beat to [" + ctx.channel().remoteAddress() + "] -->");
        // Write inactivity is an opportunity to send a probe. Write through this context
        // so the probe passes through the encoder.
        Request req = new Request();
        req.setData(Constants.PING_MESSAGE);
        ctx.writeAndFlush(req);
      }
    } else {
      ctx.fireUserEventTriggered(evt);
    }
  }
}
