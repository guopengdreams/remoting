package com.gpd.remoting.transport.netty4;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.serialization.ClassResolvers;
import io.netty.handler.codec.serialization.ObjectDecoder;
import io.netty.handler.codec.serialization.ObjectEncoder;
import io.netty.handler.timeout.IdleStateHandler;

import java.net.InetSocketAddress;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.Server;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.utils.NamedThreadFactory;
import com.gpd.remoting.common.utils.NetUtils;
import com.gpd.remoting.transport.AbstractServer;

/**
 * Netty implementation of a remoting listener and its accepted connections.
 * The listening socket, child channel registry, and two I/O event-loop groups are owned by
 * this server.
 */
public final class NettyServer extends AbstractServer implements Server {
  private static final Logger logger = LoggerFactory.getLogger(NettyServer.class);
  private Map<String, Channel> channels; // <ip:port, channel>
  // The listening channel is separate from the accepted child connections tracked by the
  // server handler.
  private io.netty.channel.Channel channel;
  // The listener and its child sockets use different groups so the accept loop stays
  // independent of child I/O.
  private EventLoopGroup bossGroup;
  private EventLoopGroup workerGroup;

  /**
   * Starts the listener as part of the base server constructor.
   * @param url listening endpoint and server options
   * @param handler delegate for remoting channel events
   * @throws RemotingException when transport startup reports an error
   */
  public NettyServer(URL url, ChannelHandler handler) throws RemotingException {
    super(url, handler);
  }

  /**
   * Sets up the listener and installs a pipeline for every accepted socket.
   * The boss loop accepts connections and the worker loops service accepted channels.
   */
  @Override
  protected void doOpen() throws Throwable {
    ServerBootstrap bootstrap = new ServerBootstrap();
    final NettyServerHandler nettyServerHandler = new NettyServerHandler(getUrl(), this);
    // Keep the handler's live registry so callbacks and public lookups observe the same
    // child connections.
    channels = nettyServerHandler.getChannels();
    bossGroup = new NioEventLoopGroup(1, (new NamedThreadFactory("NettyServerBoss", true)));
    workerGroup =
        new NioEventLoopGroup(Runtime.getRuntime().availableProcessors() + 1,
            new NamedThreadFactory("NettyServerWorker", true));
    bootstrap.group(bossGroup, workerGroup).channel(NioServerSocketChannel.class);
    bootstrap.childOption(ChannelOption.TCP_NODELAY, false);
    bootstrap.childHandler(new ChannelInitializer<SocketChannel>() {
      @Override
      public void initChannel(SocketChannel ch) {
        // Decode objects before heartbeat handling. Idle events drive the heartbeat
        // handler, and ordinary requests continue to the server adapter.
        ChannelPipeline channelPipeline = ch.pipeline();
        channelPipeline.addLast("encoderObject", new ObjectEncoder());
        channelPipeline.addLast(
            "decoderObject",
            // Limit decoded objects to one MiB and cache resolved classes weakly for
            // repeated deserialization.
            new ObjectDecoder(1024 * 1024, ClassResolvers.weakCachingConcurrentResolver(this
                .getClass().getClassLoader())));
        channelPipeline.addLast("idleStateHandler", new IdleStateHandler(
            Constants.READER_IDLE_TIME_SECONDS, Constants.WRITER_IDLE_TIME_SECONDS, 0));
        channelPipeline.addLast("decoderHeartBeat", new NettyServerHeartBeatHandler());
        channelPipeline.addLast("handler", nettyServerHandler);
      }
    });

    // bind
    ChannelFuture channelFuture = bootstrap.bind(getBindAddress());
    // Wait for the bind operation to finish before publishing the listening channel.
    channelFuture.awaitUninterruptibly();
    channel = channelFuture.channel();
  }

  /**
   * Closes the listener, then accepted channels, and requests shutdown of the event loops.
   * Each stage handles failures so later cleanup can still run.
   */
  @Override
  protected void doClose() throws Throwable {
    try {
      if (channel != null) {
        // unbind.
        channel.close().syncUninterruptibly();
      }
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }

    try {
      // Use a snapshot because closing a child can trigger events that remove it from the
      // live registry.
      Collection<Channel> channels = getChannels();
      if (channels != null && channels.size() > 0) {
        for (Channel channel : channels) {
          try {
            channel.close();
          } catch (Throwable e) {
            logger.warn(e.getMessage(), e);
          }
        }
      }
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }

    try {
      // and then shutdown the thread pools
      if (bossGroup != null) {
        bossGroup.shutdownGracefully();
      }
      if (workerGroup != null) {
        workerGroup.shutdownGracefully();
      }
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }

    try {
      if (channels != null) {
        channels.clear();
      }
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }
  }

  /**
   * Returns a snapshot of connected children and prunes inactive entries while scanning
   * the registry.
   * The returned collection can be traversed independently of later connection changes.
   */
  @Override
  public Collection<Channel> getChannels() {
    Collection<Channel> chs = new HashSet<Channel>();
    for (Channel channel : this.channels.values()) {
      if (channel.isConnected()) {
        chs.add(channel);
      } else {
        channels.remove(NetUtils.toAddressString(channel.getRemoteAddress()));
      }
    }
    return chs;
  }

  /**
   * Looks up an accepted child using the same numeric address and port key used at
   * registration.
   * @return the registered remoting channel, or null if the key is absent
   */
  @Override
  public Channel getChannel(InetSocketAddress remoteAddress) {
    return channels.get(NetUtils.toAddressString(remoteAddress));
  }

  /**
   * Uses the listening channel's Netty registration state as the server's bound indicator.
   */
  @Override
  public boolean isBound() {
    return channel.isRegistered();
  }

}
