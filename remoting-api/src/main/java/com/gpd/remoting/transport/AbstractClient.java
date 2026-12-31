package com.gpd.remoting.transport;

import java.net.InetSocketAddress;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.Client;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.utils.NamedThreadFactory;
import com.gpd.remoting.common.utils.NetUtils;
import com.gpd.remoting.exchange.DefaultFuture;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.ResponseFuture;

/**
 * Coordinates transport startup, connection lifecycle, and request correlation for
 * remoting clients.
 * Concrete transports provide channel creation and teardown through the lifecycle hooks.
 */
public abstract class AbstractClient extends AbstractPeer implements Client {
  private static final Logger logger = LoggerFactory.getLogger(AbstractClient.class);
  // Serialize connection changes so a scheduled check and an application send cannot open
  // competing connections through this client at the same time.
  private final Lock connectLock = new ReentrantLock();
  // Share daemon timer threads across clients. Each client tracks its own scheduled check
  // so disconnect can cancel it independently.
  private static final ScheduledThreadPoolExecutor reconnectExecutorService =
      new ScheduledThreadPoolExecutor(2, new NamedThreadFactory("RemotingClientReconnectTimer",
          true));
  private volatile ScheduledFuture<?> reconnectExecutorFuture = null;

  /**
   * Opens the transport and attempts the initial connection before returning.
   * A startup failure triggers cleanup and is wrapped with the client type and original
   * cause.
   * @param url endpoint and connection options
   * @param handler delegate for channel events
   * @throws RemotingException if startup or the initial connection fails
   */
  public AbstractClient(URL url, ChannelHandler handler) throws RemotingException {
    super(url, handler);
    try {
      doOpen();
    } catch (Throwable t) {
      close();
      throw new RemotingException("Failed to start " + getClass().getSimpleName() + " "
          + " connect to the server " + ", cause: " + t.getMessage(), t);
    }
    try {
      connect();
      if (logger.isInfoEnabled()) {
        logger.info("Start " + getClass().getSimpleName() + " " + " connect to the server ");
      }
    } catch (RemotingException t) {
      close();
      throw new RemotingException("Failed to start " + getClass().getSimpleName() + " "
          + " connect to the server " + ", cause: " + t.getMessage(), t);

    } catch (Throwable t) {
      close();
      throw new RemotingException("Failed to start " + getClass().getSimpleName() + " "
          + " connect to the server " + ", cause: " + t.getMessage(), t);
    }
  }

  /**
   * init reconnect thread
   */
  private synchronized void initConnectStatusCheckCommand() {
    // reconnect=false to close reconnect
    int reconnect = getReconnectParam(getUrl());
    // Use fixed delay so the period starts after the previous connection check finishes.
    if (reconnect > 0 && (reconnectExecutorFuture == null || reconnectExecutorFuture.isCancelled())) {
      // Schedule at most one check for this client. Catch failures inside the task so a
      // failed connection attempt does not cancel future runs.
      Runnable connectStatusCheckCommand = new Runnable() {
        @Override
        public void run() {
          try {
            if (!isConnected()) {
              connect();
            }
          } catch (Throwable t) {
            logger.error("client reconnect to " + " find error .", t);
          }
        }
      };
      reconnectExecutorFuture =
          reconnectExecutorService.scheduleWithFixedDelay(connectStatusCheckCommand, reconnect,
              reconnect, TimeUnit.MILLISECONDS);
    }
  }

  /**
   * @param url
   * @return 0-false
   */
  private static int getReconnectParam(URL url) {
    int reconnect;
    // An absent setting or true uses the default interval. False or zero disables periodic
    // reconnect, while positive integers specify milliseconds.
    String param = url.getParameter(Constants.RECONNECT_KEY);
    if (param == null || param.length() == 0 || "true".equalsIgnoreCase(param)) {
      reconnect = Constants.DEFAULT_RECONNECT_PERIOD;
    } else if ("false".equalsIgnoreCase(param)) {
      reconnect = 0;
    } else {
      try {
        reconnect = Integer.parseInt(param);
      } catch (Exception e) {
        throw new IllegalArgumentException(
            "reconnect param must be nonnegative integer or false/true. input is:" + param);
      }
      if (reconnect < 0) {
        throw new IllegalArgumentException(
            "reconnect param must be nonnegative integer or false/true. input is:" + param);
      }
    }
    return reconnect;
  }

  // Cancel the per-client scheduled check and purge canceled tasks from the shared
  // executor queue.
  private synchronized void destroyConnectStatusCheckCommand() {
    try {
      if (reconnectExecutorFuture != null && !reconnectExecutorFuture.isDone()) {
        reconnectExecutorFuture.cancel(true);
        reconnectExecutorService.purge();
      }
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }
  }

  /**
   * Builds the actual connection target, replacing wildcard or loopback aliases through
   * the local-host filter before dialing.
   */
  protected InetSocketAddress getConnectAddress() {
    return new InetSocketAddress(NetUtils.filterLocalHost(getUrl().getHost()), getUrl().getPort());
  }

  /**
   * Uses the connected channel's remote address when available and the configured endpoint
   * otherwise.
   */
  @Override
  public InetSocketAddress getRemoteAddress() {
    Channel channel = getChannel();
    if (channel == null) return getUrl().toInetSocketAddress();
    return channel.getRemoteAddress();
  }

  /**
   * Uses the channel's local address when available. Without a channel it reports the
   * local host and port zero.
   */
  @Override
  public InetSocketAddress getLocalAddress() {
    Channel channel = getChannel();
    if (channel == null) return InetSocketAddress.createUnresolved(NetUtils.getLocalHost(), 0);
    return channel.getLocalAddress();
  }

  @Override
  public boolean isConnected() {
    Channel channel = getChannel();
    if (channel == null) return false;
    return channel.isConnected();
  }

  /**
   * Restores the connection if needed and delegates writing to the current channel.
   * @param sent whether the channel should wait for send completion
   */
  @Override
  public void send(Object message, boolean sent) throws RemotingException {
    if (!isConnected()) {
      connect();
    }
    Channel channel = getChannel();
    if (channel == null || !channel.isConnected()) {
      throw new RemotingException("message can not send, because channel is inactive . url:"
          + getUrl());
    }
    channel.send(message, sent);
  }

  /**
   * Submits an exchange with the positive request timeout selected from the endpoint
   * configuration.
   */
  public ResponseFuture request(Object request) throws RemotingException {
    return request(request,
        getUrl().getPositiveParameter(Constants.TIMEOUT_KEY, Constants.DEFAULT_TIMEOUT));
  }

  /**
   * Wraps an application payload in a request with a correlation ID.
   * @param timeout request lifetime in milliseconds
   * @return future registered to receive the matching response
   */
  public ResponseFuture request(Object request, int timeout) throws RemotingException {
    if (!isConnected()) {
      connect();
    }

    Channel channel = getChannel();
    if (channel == null || !channel.isConnected()) {
      throw new RemotingException("message can not send, because channel is inactive . url:"
          + getUrl());
    }

    // create request.
    Request req = new Request();
    req.setData(request);
    // Register before sending so even a very fast response can find the pending request.
    DefaultFuture future = new DefaultFuture(getChannel(), req, timeout);
    try {
      this.send(req);
    } catch (RemotingException e) {
      // Remove the pending exchange when send fails so no stale registration is left for
      // the timeout scanner.
      future.cancel();
      throw e;
    }
    return future;
  }

  // Recheck the channel after acquiring the lifecycle lock because another caller may
  // already have connected it. The transport must publish a connected channel before
  // returning.
  private void connect() throws RemotingException {
    connectLock.lock();
    try {
      if (isConnected()) {
        return;
      }
      initConnectStatusCheckCommand();
      doConnect();
      if (!isConnected()) {
        throw new RemotingException("Failed connect to server "
            + " from "
            + getClass().getSimpleName()
            + " "
            + ", cause: Connect wait timeout: "
            + getUrl().getPositiveParameter(Constants.CONNECT_TIMEOUT_KEY,
                Constants.DEFAULT_CONNECT_TIMEOUT) + "ms.");
      } else {
        if (logger.isInfoEnabled()) {
          logger.info("Successed connect to server " + " from " + getClass().getSimpleName() + " "
              + ", channel is " + getChannel());
        }
      }
    } catch (RemotingException e) {
      throw e;
    } catch (Throwable e) {
      throw new RemotingException("Failed connect to server " + " from "
          + getClass().getSimpleName() + " " + ", cause: " + e.getMessage(), e);
    } finally {
      connectLock.unlock();
    }
  }

  /**
   * Stops scheduled reconnect checks and closes the current channel under the lifecycle
   * lock.
   * The transport gets a separate cleanup call even if closing the channel throws.
   */
  public void disconnect() {
    connectLock.lock();
    try {
      destroyConnectStatusCheckCommand();
      try {
        Channel channel = getChannel();
        if (channel != null) {
          channel.close();
        }
      } catch (Throwable e) {
        logger.warn(e.getMessage(), e);
      }
      try {
        doDisConnect();
      } catch (Throwable e) {
        logger.warn(e.getMessage(), e);
      }
    } finally {
      connectLock.unlock();
    }
  }

  /**
   * Tears down the current connection and then starts a fresh one, rescheduling status
   * checks as configured.
   */
  @Override
  public void reconnect() throws RemotingException {
    disconnect();
    connect();
  }

  /**
   * Disconnects first and then releases transport-level resources, attempting both
   * teardown steps even if one fails.
   */
  @Override
  public void close() {
    try {
      disconnect();
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }
    try {
      doClose();
    } catch (Throwable e) {
      logger.warn(e.getMessage(), e);
    }
  }

  @Override
  public String toString() {
    return getClass().getName() + " [" + getLocalAddress() + " -> " + getRemoteAddress() + "]";
  }

  /**
   * Open client.
   * 
   * @throws Throwable
   */
  protected abstract void doOpen() throws Throwable;

  /**
   * Close client.
   * 
   * @throws Throwable
   */
  protected abstract void doClose() throws Throwable;

  /**
   * Connect to server.
   * 
   * @throws Throwable
   */
  protected abstract void doConnect() throws Throwable;

  /**
   * disConnect to server.
   * 
   * @throws Throwable
   */
  protected abstract void doDisConnect() throws Throwable;

  /**
   * Get the connected channel.
   * 
   * @return channel
   */
  protected abstract Channel getChannel();

}
