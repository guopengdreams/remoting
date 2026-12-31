package com.gpd.remoting.common.threadpool;

import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.threadpool.support.cached.CachedThreadPool;
import com.gpd.remoting.common.threadpool.support.fixed.FixedThreadPool;
import com.gpd.remoting.common.threadpool.support.limited.LimitedThreadPool;


/**
 * Selects the executor policy named in an endpoint URL.
 * The policy creates the executor when given the endpoint's configuration.
 */
public class ThreadPoolFactory {

  /**
   * Looks up a supported policy by its configuration name.
   * @param threadPoolName exact cached, fixed, or limited policy key
   * @return a new policy instance, or null for an unknown key
   */
  public static ThreadPool getThreadPool(String threadPoolName) {
    if (Constants.CACHED_THREADPOOL_KEY.equals(threadPoolName)) {
      return new CachedThreadPool();
    } else if (Constants.FIXED_THREADPOOL_KEY.equals(threadPoolName)) {
      return new FixedThreadPool();
    } else if (Constants.LIMITED_THREADPOOL_KEY.equals(threadPoolName)) {
      return new LimitedThreadPool();
    } else {
      return null;
    }
  }
}
