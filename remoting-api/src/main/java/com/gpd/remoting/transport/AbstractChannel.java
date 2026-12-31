package com.gpd.remoting.transport;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.common.URL;

/**
 * Base for a transport's per-connection channel.
 * The peer base supplies handler delegation and endpoint configuration, while the
 * transport supplies address and connection state.
 */
public abstract class AbstractChannel extends AbstractPeer implements Channel {
  public AbstractChannel(URL url, ChannelHandler handler) {
    super(url, handler);
  }

  /**
   * Formats the local-to-remote direction for diagnostics without requiring transport-
   * specific channel details.
   */
  @Override
  public String toString() {
    return getLocalAddress() + " -> " + getRemoteAddress();
  }
}
