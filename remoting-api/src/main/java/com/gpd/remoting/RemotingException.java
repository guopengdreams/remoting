package com.gpd.remoting;

/**
 * Base checked exception for failures reported by remoting operations.
 * Use the cause-bearing constructors when translating an underlying transport or handler
 * failure.
 * The separate message can supply endpoint or request context while the cause preserves
 * the originating stack trace.
 */
public class RemotingException extends Exception {
  private static final long serialVersionUID = -3160452149606778709L;

  public RemotingException(String message) {
    super(message);
  }

  // Preserve the underlying failure when the caller has no additional diagnostic message.
  public RemotingException(Throwable cause) {
    super(cause);
  }

  public RemotingException(String message, Throwable cause) {
    super(message, cause);
  }
}
