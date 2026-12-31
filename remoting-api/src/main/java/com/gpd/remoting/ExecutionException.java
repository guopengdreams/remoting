package com.gpd.remoting;


/**
 * ReceiveException
 * 
 */
public class ExecutionException extends RemotingException {

  private static final long serialVersionUID = -2531085236111056860L;

  // The original request is retained for diagnostics even when execution fails before a
  // result is available.
  private final Object request;

  /**
   * Wraps an execution failure with request context and an explicit diagnostic.
   * @param request operation associated with the failure
   * @param message explanation to report to the caller
   * @param cause failure from the underlying execution
   */
  public ExecutionException(Object request, String message, Throwable cause) {
    super(message, cause);
    this.request = request;
  }

  public ExecutionException(Object request, String msg) {
    super(msg);
    this.request = request;
  }

  public ExecutionException(Object request, Throwable cause) {
    super(cause);
    this.request = request;
  }

  public Object getRequest() {
    return request;
  }

}
