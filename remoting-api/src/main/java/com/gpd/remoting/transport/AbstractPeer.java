package com.gpd.remoting.transport;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.Endpoint;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;

/**
 * Common endpoint configuration and callback delegation for clients, servers, and
 * channels.
 * Subclasses implement transport operations while this class forwards events to the
 * configured application handler.
 */
public abstract class AbstractPeer implements Endpoint, ChannelHandler {
  private final ChannelHandler handler;
  private volatile URL url;

  /**
   * Associates a transport endpoint with its configuration and callback target.
   * @param url non-null endpoint configuration
   * @param handler non-null delegate for channel events
   * @throws IllegalArgumentException if either dependency is missing
   */
  public AbstractPeer(URL url, ChannelHandler handler) {
    if (url == null) {
      throw new IllegalArgumentException("url == null");
    }
    if (handler == null) {
      throw new IllegalArgumentException("handler == null");
    }
    this.url = url;
    this.handler = handler;
  }

  /**
   * Uses the URL's send-completion setting when a caller supplies only a message.
   * The default is to send asynchronously.
   */
  @Override
  public void send(Object message) throws RemotingException {
    send(message, url.getParameter(Constants.SENT_KEY, false));
  }

  @Override
  public URL getUrl() {
    return url;
  }

  /**
   * Returns the configured delegate so the transport can wire it into its own event
   * pipeline.
   */
  @Override
  public ChannelHandler getChannelHandler() {
    return handler;
  }

  @Override
  // The channel passed to the delegate is the connection that raised the event, which can
  // differ from the endpoint receiving it.
  public void connected(Channel ch) throws RemotingException {
    handler.connected(ch);
  }

  @Override
  public void disconnected(Channel ch) throws RemotingException {
    handler.disconnected(ch);
  }

  @Override
  // Pass the original outbound payload to the delegate along with its connection.
  public void sent(Channel ch, Object msg) throws RemotingException {
    handler.sent(ch, msg);
  }

  @Override
  public void received(Channel ch, Object msg) throws RemotingException {
    handler.received(ch, msg);
  }

  @Override
  // Keep the transport exception associated with the originating connection when
  // delivering it to the application.
  public void caught(Channel ch, Throwable ex) throws RemotingException {
    handler.caught(ch, ex);
  }
}
