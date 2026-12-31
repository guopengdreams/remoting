package com.gpd.remoting.transport.dispatcher;


import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.threadpool.ThreadPoolFactory;
import com.gpd.remoting.common.utils.NamedThreadFactory;

/**
 * Base for dispatch policies that share endpoint configuration and own a per-endpoint
 * executor.
 * The base forwards every callback directly. Subclasses override the callbacks they need
 * to submit as tasks.
 */
public class WrappedChannelHandler implements ChannelHandler {

  protected static final Logger logger = LoggerFactory.getLogger(WrappedChannelHandler.class);

  // Fallback for subclasses that accept work even after the per-endpoint executor has been
  // shut down. The fallback is shared across endpoints.
  protected static final ExecutorService SHARED_EXECUTOR = Executors
      .newCachedThreadPool(new NamedThreadFactory("NettySharedHandler", true));

  protected final ExecutorService executor;

  protected final ChannelHandler handler;

  protected final URL url;

  /**
   * Creates the configured executor and binds it to the callback delegate.
   * @param handler application callback target
   * @param url endpoint with thread-pool policy and sizing settings
   * @throws IllegalArgumentException if the handler or URL is missing
   */
  public WrappedChannelHandler(ChannelHandler handler, URL url) {
    if (handler == null) {
      throw new IllegalArgumentException("handler == null");
    }
    if (url == null) {
      throw new IllegalArgumentException("url == null");
    }
    this.handler = handler;
    this.url = url;
    // Resolve the requested policy once so this wrapper uses one executor throughout its
    // lifecycle.
    executor =
        (ExecutorService) ThreadPoolFactory.getThreadPool(
            url.getParameter(Constants.THREADPOOL_KEY, Constants.DEFAULT_THREADPOOL)).getExecutor(
            url);
  }

  /**
   * Stops accepting work on the endpoint executor while allowing submitted work to finish.
   * The shared executor belongs to the dispatcher class and remains available to its
   * users.
   */
  public void close() {
    try {
      if (executor instanceof ExecutorService) {
        executor.shutdown();
      }
    } catch (Throwable t) {
      logger.warn("fail to destroy thread pool of server: " + t.getMessage(), t);
    }
  }

  @Override
  public void connected(Channel channel) throws RemotingException {
    handler.connected(channel);
  }

  @Override
  public void disconnected(Channel channel) throws RemotingException {
    handler.disconnected(channel);
  }

  /**
   * Forwards the sent notification on the calling thread, including for dispatchers that
   * override the other callbacks.
   */
  @Override
  public void sent(Channel channel, Object message) throws RemotingException {
    handler.sent(channel, message);
  }

  @Override
  public void received(Channel channel, Object message) throws RemotingException {
    handler.received(channel, message);
  }

  @Override
  public void caught(Channel channel, Throwable exception) throws RemotingException {
    handler.caught(channel, exception);
  }

  /**
   * Exposes the endpoint executor so server lifecycle code can drain or stop its dispatch
   * work.
   */
  public ExecutorService getExecutor() {
    return executor;
  }

  /**
   * Returns the endpoint configuration used to select this wrapper's executor and naming
   * policy.
   */
  public URL getUrl() {
    return url;
  }

}
