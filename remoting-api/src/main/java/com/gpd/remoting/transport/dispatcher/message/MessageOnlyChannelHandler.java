package com.gpd.remoting.transport.dispatcher.message;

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
 * Offloads inbound message processing to an executor and inherits direct delivery for
 * other channel events.
 */
public class MessageOnlyChannelHandler extends WrappedChannelHandler {

  public MessageOnlyChannelHandler(ChannelHandler handler, URL url) {
    super(handler, url);
  }

  /**
   * Submits the application receive callback with its channel and message.
   * @throws ExecutionException if submission fails, including the original payload in the
   * exception
   */
  @Override
  public void received(Channel channel, Object message) throws RemotingException {
    ExecutorService cexecutor = getExecutorService();
    try {
      cexecutor.execute(new ChannelEventRunnable(channel, handler, ChannelState.RECEIVED, message));
    // Preserve the submission failure as the cause so the caller can distinguish it from
    // an exception thrown later by the callback.
    } catch (Throwable t) {
      throw new ExecutionException(message, getClass() + " error when process received event .", t);
    }
  }

  // Choose the shared pool when the endpoint executor is missing or shutting down so it
  // can still dispatch inbound messages.
  private ExecutorService getExecutorService() {
    ExecutorService cexecutor = executor;
    if (cexecutor == null || cexecutor.isShutdown()) {
      cexecutor = SHARED_EXECUTOR;
    }
    return cexecutor;
  }
}
