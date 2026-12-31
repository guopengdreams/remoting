package com.gpd.remoting.transport.netty4;

import io.netty.channel.ChannelHandlerAdapter;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandler;
import io.netty.channel.ChannelOutboundHandler;
import io.netty.channel.ChannelPromise;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.utils.NetUtils;
import com.gpd.remoting.exchange.DefaultFuture;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.Response;

/**
 * NettyClientHandler
 * 
 */
@io.netty.channel.ChannelHandler.Sharable
public class NettyClientHandler extends ChannelHandlerAdapter
    implements
      ChannelOutboundHandler,
      ChannelInboundHandler {
  // <ip:port,channel>
  // The sharable handler can receive events from more than one channel, so the remote-
  // address index is concurrent.
  private final Map<String, Channel> channels = new ConcurrentHashMap<String, Channel>();

  // Pass the same endpoint configuration into wrappers created from this pipeline's Netty
  // events.
  private final URL url;

  // The delegate receives remoting events. Untranslated Netty events continue along the
  // pipeline through the context.
  private final ChannelHandler handler;

  /**
   * Binds the pipeline adapter to its remoting endpoint and callback target.
   * @param url configuration used for remoting channel wrappers
   * @param handler delegate to receive translated events
   * @throws IllegalArgumentException if either dependency is missing
   */
  public NettyClientHandler(URL url, ChannelHandler handler) {
    if (url == null) {
      throw new IllegalArgumentException("url == null");
    }
    if (handler == null) {
      throw new IllegalArgumentException("handler == null");
    }
    this.url = url;
    this.handler = handler;
  }

  /**
   * Exposes the live registry keyed by numeric remote address and port.
   * Connection callbacks maintain the map as sockets become active or inactive.
   */
  public Map<String, Channel> getChannels() {
    return channels;
  }

  @Override
  public void bind(ChannelHandlerContext ctx, SocketAddress socketAddress,
      ChannelPromise channelPromise) throws Exception {
    ctx.bind(socketAddress, channelPromise);
  }

  @Override
  public void connect(ChannelHandlerContext ctx, SocketAddress remoteAddress,
      SocketAddress localAddress, ChannelPromise promise) throws Exception {
    ctx.connect(remoteAddress, localAddress, promise);
  }

  /**
   * Registers the connection before delivering the connected callback.
   * This ordering lets callback code look up the channel as soon as it is notified.
   */
  @Override
  public void channelActive(ChannelHandlerContext ctx) throws Exception {

    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      if (channel != null) {
        // Index the new channel under its resolved remote socket address, which is also
        // the key used during disconnect.
        channels.put(NetUtils.toAddressString((InetSocketAddress) ctx.channel().remoteAddress()),
            channel);
      }
      handler.connected(channel);
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }
  }

  @Override
  public void disconnect(io.netty.channel.ChannelHandlerContext ctx,
      io.netty.channel.ChannelPromise channelPromise) throws java.lang.Exception {
    ctx.disconnect(channelPromise);
  }

  /**
   * Removes the connection from the address index before notifying the delegate.
   * The remoting wrapper is still available during the callback for endpoint context.
   */
  @Override
  public void channelInactive(ChannelHandlerContext ctx) throws Exception {

    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      channels.remove(NetUtils.toAddressString((InetSocketAddress) ctx.channel().remoteAddress()));
      handler.disconnected(channel);
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }
  }

  /**
   * Delivers response messages and completes their correlated futures.
   * The handler invokes the application's receive callback before handing the response to
   * the pending request registry.
   * Heartbeat requests are handled earlier by the heartbeat decoder.
   */
  @Override
  public void channelRead(io.netty.channel.ChannelHandlerContext ctx, Object msg)
      throws java.lang.Exception {

    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      if (msg instanceof Response) {// 其他情况都视作客户端请求，服务端响应
        handler.received(channel, msg);
        // 异步返回给客户端
        DefaultFuture.received(channel, (Response) msg);
      }
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }

  }

  /**
   * Submits and flushes an outbound request before delivering the sent callback.
   * The request ID is then used to mark the pending exchange as sent. This timestamp
   * distinguishes send timeouts from waits for a reply.
   */
  @Override
  public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
    // Reuse the original promise so Netty callers observe the status of this outbound
    // write.
    ctx.writeAndFlush(msg, promise);
    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      handler.sent(channel, msg);
      // 标记请求已经发送，等待服务器返回
      // The send timestamp records passage through the outbound handler and is independent
      // of whether the promise has completed.
      DefaultFuture.sent(channel, (Request) msg);
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }
  }

  /**
   * Delivers the original failure with the remoting wrapper for its socket.
   * An inactive wrapper is removed even when the delegate throws while handling the
   * exception.
   */
  @Override
  public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      handler.caught(channel, cause);
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }
  }


  @Override
  public void close(ChannelHandlerContext ctx, ChannelPromise channelPromise) throws Exception {
    ctx.close(channelPromise);
  }

  @Override
  public void deregister(ChannelHandlerContext ctx, ChannelPromise channelPromise) throws Exception {
    ctx.deregister(channelPromise);
  }

  @Override
  // The methods below pass raw I/O and lifecycle events through the Netty pipeline because
  // they have no remoting callback counterpart.
  public void read(ChannelHandlerContext channelHandlerContext) throws Exception {
    channelHandlerContext.read();
  }

  @Override
  public void channelRegistered(ChannelHandlerContext ctx) throws Exception {
    ctx.fireChannelRegistered();
  }

  @Override
  public void channelUnregistered(ChannelHandlerContext ctx) throws Exception {
    ctx.fireChannelUnregistered();
  }

  @Override
  public void channelReadComplete(ChannelHandlerContext ctx) throws Exception {
    ctx.fireChannelReadComplete();
  }

  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object o) throws Exception {
    ctx.fireUserEventTriggered(o);
  }

  @Override
  public void channelWritabilityChanged(ChannelHandlerContext ctx) throws Exception {
    ctx.fireChannelWritabilityChanged();
  }

  @Override
  public void flush(ChannelHandlerContext ctx) throws Exception {
    ctx.flush();
  }

}
