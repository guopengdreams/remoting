package com.gpd.remoting;

/**
 * TimeoutException. (API, Prototype, ThreadSafe)
 * 
 */
public class TimeoutException extends RemotingException {

  private static final long serialVersionUID = 3122966731958222692L;

  public static final int CLIENT_SIDE = 0;

  public static final int SERVER_SIDE = 1;

  // The phase is recorded when the exception is created so callers can distinguish a
  // request that timed out before or after it was sent.
  private final int phase;

  /**
   * Creates a timeout tagged with the phase selected by the caller.
   * @param serverSide true when the timeout is attributed to waiting for the server
   * @param message diagnostic describing the expired operation
   */
  public TimeoutException(boolean serverSide, String message) {
    super(message);
    this.phase = serverSide ? SERVER_SIDE : CLIENT_SIDE;
  }

  public int getPhase() {
    return phase;
  }

  public boolean isServerSide() {
    return phase == 1;
  }

  public boolean isClientSide() {
    return phase == 0;
  }

}
