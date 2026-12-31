package com.gpd.remoting.transport.netty4;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;

import java.net.InetSocketAddress;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.transport.AbstractChannel;

/**
 * NettyChannel.
 * 
 */
final class NettyChannel extends AbstractChannel {

  private static final Logger logger = LoggerFactory.getLogger(NettyChannel.class);

  // Cache wrappers by their underlying Netty channel so two successive connections to the
  // same peer have distinct remoting identities.
  private static final ConcurrentMap<Channel, NettyChannel> channelMap =
      new ConcurrentHashMap<Channel, NettyChannel>();

  // The wrapped channel stays fixed even if the owning client subsequently reconnects to
  // the same server.
  private final Channel channel;

  private NettyChannel(Channel channel, URL url, ChannelHandler handler) {
    super(url, handler);
    if (channel == null) {
      throw new IllegalArgumentException("netty channel == null;");
    }
    this.channel = channel;
  }

  /**
   * Returns the existing remoting wrapper or adapts a new Netty channel.
   * Active channels share a cached wrapper. An inactive channel can still get a temporary
   * wrapper for disconnect or error callbacks.
   * @param ch underlying channel, or null if the transport has no channel
   * @param url remoting endpoint configuration used on a cache miss
   * @param handler remoting callback delegate used on a cache miss
   */
  static NettyChannel getOrAddChannel(Channel ch, URL url, ChannelHandler handler) {
    if (ch == null) {
      return null;
    }
    NettyChannel ret = channelMap.get(ch);
    if (ret == null) {
      NettyChannel nc = new NettyChannel(ch, url, handler);
      if (ch.isActive()) {
        // Resolve wrapper creation races by taking the existing entry if another caller
        // registered a wrapper for the same active channel.
        ret = channelMap.putIfAbsent(ch, nc);
      }
      if (ret == null) {
        ret = nc;
      }
    }
    return ret;
  }

  /**
   * Evicts the wrapper only when the underlying channel is inactive.
   * Pipeline callbacks use this after dispatch to clear wrappers for closed connections.
   */
  static void removeChannelIfDisconnected(Channel ch) {
    if (ch != null && !ch.isActive()) {
      channelMap.remove(ch);
    }
  }

  @Override
  public InetSocketAddress getLocalAddress() {
    return (InetSocketAddress) channel.localAddress();
  }

  @Override
  public InetSocketAddress getRemoteAddress() {
    return (InetSocketAddress) channel.remoteAddress();
  }

  /**
   * Reports Netty's active channel state, which is also used when deciding whether the
   * wrapper belongs in the cache.
   */
  @Override
  public boolean isConnected() {
    return channel.isActive();
  }

  /**
   * Writes and flushes the payload through the Netty pipeline.
   * @param sent true to wait for the write future, false to return after submission and
   * any immediately visible failure
   * @throws RemotingException if the write fails or the completion wait reports a timeout
   */
  @Override
  public void send(Object message, boolean sent) throws RemotingException {
    boolean success = true;
    int timeout = 0;
    try {
      ChannelFuture future = channel.writeAndFlush(message);
      if (sent) {
        timeout = getUrl().getPositiveParameter(Constants.TIMEOUT_KEY, Constants.DEFAULT_TIMEOUT);
        // The sync step waits for completion and can surface a write failure before the
        // timed await is reached.
        success = future.syncUninterruptibly().await(timeout);
      }
      // Check for a failure that the future already exposes, including in the asynchronous
      // path.
      Throwable cause = future.cause();
      if (cause != null) {
        throw cause;
      }
    } catch (Throwable e) {
      throw new RemotingException("Failed to send message " + message + " to " + getRemoteAddress()
          + ", cause: " + e.getMessage(), e);
    }

    if (!success) {
      throw new RemotingException("Failed to send message " + message + " to " + getRemoteAddress()
          + "in timeout(" + timeout + "ms) limit");
    }
  }

  /**
   * Closes the underlying channel and waits for Netty's close operation.
   * Cache cleanup is attempted here for an already inactive channel and again from
   * pipeline events when the channel becomes inactive.
   */
  @Override
  public void close() {
    try {
      removeChannelIfDisconnected(channel);
    } catch (Exception e) {
      logger.warn(e.getMessage(), e);
    }
    try {
      if (logger.isInfoEnabled()) {
        logger.info("Close netty channel " + channel);
      }
      channel.close().syncUninterruptibly();
    } catch (Exception e) {
      logger.warn(e.getMessage(), e);
    }
  }

  /**
   * Derives the wrapper's hash from the underlying channel, matching the equality rule.
   */
  @Override
  public int hashCode() {
    final int prime = 31;
    int result = 1;
    result = prime * result + (channel.hashCode());
    return result;
  }

  /**
   * Treats wrappers over the same Netty channel as equal even when one was created outside
   * the cache for an inactive event.
   */
  @Override
  public boolean equals(Object obj) {
    if (this == obj) return true;
    if (obj == null) return false;
    if (getClass() != obj.getClass()) return false;
    NettyChannel other = (NettyChannel) obj;
    return channel.equals(other.channel);
  }

  @Override
  public String toString() {
    return "NettyChannel [channel=" + channel + "]";
  }

}
