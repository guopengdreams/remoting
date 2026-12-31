package com.gpd.remoting;


// A client endpoint can reconnect to its remote peer and initiate request-response
// exchanges.
public interface Client extends Endpoint, Channel {
  /**
   * reconnect.
   */
  void reconnect() throws RemotingException;
}
