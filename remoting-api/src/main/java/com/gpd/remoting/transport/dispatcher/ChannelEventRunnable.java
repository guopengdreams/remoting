package com.gpd.remoting.transport.dispatcher;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;

/**
 * Snapshots the arguments for one handler callback so a dispatcher can move it from the
 * transport thread to an executor.
 * The state determines whether a message, an exception, or just the channel is supplied to
 * the delegate.
 */
public class ChannelEventRunnable implements Runnable {
  private static final Logger logger = LoggerFactory.getLogger(ChannelEventRunnable.class);

  private final ChannelHandler handler;
  private final Channel channel;
  private final ChannelState state;
  private final Throwable exception;
  private final Object message;

  /**
   * Creates a connection lifecycle event with no payload or exception.
   */
  public ChannelEventRunnable(Channel channel, ChannelHandler handler, ChannelState state) {
    this(channel, handler, state, null);
  }

  /**
   * Creates a message event for an outbound send or inbound receive.
   * @param message payload to pass to the callback
   */
  public ChannelEventRunnable(Channel channel, ChannelHandler handler, ChannelState state,
      Object message) {
    this(channel, handler, state, message, null);
  }

  /**
   * Creates an error event with the original transport failure.
   * @param t exception to deliver to the caught callback
   */
  public ChannelEventRunnable(Channel channel, ChannelHandler handler, ChannelState state,
      Throwable t) {
    this(channel, handler, state, null, t);
  }

  /**
   * Captures the channel and payload references at submission time.
   * @param state callback selected when this task runs
   * @param message optional payload for a message callback
   * @param exception optional cause for an error callback
   */
  public ChannelEventRunnable(Channel channel, ChannelHandler handler, ChannelState state,
      Object message, Throwable exception) {
    this.channel = channel;
    this.handler = handler;
    this.state = state;
    this.message = message;
    this.exception = exception;
  }

  /**
   * Invokes the selected callback on the thread executing this task.
   * An exception from the delegate is logged here because the caller may already have
   * returned after queueing the event.
   */
  @Override
  public void run() {
    switch (state) {
      case CONNECTED:
        try {
          handler.connected(channel);
        } catch (Exception e) {
          logger.warn("ChannelEventRunnable handle " + state + " operation error, channel is "
              + channel, e);
        }
        break;
      case DISCONNECTED:
        try {
          handler.disconnected(channel);
        } catch (Exception e) {
          logger.warn("ChannelEventRunnable handle " + state + " operation error, channel is "
              + channel, e);
        }
        break;
      case SENT:
        try {
          handler.sent(channel, message);
        } catch (Exception e) {
          logger.warn("ChannelEventRunnable handle " + state + " operation error, channel is "
              + channel + ", message is " + message, e);
        }
        break;
      case RECEIVED:
        try {
          handler.received(channel, message);
        } catch (Exception e) {
          logger.warn("ChannelEventRunnable handle " + state + " operation error, channel is "
              + channel + ", message is " + message, e);
        }
        break;
      // Keep the original channel failure available in the log if the error callback
      // throws a second exception.
      case CAUGHT:
        try {
          handler.caught(channel, exception);
        } catch (Exception e) {
          logger.warn("ChannelEventRunnable handle " + state + " operation error, channel is "
              + channel + ", message is: " + message + ", exception is " + exception, e);
        }
        break;
      default:
        logger.warn("unknown state: " + state + ", message is " + message);
    }
  }

  /**
   * ChannelState
   * 
   */
  public enum ChannelState {

    /**
     * CONNECTED
     */
    CONNECTED,

    /**
     * DISCONNECTED
     */
    DISCONNECTED,

    /**
     * SENT
     */
    SENT,

    /**
     * RECEIVED
     */
    RECEIVED,

    /**
     * CAUGHT
     */
    CAUGHT
  }

}
