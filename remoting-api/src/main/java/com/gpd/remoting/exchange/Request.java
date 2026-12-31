package com.gpd.remoting.exchange;

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Request.
 * 
 */
public class Request implements Serializable {
  private static final long serialVersionUID = -5149060318348886429L;

  // A process-wide atomic sequence supplies request IDs across connections so pending
  // responses can be correlated by ID.
  private static final AtomicLong INVOKE_ID = new AtomicLong(0);

  private final long mId;

  private Object mData;

  /**
   * Creates an outbound request with the next allocated correlation ID.
   */
  public Request() {
    mId = newId();
  }

  /**
   * Creates a request with an existing correlation ID, for example when decoding a peer's
   * frame.
   * @param id identifier to preserve in the request
   */
  public Request(long id) {
    mId = id;
  }

  public long getId() {
    return mId;
  }

  public Object getData() {
    return mData;
  }

  /**
   * Attaches the application payload independently of the immutable request ID.
   */
  public void setData(Object msg) {
    mData = msg;
  }

  private static long newId() {
    // getAndIncrement()增长到MAX_VALUE时，再增长会变为MIN_VALUE，负数也可以做为ID
    return INVOKE_ID.getAndIncrement();
  }

  @Override
  public String toString() {
    return "Request [id=" + mId + ", data=" + (mData == this ? "this" : mData) + "]";
  }

}
