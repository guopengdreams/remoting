package com.gpd.remoting.transport;

import java.net.InetSocketAddress;
import java.util.Collection;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.Server;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.utils.ExecutorUtil;
import com.gpd.remoting.common.utils.NetUtils;
import com.gpd.remoting.transport.dispatcher.WrappedChannelHandler;

/**
 * AbstractServer
 */
public abstract class AbstractServer extends AbstractPeer implements Server {
  private static final Logger logger = LoggerFactory.getLogger(AbstractServer.class);
  // Keep the configured address for endpoint reporting. The socket can bind to a different
  // interface when the configured host is local or unspecified.
  private final InetSocketAddress localAddress;
  private final InetSocketAddress bindAddress;
  // A positive value caps the number of connections. Zero or a negative value disables
  // this check.
  private final int accepts;
  ExecutorService executor;

  /**
   * Computes the reported and bind addresses, then opens the transport with those values
   * available to the subclass.
   * @param url server address and connection limits
   * @param handler callback delegate, optionally with an executor owned by the server
   * @throws RemotingException if opening the transport fails
   */
  public AbstractServer(URL url, ChannelHandler handler) throws RemotingException {
    super(url, handler);
    localAddress = getUrl().toInetSocketAddress();
    String host =
        // Bind on all local interfaces when the configured host is an alias that does not
        // select a specific advertised interface.
        NetUtils.isInvalidLocalHost(getUrl().getHost()) ? NetUtils.ANYHOST : getUrl().getHost();
    bindAddress = new InetSocketAddress(host, getUrl().getPort());
    this.accepts = url.getParameter(Constants.ACCEPTS_KEY, Constants.DEFAULT_ACCEPTS);

    try {
      doOpen();
      if (logger.isInfoEnabled()) {
        logger.info("Start " + getClass().getSimpleName() + " bind " + getBindAddress()
            + ", export " + getLocalAddress());
      }
    } catch (Throwable t) {
      throw new RemotingException("Failed to bind " + getClass().getSimpleName() + " on "
          + getLocalAddress() + ", cause: " + t.getMessage(), t);
    }

    if (handler instanceof WrappedChannelHandler) {
      executor = ((WrappedChannelHandler) handler).getExecutor();
    }
  }

  /**
   * Starts listening on the bind address prepared by the base constructor.
   */
  protected abstract void doOpen() throws Throwable;

  /**
   * Releases the listening socket and transport-managed resources after executor shutdown
   * is requested.
   */
  protected abstract void doClose() throws Throwable;

  /**
   * Broadcasts a message to the connected channels returned by the transport.
   * @param sent whether each channel should wait for its send to complete
   */
  @Override
  public void send(Object message, boolean sent) throws RemotingException {
    Collection<Channel> channels = getChannels();
    for (Channel channel : channels) {
      if (channel.isConnected()) {
        channel.send(message, sent);
      }
    }
  }

  /**
   * Requests immediate dispatch executor shutdown, then closes the transport even if work
   * remains queued.
   */
  @Override
  public void close() {
    logger.info("Close " + getClass().getSimpleName() + " bind " + getBindAddress() + ", export "
        + getLocalAddress());

    ExecutorUtil.shutdownNow(executor, 100);

    try {
      doClose();
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }
  }

  /**
   * Allows dispatch work to finish before performing the normal server teardown.
   * @param timeout graceful executor shutdown budget in milliseconds
   */
  public void close(int timeout) {
    ExecutorUtil.gracefulShutdown(executor, timeout);
    close();
  }

  @Override
  public InetSocketAddress getLocalAddress() {
    return localAddress;
  }

  /**
   * Returns the address used for binding, which can be a wildcard even when the reported
   * address is more specific.
   */
  public InetSocketAddress getBindAddress() {
    return bindAddress;
  }

  public int getAccepts() {
    return accepts;
  }

  /**
   * Closes excess connections before delivering the connected callback.
   * The transport's channel snapshot is consulted because the new channel has already been
   * registered by the Netty handler.
   */
  @Override
  public void connected(Channel ch) throws RemotingException {
    Collection<Channel> channels = getChannels();
    if (accepts > 0 && channels.size() > accepts) {
      logger.error("Close channel " + ch + ", cause: The server " + ch.getLocalAddress()
          + " connections greater than max config " + accepts);
      ch.close();
      return;
    }
    super.connected(ch);
  }

  /**
   * Reports when the last observed connection disappears and forwards the disconnect event
   * to the application handler.
   */
  @Override
  public void disconnected(Channel ch) throws RemotingException {
    Collection<Channel> channels = getChannels();
    if (channels.size() == 0) {
      logger.warn("All clients has discontected from " + getLocalAddress()
          + ". You can graceful shutdown now.");
    }
    super.disconnected(ch);
  }
}
