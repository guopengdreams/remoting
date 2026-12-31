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
import com.gpd.remoting.exchange.Request;

/**
 * NettyServerHandler
 * 
 */
@io.netty.channel.ChannelHandler.Sharable
public class NettyServerHandler extends ChannelHandlerAdapter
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
  public NettyServerHandler(URL url, ChannelHandler handler) {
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
        // Use the numeric address string so a lookup can match regardless of the original
        // hostname used to reach the peer.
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
      // Update the index first so server-side disconnect logic can observe the number of
      // remaining channels.
      channels.remove(NetUtils.toAddressString((InetSocketAddress) ctx.channel().remoteAddress()));
      handler.disconnected(channel);
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }
  }

  /**
   * Hands incoming remoting requests to the application delegate.
   * Responses such as heartbeat replies are handled earlier in the pipeline. This adapter
   * only delivers Request messages.
   */
  @Override
  public void channelRead(io.netty.channel.ChannelHandlerContext ctx, Object msg)
      throws java.lang.Exception {
    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      // Forward the decoded request together with its connection so the application can
      // reply on the same channel.
      if (msg instanceof Request) {
        handler.received(channel, msg);
      }
    } finally {
      NettyChannel.removeChannelIfDisconnected(ctx.channel());
    }

  }

  /**
   * Flushes an outbound message using the caller's promise and emits the remoting sent
   * notification.
   * The callback runs after the write is submitted, independently of write completion.
   */
  @Override
  public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
    // The promise carries Netty write completion independently of the remoting callback.
    ctx.writeAndFlush(msg, promise);
    NettyChannel channel = NettyChannel.getOrAddChannel(ctx.channel(), url, handler);
    try {
      handler.sent(channel, msg);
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
