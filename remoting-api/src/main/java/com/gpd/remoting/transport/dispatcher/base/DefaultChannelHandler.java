package com.gpd.remoting.transport.dispatcher.base;

import java.util.concurrent.ExecutorService;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.ExecutionException;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.transport.dispatcher.ChannelEventRunnable;
import com.gpd.remoting.transport.dispatcher.WrappedChannelHandler;
import com.gpd.remoting.transport.dispatcher.ChannelEventRunnable.ChannelState;

/**
 * 默认的线程池配置
 * 
 */
// The executor can run independent events concurrently. Callback code should account for
// calls coming from different worker threads.
public class DefaultChannelHandler extends WrappedChannelHandler {

  /**
   * Creates the default dispatch policy for this endpoint.
   * Connection, disconnection, receive, and error events go to an executor. Sent
   * notifications use direct delegation inherited from the wrapper.
   */
  public DefaultChannelHandler(ChannelHandler handler, URL url) {
    super(handler, url);
  }

  /**
   * Submits the connected callback to the dispatcher and attaches the event name to any
   * submission failure.
   */
  @Override
  public void connected(Channel channel) throws RemotingException {
    ExecutorService cexecutor = getExecutorService();
    try {
      cexecutor.execute(new ChannelEventRunnable(channel, handler, ChannelState.CONNECTED));
    } catch (Throwable t) {
      throw new ExecutionException("connect event", getClass()
          + " error when process connected event .", t);
    }
  }

  /**
   * Submits disconnect processing even when the endpoint executor has begun shutting down,
   * using the shared fallback in that case.
   */
  @Override
  public void disconnected(Channel channel) throws RemotingException {
    ExecutorService cexecutor = getExecutorService();
    try {
      cexecutor.execute(new ChannelEventRunnable(channel, handler, ChannelState.DISCONNECTED));
    } catch (Throwable t) {
      throw new ExecutionException("disconnect event", getClass()
          + " error when process disconnected event .", t);
    }
  }

  /**
   * Moves application receive processing to an executor.
   * @throws ExecutionException if submission fails, retaining the message for diagnostics
   */
  @Override
  public void received(Channel channel, Object message) throws RemotingException {
    ExecutorService cexecutor = getExecutorService();
    try {
      cexecutor.execute(new ChannelEventRunnable(channel, handler, ChannelState.RECEIVED, message));
    } catch (Throwable t) {
      throw new ExecutionException(message, getClass() + " error when process received event .", t);
    }
  }

  /**
   * Queues delivery of the original channel error to the application handler.
   * A failure to submit this callback is reported separately to the caller.
   */
  @Override
  public void caught(Channel channel, Throwable exception) throws RemotingException {
    ExecutorService cexecutor = getExecutorService();
    try {
      cexecutor.execute(new ChannelEventRunnable(channel, handler, ChannelState.CAUGHT, exception));
    } catch (Throwable t) {
      throw new ExecutionException("caught event", getClass()
          + " error when process caught event .", t);
    }
  }

  // Use the shared pool if the endpoint pool is absent or already in shutdown. Selection
  // happens per event so it follows the current lifecycle state.
  private ExecutorService getExecutorService() {
    ExecutorService cexecutor = executor;
    if (cexecutor == null || cexecutor.isShutdown()) {
      cexecutor = SHARED_EXECUTOR;
    }
    return cexecutor;
  }
}
