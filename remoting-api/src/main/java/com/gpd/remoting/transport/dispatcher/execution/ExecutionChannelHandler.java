package com.gpd.remoting.transport.dispatcher.execution;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.transport.dispatcher.ChannelEventRunnable;
import com.gpd.remoting.transport.dispatcher.WrappedChannelHandler;
import com.gpd.remoting.transport.dispatcher.ChannelEventRunnable.ChannelState;

/**
 * Queues connection lifecycle, receive, and error callbacks on the configured endpoint
 * executor.
 * Sent callbacks retain the wrapper's direct delegation.
 */
public class ExecutionChannelHandler extends WrappedChannelHandler {

  /**
   * Selects the executor from this endpoint's URL configuration.
   * @param handler destination for queued callbacks
   * @param url executor policy and options for the endpoint
   */
  public ExecutionChannelHandler(ChannelHandler handler, URL url) {
    super(handler, url);
  }

  @Override
  public void connected(Channel channel) throws RemotingException {
    executor.execute(new ChannelEventRunnable(channel, handler, ChannelState.CONNECTED));
  }

  @Override
  public void disconnected(Channel channel) throws RemotingException {
    executor.execute(new ChannelEventRunnable(channel, handler, ChannelState.DISCONNECTED));
  }

  @Override
  // Submit the original channel and message together so the worker has the connection
  // context for the receive callback.
  public void received(Channel channel, Object message) throws RemotingException {
    executor.execute(new ChannelEventRunnable(channel, handler, ChannelState.RECEIVED, message));
  }

  @Override
  // Preserve the transport exception for the queued callback. If the executor rejects the
  // task, that rejection is visible to the submitter.
  public void caught(Channel channel, Throwable exception) throws RemotingException {
    executor.execute(new ChannelEventRunnable(channel, handler, ChannelState.CAUGHT, exception));
  }

}
