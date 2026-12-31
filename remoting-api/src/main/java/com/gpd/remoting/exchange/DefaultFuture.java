package com.gpd.remoting.exchange;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.Channel;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.TimeoutException;
import com.gpd.remoting.common.Constants;

/**
 * DefaultFuture.
 * 
 */
public class DefaultFuture implements ResponseFuture {
  private static final Logger logger = LoggerFactory.getLogger(DefaultFuture.class);

  // Track channel membership alongside the ID-to-future table so callers can detect
  // pending requests on a channel.
  private static final Map<Long, Channel> CHANNELS = new ConcurrentHashMap<Long, Channel>();

  private static final Map<Long, DefaultFuture> FUTURES =
      new ConcurrentHashMap<Long, DefaultFuture>();

  // invoke id.
  private final long id;

  private final Channel channel;

  private final Request request;

  private final int timeout;

  private final Lock lock = new ReentrantLock();

  // The lock coordinates publication of the response with callback registration and with
  // the condition used by a waiting caller.
  private final Condition done = lock.newCondition();

  private final long start = System.currentTimeMillis();

  // Zero means the send notification has not arrived. A positive timestamp divides timeout
  // reporting into local send time and remote response wait.
  private volatile long sent;

  // Publishing a response also marks completion, including synthetic responses generated
  // locally.
  private volatile Response response;

  private volatile ResponseCallback callback;

  /**
   * Registers a pending request immediately so a later send notification or response can
   * find it by request ID.
   * @param channel channel responsible for the exchange
   * @param request request whose ID will match the response
   * @param timeout request lifetime in milliseconds, using the default when nonpositive
   */
  public DefaultFuture(Channel channel, Request request, int timeout) {
    this.channel = channel;
    this.request = request;
    this.id = request.getId();
    // TODO 缺少通过URL获取参数
    this.timeout = timeout > 0 ? timeout : Constants.DEFAULT_TIMEOUT;
    // put into waiting map.
    FUTURES.put(id, this);
    CHANNELS.put(id, channel);
  }

  /**
   * Waits for a response using the timeout configured when this future was created.
   */
  @Override
  public Object get() throws RemotingException {
    return get(timeout);
  }

  /**
   * Waits for completion and interprets the response status for a synchronous caller.
   * @param timeout wait budget in milliseconds, with a nonpositive value selecting the
   * default
   * @throws RemotingException if the response represents a failure or the wait expires
   */
  @Override
  public Object get(int timeout) throws RemotingException {
    if (timeout <= 0) {
      timeout = Constants.DEFAULT_TIMEOUT;
    }
    if (!isDone()) {
      long start = System.currentTimeMillis();
      lock.lock();
      try {
        // Recheck completion after each wakeup because the condition does not itself carry
        // the response.
        while (!isDone()) {
          done.await(timeout, TimeUnit.MILLISECONDS);
          if (isDone() || System.currentTimeMillis() - start > timeout) {
            break;
          }
        }
      } catch (InterruptedException e) {
        throw new RuntimeException(e);
      } finally {
        lock.unlock();
      }
      // A caller-side wait can expire before the scanner retires this request from the
      // shared lookup tables.
      if (!isDone()) {
        throw new TimeoutException(sent > 0, getTimeoutMessage(false));
      }
    }
    return returnFromResponse();
  }

  /**
   * Records a local cancellation response and removes the request from both registries.
   * This path updates the response directly, without the notification performed by the
   * received-response path.
   */
  public void cancel() {
    Response errorResult = new Response(id);
    errorResult.setErrorMessage("request future has been canceled.");
    response = errorResult;
    FUTURES.remove(id);
    CHANNELS.remove(id);
  }

  @Override
  public boolean isDone() {
    return response != null;
  }

  /**
   * Registers a callback for a pending exchange, or calls it immediately if a response is
   * already present.
   * Rechecks completion under the same lock used to publish a response.
   * @param callback completion callback to invoke with the result or failure
   */
  @Override
  public void setCallback(ResponseCallback callback) {
    if (isDone()) {
      invokeCallback(callback);
    } else {
      boolean isdone = false;
      lock.lock();
      try {
        if (!isDone()) {
          this.callback = callback;
        } else {
          isdone = true;
        }
      } finally {
        lock.unlock();
      }
      // Run user callback code after releasing the response lock.
      if (isdone) {
        invokeCallback(callback);
      }
    }
  }

  // Translate the stored response to the callback's success or failure method. Callback
  // exceptions are logged at the point of invocation.
  private void invokeCallback(ResponseCallback c) {
    ResponseCallback callbackCopy = c;
    if (callbackCopy == null) {
      throw new NullPointerException("callback cannot be null.");
    }
    c = null;
    Response res = response;
    if (res == null) {
      // TODO throw new IllegalStateException("response cannot be null. url:" + channel.getUrl());
      throw new IllegalStateException("response cannot be null. url:");
    }

    // A timeout has its own exception type so callback users can distinguish it from
    // another remote failure.
    if (res.getStatus() == Response.OK) {
      try {
        callbackCopy.done(res.getResult());
      } catch (Exception e) {
        // logger.error(
        // "callback invoke error .reasult:" + res.getResult() + ",url:" + channel.getUrl(), e);
        logger.error("callback invoke error .reasult:" + res.getResult() + ",url:", e);
      }
    } else if (res.getStatus() == Response.CLIENT_TIMEOUT
        || res.getStatus() == Response.SERVER_TIMEOUT) {
      try {
        TimeoutException te =
            new TimeoutException(res.getStatus() == Response.SERVER_TIMEOUT, res.getErrorMessage());
        callbackCopy.caught(te);
      } catch (Exception e) {
        // logger.error("callback invoke error ,url:" + channel.getUrl(), e);
        logger.error("callback invoke error ,url:", e);
      }
    } else {
      try {
        RuntimeException re = new RuntimeException(res.getErrorMessage());
        callbackCopy.caught(re);
      } catch (Exception e) {
        // logger.error("callback invoke error ,url:" + channel.getUrl(), e);
        logger.error("callback invoke error ,url:", e);
      }
    }
  }

  // Share response interpretation across blocking callers. Preserve the server/client
  // timeout phase and report other failed statuses as remoting exceptions.
  private Object returnFromResponse() throws RemotingException {
    Response res = response;
    if (res == null) {
      throw new IllegalStateException("response cannot be null");
    }
    if (res.getStatus() == Response.OK) {
      return res.getResult();
    }
    if (res.getStatus() == Response.CLIENT_TIMEOUT || res.getStatus() == Response.SERVER_TIMEOUT) {
      throw new TimeoutException(res.getStatus() == Response.SERVER_TIMEOUT, res.getErrorMessage());
    }
    throw new RemotingException(res.getErrorMessage());
  }

  private long getId() {
    return id;
  }

  private Channel getChannel() {
    return channel;
  }

  private boolean isSent() {
    return sent > 0;
  }

  public Request getRequest() {
    return request;
  }

  private int getTimeout() {
    return timeout;
  }

  private long getStartTimestamp() {
    return start;
  }

  /**
   * Looks up a pending exchange by the ID carried by the request and response.
   * @return the registered future, or null once it has been removed
   */
  public static DefaultFuture getFuture(long id) {
    return FUTURES.get(id);
  }

  /**
   * Checks for a pending request associated with this channel.
   * The registry is shared by all channels and changes as requests are registered and
   * retired.
   */
  public static boolean hasFuture(Channel channel) {
    return CHANNELS.containsValue(channel);
  }

  /**
   * Records the send time for a still-registered request.
   * A notification after removal has no pending exchange to update.
   */
  public static void sent(Channel channel, Request request) {
    DefaultFuture future = FUTURES.get(request.getId());
    if (future != null) {
      future.doSent();
    }
  }

  private void doSent() {
    sent = System.currentTimeMillis();
  }

  // Publish the response and signal the waiter under the lock. Run application callback
  // code after unlocking.
  private void doReceived(Response res) {
    lock.lock();
    try {
      response = res;
      if (done != null) {
        done.signal();
      }
    } finally {
      lock.unlock();
    }
    if (callback != null) {
      invokeCallback(callback);
    }
  }

  // Report either one elapsed interval or separate client-send and server-wait intervals.
  // The scanner and the blocking path share this formatting.
  private String getTimeoutMessage(boolean scan) {
    long nowTimestamp = System.currentTimeMillis();
    return (sent > 0
        ? "Waiting server-side response timeout"
        : "Sending request timeout in client-side")
        + (scan ? " by scan timer" : "")
        + ". start time: "
        + (new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(new Date(start)))
        + ", end time: "
        + (new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(new Date()))
        + ","
        + (sent > 0 ? " client elapsed: " + (sent - start) + " ms, server elapsed: "
            + (nowTimestamp - sent) : " elapsed: " + (nowTimestamp - start))
        + " ms, timeout: "
        + timeout
        + " ms, request: "
        + request
        + ", channel: "
        + channel.getLocalAddress()
        + " -> "
        + channel.getRemoteAddress();
  }

  /**
   * Completes the exchange owning the response ID and retires its channel association.
   * Removing the future first makes real and synthetic timeout responses compete for the
   * same entry.
   * A response whose entry has already been removed is logged as late.
   * @param channel optional channel used to add context to late-response diagnostics
   * @param response received or locally synthesized response
   */
  public static void received(Channel channel, Response response) {
    try {
      DefaultFuture future = FUTURES.remove(response.getId());
      if (future != null) {
        future.doReceived(response);
      } else {
        logger.warn("The timeout response finally returned at "
            + (new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(new Date()))
            + ", response "
            + response
            + (channel == null ? "" : ", channel: " + channel.getLocalAddress() + " -> "
                + channel.getRemoteAddress()));
      }
    } finally {
      // Remove channel membership even if completion or diagnostics failed.
      CHANNELS.remove(response.getId());
    }
  }

  // Walks the pending registry periodically so asynchronous exchanges can expire even when
  // nobody calls get.
  private static class RemotingInvocationTimeoutScan implements Runnable {

    @Override
    public void run() {
      while (true) {
        try {
          for (DefaultFuture future : FUTURES.values()) {
            if (future == null || future.isDone()) {
              continue;
            }
            // Timeouts are represented as responses so they use the same callback,
            // signaling, and cleanup path as replies from the peer.
            if (System.currentTimeMillis() - future.getStartTimestamp() > future.getTimeout()) {
              // create exception response.
              Response timeoutResponse = new Response(future.getId());
              // set timeout status.
              timeoutResponse.setStatus(future.isSent()
                  ? Response.SERVER_TIMEOUT
                  : Response.CLIENT_TIMEOUT);
              timeoutResponse.setErrorMessage(future.getTimeoutMessage(true));
              // handle response.
              DefaultFuture.received(future.getChannel(), timeoutResponse);
            }
          }
          // Pause between scans to avoid continuously polling the registry.
          Thread.sleep(30);
        } catch (Throwable e) {
          logger.error("Exception when scan the timeout invocation of remoting.", e);
        }
      }
    }
  }

  static {
    // One daemon scanner serves the entire registry and can stop with the JVM.
    Thread th = new Thread(new RemotingInvocationTimeoutScan(), "ResponseTimeoutScanTimer");
    th.setDaemon(true);
    th.start();
  }

}
