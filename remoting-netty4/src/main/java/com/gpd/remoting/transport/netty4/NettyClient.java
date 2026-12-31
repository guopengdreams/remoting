package com.gpd.remoting.transport.netty4;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.serialization.ClassResolvers;
import io.netty.handler.codec.serialization.ObjectDecoder;
import io.netty.handler.codec.serialization.ObjectEncoder;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.utils.NamedThreadFactory;
import com.gpd.remoting.common.utils.NetUtils;
import com.gpd.remoting.transport.AbstractClient;

/**
 * 数据传递使用Object，数据编解码使用系统预定义的ObjectDecoder、ObjectEncoder.<br/>
 * 客户端连接使用长连接，需要自己处理重连和心跳回复<br/>
 */
public final class NettyClient extends AbstractClient {
  private static final Logger logger = LoggerFactory.getLogger(NettyClient.class);
  private volatile Channel channel; // volatile, please copy reference to use
  // Retain the configured bootstrap for reconnect attempts so each new socket gets the
  // same pipeline and options.
  private Bootstrap bootstrap;

  // All Netty clients share daemon I/O workers. Closing a single client therefore leaves
  // the group available for other connections.
  private static final EventLoopGroup WORKER_GROUP = new NioEventLoopGroup(
      Constants.DEFAULT_IO_THREADS, new NamedThreadFactory("NettyClientTCPWorker", true));

  /**
   * Creates and connects a Netty client using the lifecycle in AbstractClient.
   * @param url remote endpoint and timeouts
   * @param handler application event delegate
   * @throws RemotingException if the client cannot start and connect
   */
  public NettyClient(final URL url, final ChannelHandler handler) throws RemotingException {
    super(url, handler);
  }

  /**
   * Configures sockets and the pipeline to use for both the initial connection and
   * subsequent reconnects.
   */
  @Override
  protected void doOpen() throws Exception {
    bootstrap = new Bootstrap();
    bootstrap.group(WORKER_GROUP);
    bootstrap.channel(NioSocketChannel.class);
    bootstrap.option(ChannelOption.SO_KEEPALIVE, true);
    bootstrap.option(ChannelOption.TCP_NODELAY, true);
    // The bootstrap applies its own connect option from the general timeout setting. The
    // wait around the connection future uses the separate connect timeout.
    bootstrap.option(ChannelOption.CONNECT_TIMEOUT_MILLIS,
        getUrl().getPositiveParameter(Constants.TIMEOUT_KEY, Constants.DEFAULT_TIMEOUT));
    final NettyClientHandler nettyClientHandler = new NettyClientHandler(getUrl(), this);
    bootstrap.handler(new ChannelInitializer<SocketChannel>() {
      @Override
      public void initChannel(SocketChannel ch) {
        // Decode serialized objects before checking heartbeat messages. Handle remaining
        // responses through the application-facing adapter.
        ChannelPipeline channelPipeline = ch.pipeline();
        channelPipeline.addLast("encoderObject", new ObjectEncoder());
        channelPipeline.addLast(
            "decoderObject",
            // Limit inbound serialized objects to one MiB and use the initializer's class
            // loader for resolution.
            new ObjectDecoder(1024 * 1024, ClassResolvers.cacheDisabled(this.getClass()
                .getClassLoader())));
        channelPipeline.addLast("decoderHeartBeat", new NettyClientHeartBeatHandler());
        channelPipeline.addLast("handler", nettyClientHandler);
      }
    });
  }

  /**
   * Connects with the configured wait budget and publishes a replacement channel after
   * successful completion.
   * Preserves the asynchronous failure cause when Netty reports one.
   */
  @Override
  protected void doConnect() throws Exception {
    long start = System.currentTimeMillis();
    ChannelFuture future = bootstrap.connect(getConnectAddress());
    try {
      boolean ret =
          future.awaitUninterruptibly(
              getUrl().getPositiveParameter(Constants.CONNECT_TIMEOUT_KEY,
                  Constants.DEFAULT_CONNECT_TIMEOUT), TimeUnit.MILLISECONDS);
      if (ret && future.isSuccess()) {
        // Keep one connection published at a time. Close the previous socket before making
        // the replacement visible to senders.
        Channel newChannel = future.channel();
        // 关闭旧的连接
        Channel oldChannel = this.channel; // copy reference
        if (oldChannel != null) {
          if (logger.isInfoEnabled()) {
            logger.info("Close old netty channel " + oldChannel + " on create new netty channel "
                + newChannel);
          }
          oldChannel.close().syncUninterruptibly();
        }
        this.channel = newChannel;
      } else if (future.cause() != null) {
        throw new RemotingException("client(url: " + getUrl() + ") failed to connect to server "
            + getRemoteAddress() + ", error message is:" + future.cause().getMessage(),
            future.cause());
      } else {
        throw new RemotingException("client(url: "
            + getUrl()
            + ") failed to connect to server "
            + getRemoteAddress()
            + " client-side timeout "
            + getUrl().getPositiveParameter(Constants.CONNECT_TIMEOUT_KEY,
                Constants.DEFAULT_CONNECT_TIMEOUT) + "ms (elapsed: "
            + (System.currentTimeMillis() - start) + "ms) from netty client "
            + NetUtils.getLocalHost());
      }
    } finally {
      if (!isConnected()) {
        // Cancel a remaining connection attempt when no active channel was established.
        future.cancel(true);
      }
    }
  }

  /**
   * Returns the remoting wrapper for the current active socket.
   * A single volatile read keeps the activity check and wrapper lookup on the same socket.
   */
  @Override
  protected com.gpd.remoting.Channel getChannel() {
    Channel c = channel;
    if (c == null || !c.isActive()) return null;
    return NettyChannel.getOrAddChannel(c, getUrl(), this);
  }

  @Override
  // The bootstrap's worker group is shared by all clients. Per-client socket cleanup
  // happens in the base disconnect path.
  protected void doClose() throws Throwable {
    // WORKER_GROUP.shutdownGracefully()
  }

  @Override
  // No additional per-socket resources are owned here beyond the channel closed by the
  // base client.
  protected void doDisConnect() throws Throwable {

  }
}
